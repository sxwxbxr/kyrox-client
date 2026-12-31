package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Ascent;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;

/** Swims up when the breath runs low during unattended mining; Baritone does not care about it. */
final class Surface {
    /** Ticks of breath at which it starts and at which it is over; full is 300. */
    private static final int LOW = 240, ENOUGH = 280;

    /** Longest climb on steps of its own. */
    private static final int CLIMB = 400;
    /** Blocks it looks for the shore. */
    private static final int FAR = 24;

    private boolean running, digging;
    private int climbing;
    private BlockPos from;
    private EnumFacing way;

    boolean running() {
        return running || climbing > 0;
    }

    /** Asked by mixin.MinecraftMixin, like Shelter.digging. */
    boolean digging() {
        return digging;
    }

    void stop() {
        running = digging = false;
        climbing = 0;
    }

    /** Out of the water by steps of its own. Baritone takes water for ground there and waits below its next step for ever. */
    void climb() {
        climbing = CLIMB;
        from = null;
    }

    /** @return whether there is something to stand on right below */
    private boolean footing(EntityPlayerSP p) {
        BlockPos below = new BlockPos(p).down();
        if (!p.world.getBlockState(below).getBlock().isReplaceable(p.world, below)) return true;
        Hands.take(this, p);
        return Shelter.put(p, below, Modules.SHELTER.materials(p));
    }

    private static boolean solid(EntityPlayerSP p, BlockPos at) {
        return p.world.getBlockState(at).getCollisionBoundingBox(p.world, at) != null;
    }

    /** What has to go before one step up. @param step the block to stand on afterwards */
    private static BlockPos[] room(BlockPos feet, BlockPos step) {
        return new BlockPos[] {feet.up(2), step.up(2), step.up()};
    }

    /** Blocks to dig or place for a step this way, -1 when there is none. */
    private static int work(EntityPlayerSP p, BlockPos feet, BlockPos step) {
        int n = solid(p, step) ? 0 : 1;
        // In the middle of a lake there is nothing to put a block against.
        if (n > 0 && java.util.Arrays.stream(EnumFacing.values()).noneMatch(d -> solid(p, step.offset(d)))) return -1;
        for (BlockPos at : room(feet, step)) {
            if (p.world.getBlockState(at).getMaterial() == Material.LAVA) return -1;
            if (!solid(p, at)) continue;
            if (p.world.getBlockState(at).getBlockHardness(p.world, at) < 0) return -1;
            for (EnumFacing d : EnumFacing.values()) if (p.world.getBlockState(at.offset(d)).getMaterial() == Material.LAVA) return -1;
            n += 2;
        }
        return n;
    }

    /** Straight to the nearest wall. @return whether there is one */
    private static boolean ashore(EntityPlayerSP p, BlockPos feet) {
        EnumFacing nearest = null;
        int least = FAR;
        for (EnumFacing d : EnumFacing.HORIZONTALS)
            for (int i = 1; i < least; i++) {
                BlockPos at = feet.offset(d, i);
                if (p.world.getBlockState(at).getMaterial() == Material.LAVA) break;
                if (!solid(p, at)) continue;
                least = i;
                nearest = d;
            }
        if (nearest == null) return false;
        Control.move(nearest.getXOffset(), nearest.getZOffset(), true, false);
        return true;
    }

    /** One block up and to the side, again and again. @return whether it goes on */
    private boolean stairs(EntityPlayerSP p) {
        BlockPos feet = new BlockPos(p);
        if (!feet.equals(from)) {
            from = feet;
            way = null;
            int least = Integer.MAX_VALUE;
            for (EnumFacing d : EnumFacing.HORIZONTALS) {
                int n = work(p, feet, feet.offset(d));
                if (n < 0 || n >= least) continue;
                least = n;
                way = d;
            }
        }
        if (way == null) return ashore(p, feet);
        BlockPos step = feet.offset(way);
        // Digging takes five times as long without ground under the feet.
        boolean swims = !p.onGround && !footing(p);
        if (!solid(p, step)) {
            Control.move(0, 0, swims, false);
            Hands.take(this, p);
            Shelter.put(p, step, Modules.SHELTER.materials(p));
            return true;
        }
        for (BlockPos at : room(feet, step)) {
            if (!solid(p, at)) continue;
            Control.move(0, 0, swims, false);
            Hands.take(this, p);
            digging = true;
            Modules.SHELTER.dig(p, at);
            return true;
        }
        Control.move(step.getX() + 0.5 - p.posX, step.getZ() + 0.5 - p.posZ, true, false);
        return true;
    }

    /** @return whether it steers */
    boolean step(EntityPlayerSP p) {
        if (climbing > 0) {
            climbing--;
            digging = false;
            if (Control.playerSteers() || !p.isInWater() && p.onGround) climbing = 0;
            else if (stairs(p)) return true;
            else climbing = 0;
        }
        boolean under = p.isInsideOfMaterial(Material.WATER);
        if (!running && !(under && p.getAir() < LOW) || Control.playerSteers() || running && !under && p.getAir() >= ENOUGH) {
            stop();
            return false;
        }
        if (!running) Kyrox.LOG.info("Coming up for air at {}", new BlockPos(p));
        running = true;
        digging = false;
        if (!under) {
            Control.move(0, 0, true, false);
            return true;
        }
        BlockPos eyes = new BlockPos(p.posX, p.posY + p.getEyeHeight(), p.posZ);
        int[] next = Ascent.next(new Ascent.Cells() {
            @Override public boolean open(int x, int y, int z) {
                BlockPos at = eyes.add(x, y, z);
                IBlockState s = p.world.getBlockState(at);
                return s.getMaterial() != Material.LAVA && s.getCollisionBoundingBox(p.world, at) == null;
            }

            @Override public boolean air(int x, int y, int z) {
                return !p.world.getBlockState(eyes.add(x, y, z)).getMaterial().isLiquid();
            }
        });
        if (next == null) {
            // Closed in: through the ceiling.
            BlockPos at = eyes.up();
            // Digging takes five times as long without ground under the feet.
            Control.move(0, 0, !p.onGround && !footing(p), false);
            if (p.world.getBlockState(at).getCollisionBoundingBox(p.world, at) == null) {
                Control.move(0, 0, true, false);
                return true;
            }
            Hands.take(this, p);
            digging = true;
            Modules.SHELTER.dig(p, at);
            return true;
        }
        double dx = eyes.getX() + next[0] + 0.5 - p.posX, dz = eyes.getZ() + next[2] + 0.5 - p.posZ;
        // Near the middle it does not swing to and fro.
        if (Math.hypot(dx, dz) < 0.1) dx = dz = 0;
        // On the level it must not rise past the opening beside it.
        Control.move(dx, dz, next[1] > 0 || next[1] == 0 && p.posY + p.getEyeHeight() - eyes.getY() < 0.5, false);
        return true;
    }
}
