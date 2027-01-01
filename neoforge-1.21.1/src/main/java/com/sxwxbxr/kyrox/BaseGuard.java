package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Returned;
import com.sxwxbxr.kyrox.core.Zone;
import com.sxwxbxr.kyrox.modules.Home;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Keeps the marked base whole while the mod or Baritone is at work. The player's own hands stay free. */
public final class BaseGuard {
    /** Read by Baritone's search thread too. Null: nothing is protected at the moment. */
    private static volatile Zone zone;
    /** The marked field, usually outside the base: no way is dug through it. */
    private static volatile Zone field;
    /** Around the base, or around the start point without one: Baritone neither digs nor builds here, but the shelter and the own table are free. */
    private static volatile Zone margin;
    private static long told;
    /** A plant of the marked field, only while it is clicked. */
    private static BlockPos except;
    /** Chunks where the server puts broken blocks back, only for the running order. */
    private static final Returned<BlockState> foreign = new Returned<>();
    private static BlockState breaking;
    /** The last block that fell while the mod or Baritone was at work. */
    private static BlockPos dug;
    private static boolean ordered;

    private BaseGuard() {}

    /** Every tick. @param base the marked base, null without one @param around where ways do not dig, null for everywhere else @param plants the marked field, null without one @param working the mod or Baritone moves the player @param order an item is being procured */
    static void set(Zone base, Zone around, Zone plants, boolean working, boolean order) {
        ordered = order;
        var level = Minecraft.getInstance().level;
        if (!order || level == null) foreign.clear();
        else if (foreign.look(at -> level.getBlockState(BlockPos.of(at)), System.currentTimeMillis())) {
            Kyrox.LOG.info("The server keeps its blocks around {}, that chunk is left out", Minecraft.getInstance().player.blockPosition().toShortString());
            Modules.message("Der Server lässt hier nichts abbauen (fremdes Gebiet?), Kyrox sucht woanders");
        }
        if (!working) dug = null;
        zone = working ? here(base) : null;
        margin = working ? here(around) : null;
        field = working && plants != null ? here(plants.grow(0, 1, 1)) : null;
    }

    private static Zone here(Zone z) {
        var level = Minecraft.getInstance().level;
        return z != null && level != null && z.dimension().equals(level.dimension().location().getPath()) ? z : null;
    }

    /** For the costs of a path. Foreign land is only a guess and a field is no house, so both steer the way but never stop the shelter or the player's hand. */
    public static boolean avoided(int x, int y, int z) {
        Zone around = margin;
        return around != null && around.contains(x, y, z) || spared(x, y, z);
    }

    /** In the margin, where a house can be larger than its marks. */
    public static boolean around(int x, int y, int z) {
        Zone around = margin;
        return around != null && around.contains(x, y, z);
    }

    /** Closer to the base than a few blocks. */
    public static boolean beside(int x, int y, int z) {
        Zone house = zone;
        return house != null && house.grow(2, 2, 2).contains(x, y, z);
    }

    /** Where no own table or chest is put down: closer to the base than a few blocks, between the plants, on foreign land. */
    public static boolean spared(int x, int y, int z) {
        Zone plants = field;
        return beside(x, y, z) || plants != null && plants.contains(x, y, z) || foreign.has(ChunkPos.asLong(x >> 4, z >> 4));
    }

    /** No block here is broken or placed. */
    public static boolean closed(int x, int y, int z) {
        Zone now = zone;
        return now != null && now.contains(x, y, z);
    }

    /** Farmland breaks from half a block of fall on; the ground is told early, so that it never adds up to that. From three blocks on it would hurt, and water may still catch the player. */
    public static boolean landsOnField(LocalPlayer p) {
        if (p.fallDistance <= 0.3 || p.fallDistance >= 3 || !Modules.PROCURE.running() && !Modules.HOME.running()) return false;
        var box = p.getBoundingBox();
        return BlockPos.betweenClosedStream(box.setMaxY(box.minY).expandTowards(0, -2, 0)).anyMatch(at -> p.level().getBlockState(at).getBlock() instanceof FarmBlock);
    }

    public static void breaking(BlockState s) {
        breaking = s;
    }

    public static void broke(BlockPos at) {
        dug = at.immutable();
        if (ordered && breaking != null && !(breaking.getBlock() instanceof FallingBlock)) foreign.broke(at.asLong(), ChunkPos.asLong(at), breaking, System.currentTimeMillis());
    }

    /** In the own mine, however shallow. */
    public static boolean dugAt(BlockPos at) {
        return dug != null && dug.closerThan(at, 8);
    }

    public static boolean leftOut() {
        return foreign.any();
    }

    /** Lets one click through to harvest or plant here. */
    public static void except(BlockPos at, Runnable click) {
        except = at;
        try {
            click.run();
        } finally {
            except = null;
        }
    }

    /** The last safeguard, whoever asks. */
    public static boolean refusesDigging(BlockPos at) {
        if (at.equals(except)) return false;
        // Baritone should not even try around the base; that it does means its costs did not take hold.
        return (closed(at.getX(), at.getY(), at.getZ()) || BaritoneLink.digging() && avoided(at.getX(), at.getY(), at.getZ())) && refused("dig", at);
    }

    /** Only what opens a window or a door may be clicked. */
    public static boolean refusesUse(LocalPlayer p, BlockPos at, BlockHitResult hit, net.minecraft.world.item.ItemStack hand) {
        BlockPos next = at.relative(hit.getDirection());
        if (next.equals(except)) return false;
        if (!closed(at.getX(), at.getY(), at.getZ()) && !closed(next.getX(), next.getY(), next.getZ()) && !(avoided(next.getX(), next.getY(), next.getZ()) && BaritoneLink.placing())) return false;
        BlockState s = p.level().getBlockState(at);
        boolean opens = s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock || s.getBlock() instanceof TrapDoorBlock || s.getMenuProvider(p.level(), at) != null || Home.storage(p.level().getBlockEntity(at));
        // Some machines do not tell that they have a window; with a block in the hand the click could place it.
        boolean places = hand.getItem() instanceof BlockItem || hand.getItem() instanceof BucketItem;
        if (!p.isSecondaryUseActive() && (opens || s.hasBlockEntity() && !places)) return false;
        return refused("use", at);
    }

    private static boolean refused(String what, BlockPos at) {
        long now = System.currentTimeMillis();
        if (now - told > 5000) {
            told = now;
            Kyrox.LOG.info("Refused to {} on closed ground at {}", what, at.toShortString());
        }
        return true;
    }
}
