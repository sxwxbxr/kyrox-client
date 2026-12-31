package com.sxwxbxr.kyrox.modules;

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

    /** Longest climb on blocks it puts into the water. */
    private static final int CLIMB = 100;

    private boolean running, digging;
    private int climbing;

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

    /** Baritone does not get out of water two blocks deep. */
    void climb() {
        climbing = CLIMB;
    }

    /** @return whether there is something to stand on right below */
    private boolean footing(LocalPlayer p) {
        BlockPos below = p.blockPosition().below();
        if (!p.level().getBlockState(below).canBeReplaced()) return true;
        Hands.take(this, p);
        return Shelter.put(p, below, Modules.SHELTER.materials(p));
    }

    /** @return whether it steers */
    boolean step(LocalPlayer p) {
        if (climbing > 0) {
            climbing--;
            if (Control.playerSteers() || !p.isInWater()) climbing = 0;
            else {
                if (!p.onGround()) footing(p);
                Control.move(0, 0, true, false);
                return true;
            }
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
        p.getInventory().setSelectedSlot(Items.AutoTool.best(p, p.level().getBlockState(at)));
        Control.look(p, Vec3.atCenterOf(at));
        if (Minecraft.getInstance().gameMode.continueDestroyBlock(at, Direction.DOWN)) p.swing(InteractionHand.MAIN_HAND);
    }
}
