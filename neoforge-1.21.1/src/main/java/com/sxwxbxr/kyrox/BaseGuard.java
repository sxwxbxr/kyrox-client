package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Zone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Keeps the marked base whole while the mod or Baritone is at work. The player's own hands stay free. */
public final class BaseGuard {
    /** Read by Baritone's search thread too. Null: nothing is protected at the moment. */
    private static volatile Zone zone;
    private static long told;

    private BaseGuard() {}

    /** Every tick. @param base the marked base, null without one @param working the mod or Baritone moves the player */
    static void set(Zone base, boolean working) {
        var level = Minecraft.getInstance().level;
        zone = working && base != null && level != null && base.dimension().equals(level.dimension().location().getPath()) ? base : null;
    }

    /** For the costs of a path: no block here is broken or placed. */
    public static boolean closed(int x, int y, int z) {
        Zone now = zone;
        return now != null && now.contains(x, y, z);
    }

    /** The last safeguard, whoever asks. */
    public static boolean refusesDigging(BlockPos at) {
        return closed(at.getX(), at.getY(), at.getZ()) && refused("dig", at);
    }

    /** Only what opens a window or a door may be clicked. */
    public static boolean refusesUse(LocalPlayer p, BlockPos at, BlockHitResult hit, net.minecraft.world.item.ItemStack hand) {
        BlockPos next = at.relative(hit.getDirection());
        if (!closed(at.getX(), at.getY(), at.getZ()) && !closed(next.getX(), next.getY(), next.getZ())) return false;
        BlockState s = p.level().getBlockState(at);
        boolean opens = s.getBlock() instanceof DoorBlock || s.getBlock() instanceof FenceGateBlock || s.getBlock() instanceof TrapDoorBlock || s.getMenuProvider(p.level(), at) != null;
        // Some machines do not tell that they have a window; with a block in the hand the click could place it.
        boolean places = hand.getItem() instanceof BlockItem || hand.getItem() instanceof BucketItem;
        if (!p.isSecondaryUseActive() && (opens || s.hasBlockEntity() && !places)) return false;
        return refused("use", at);
    }

    private static boolean refused(String what, BlockPos at) {
        long now = System.currentTimeMillis();
        if (now - told > 5000) {
            told = now;
            Kyrox.LOG.info("Refused to {} in the base at {}", what, at.toShortString());
        }
        return true;
    }
}
