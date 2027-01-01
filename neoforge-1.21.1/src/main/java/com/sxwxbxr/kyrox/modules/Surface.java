package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaseGuard;
import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Ascent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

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
    private Direction way;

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
    private boolean footing(LocalPlayer p) {
        BlockPos below = p.blockPosition().below();
        if (!p.level().getBlockState(below).canBeReplaced()) return true;
        if (beside(below)) return false;
        Hands.take(this, p);
        return Shelter.put(p, below, Modules.SHELTER.materials(p));
    }

    /** So close to the base nothing is dug or placed. */
    private static boolean beside(BlockPos at) {
        return BaseGuard.beside(at.getX(), at.getY(), at.getZ());
    }

    private static boolean solid(LocalPlayer p, BlockPos at) {
        return !p.level().getBlockState(at).getCollisionShape(p.level(), at).isEmpty();
    }

    /** What has to go before one step up. @param step the block to stand on afterwards */
    private static BlockPos[] room(BlockPos feet, BlockPos step) {
        return new BlockPos[] {feet.above(2), step.above(2), step.above()};
    }

    /** Blocks to dig or place for a step this way, -1 when there is none. */
    private static int work(LocalPlayer p, BlockPos feet, BlockPos step) {
        int n = solid(p, step) ? 0 : 1;
        // In the middle of a lake there is nothing to put a block against.
        if (n > 0 && (beside(step) || java.util.Arrays.stream(Direction.values()).noneMatch(d -> solid(p, step.relative(d))))) return -1;
        for (BlockPos at : room(feet, step)) {
            if (p.level().getFluidState(at).is(FluidTags.LAVA)) return -1;
            if (!solid(p, at)) continue;
            if (beside(at)) return -1;
            if (p.level().getBlockState(at).getDestroySpeed(p.level(), at) < 0) return -1;
            for (Direction d : Direction.values()) if (p.level().getFluidState(at.relative(d)).is(FluidTags.LAVA)) return -1;
            n += 2;
        }
        return n;
    }

    /** Straight to the nearest wall. @return whether there is one */
    private static boolean ashore(LocalPlayer p, BlockPos feet) {
        Direction nearest = null;
        int least = FAR;
        for (Direction d : Direction.Plane.HORIZONTAL)
            for (int i = 1; i < least; i++) {
                BlockPos at = feet.relative(d, i);
                if (p.level().getFluidState(at).is(FluidTags.LAVA)) break;
                if (!solid(p, at)) continue;
                least = i;
                nearest = d;
            }
        if (nearest == null) return false;
        Control.move(nearest.getStepX(), nearest.getStepZ(), true, false);
        return true;
    }

    /** One block up and to the side, again and again. @return whether it goes on */
    private boolean stairs(LocalPlayer p) {
        BlockPos feet = p.blockPosition();
        if (!feet.equals(from)) {
            from = feet;
            way = null;
            int least = Integer.MAX_VALUE;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                int n = work(p, feet, feet.relative(d));
                if (n < 0 || n >= least) continue;
                least = n;
                way = d;
            }
        }
        if (way == null) return ashore(p, feet);
        BlockPos step = feet.relative(way);
        // Digging takes five times as long without ground under the feet.
        boolean swims = !p.onGround() && !footing(p);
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
            dig(p, at);
            return true;
        }
        Control.move(step.getX() + 0.5 - p.getX(), step.getZ() + 0.5 - p.getZ(), true, false);
        return true;
    }

    /** @return whether it steers */
    boolean step(LocalPlayer p) {
        if (climbing > 0) {
            climbing--;
            digging = false;
            if (Control.playerSteers() || !p.isInWater() && p.onGround()) climbing = 0;
            else if (stairs(p)) return true;
            else climbing = 0;
        }
        boolean under = p.isUnderWater();
        if (!running && !(under && p.getAirSupply() < LOW) || Control.playerSteers() || running && !under && p.getAirSupply() >= ENOUGH) {
            stop();
            return false;
        }
        if (!running) Kyrox.LOG.info("Coming up for air at {}", p.blockPosition().toShortString());
        running = true;
        digging = false;
        if (!under) {
            Control.move(0, 0, true, false);
            return true;
        }
        BlockPos eyes = BlockPos.containing(p.getEyePosition());
        int[] next = Ascent.next(new Ascent.Cells() {
            @Override public boolean open(int x, int y, int z) {
                BlockPos at = eyes.offset(x, y, z);
                BlockState s = p.level().getBlockState(at);
                return !s.getFluidState().is(FluidTags.LAVA) && s.getCollisionShape(p.level(), at).isEmpty();
            }

            @Override public boolean air(int x, int y, int z) {
                return p.level().getFluidState(eyes.offset(x, y, z)).isEmpty();
            }
        });
        if (next == null) {
            // Closed in: through the ceiling.
            BlockPos at = eyes.above();
            // Digging takes five times as long without ground under the feet.
            Control.move(0, 0, !p.onGround() && !footing(p), false);
            if (p.level().getBlockState(at).getCollisionShape(p.level(), at).isEmpty()) {
                Control.move(0, 0, true, false);
                return true;
            }
            // No other way to air: then also beside the base, but never in it.
            if (BaseGuard.closed(at.getX(), at.getY(), at.getZ())) return true;
            Hands.take(this, p);
            digging = true;
            dig(p, at);
            return true;
        }
        double dx = eyes.getX() + next[0] + 0.5 - p.getX(), dz = eyes.getZ() + next[2] + 0.5 - p.getZ();
        // Near the middle it does not swing to and fro.
        if (Math.hypot(dx, dz) < 0.1) dx = dz = 0;
        // On the level it must not rise past the opening beside it.
        Control.move(dx, dz, next[1] > 0 || next[1] == 0 && p.getEyeY() - eyes.getY() < 0.5, false);
        return true;
    }

    static void dig(LocalPlayer p, BlockPos at) {
        p.getInventory().selected = Items.AutoTool.best(p, p.level().getBlockState(at));
        Control.look(p, Vec3.atCenterOf(at));
        if (Minecraft.getInstance().gameMode.continueDestroyBlock(at, Direction.DOWN)) p.swing(InteractionHand.MAIN_HAND);
    }
}
