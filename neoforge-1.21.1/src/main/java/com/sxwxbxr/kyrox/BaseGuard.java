package com.sxwxbxr.kyrox;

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

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps the marked base whole while the mod or Baritone is at work. The player's own hands stay free. */
public final class BaseGuard {
    /** Read by Baritone's search thread too. Null: nothing is protected at the moment. */
    private static volatile Zone zone;
    private static long told;
    /** A plant of the marked field, only while it is clicked. */
    private static BlockPos except;
    /** Chunks where the server puts broken blocks back, only for the running order. */
    private static final Set<Long> foreign = ConcurrentHashMap.newKeySet();
    private static final Map<Long, Integer> returned = new HashMap<>();
    private static final Map<BlockPos, Broken> broken = new HashMap<>();
    private static BlockState breaking;
    private static boolean ordered;

    private record Broken(BlockState state, long time) {}

    private BaseGuard() {}

    /** Every tick. @param base the marked base, null without one @param working the mod or Baritone moves the player @param order an item is being procured */
    static void set(Zone base, boolean working, boolean order) {
        ordered = order;
        if (order) returned();
        else {
            foreign.clear();
            returned.clear();
            broken.clear();
        }
        var level = Minecraft.getInstance().level;
        zone = working && base != null && level != null && base.dimension().equals(level.dimension().location().getPath()) ? base : null;
    }

    /** For the costs of a path: no block here is broken or placed. */
    public static boolean closed(int x, int y, int z) {
        if (!foreign.isEmpty() && foreign.contains(ChunkPos.asLong(x >> 4, z >> 4))) return true;
        Zone now = zone;
        return now != null && now.contains(x, y, z);
    }

    /** Farmland breaks from half a block of fall on; the ground is told early, so that it never adds up to that. */
    public static boolean landsOnField(LocalPlayer p) {
        if (p.fallDistance <= 0.3 || !Modules.PROCURE.running() && !Modules.HOME.running()) return false;
        var box = p.getBoundingBox();
        return BlockPos.betweenClosedStream(box.setMaxY(box.minY).expandTowards(0, -2, 0)).anyMatch(at -> p.level().getBlockState(at).getBlock() instanceof FarmBlock);
    }

    public static void breaking(BlockState s) {
        breaking = s;
    }

    public static void broke(BlockPos at) {
        if (ordered && breaking != null && !(breaking.getBlock() instanceof FallingBlock)) broken.put(at.immutable(), new Broken(breaking, System.currentTimeMillis()));
    }

    /** The client takes a block away at once; on foreign land the server puts it back. */
    private static void returned() {
        var level = Minecraft.getInstance().level;
        if (level == null || broken.isEmpty()) return;
        long now = System.currentTimeMillis();
        broken.entrySet().removeIf(e -> {
            if (level.getBlockState(e.getKey()) != e.getValue().state) return now - e.getValue().time > 5000;
            long chunk = ChunkPos.asLong(e.getKey());
            if (returned.merge(chunk, 1, Integer::sum) >= 3 && foreign.add(chunk)) {
                Kyrox.LOG.info("The server keeps chunk {}, left out", new ChunkPos(chunk));
                Modules.message("Der Server lässt hier nichts abbauen (fremdes Gebiet?), Kyrox sucht woanders");
            }
            return true;
        });
    }

    public static boolean leftOut() {
        return !foreign.isEmpty();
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
        return !at.equals(except) && closed(at.getX(), at.getY(), at.getZ()) && refused("dig", at);
    }

    /** Only what opens a window or a door may be clicked. */
    public static boolean refusesUse(LocalPlayer p, BlockPos at, BlockHitResult hit, net.minecraft.world.item.ItemStack hand) {
        BlockPos next = at.relative(hit.getDirection());
        if (next.equals(except)) return false;
        if (!closed(at.getX(), at.getY(), at.getZ()) && !closed(next.getX(), next.getY(), next.getZ())) return false;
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
