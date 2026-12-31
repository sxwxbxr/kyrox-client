package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Ascent;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.util.math.BlockPos;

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
    private boolean footing(EntityPlayerSP p) {
        BlockPos below = new BlockPos(p).down();
        if (!p.world.getBlockState(below).getBlock().isReplaceable(p.world, below)) return true;
        Hands.take(this, p);
        return Shelter.put(p, below, Modules.SHELTER.materials(p));
    }

    /** @return whether it steers */
    boolean step(EntityPlayerSP p) {
        if (climbing > 0) {
            climbing--;
            if (Control.playerSteers() || !p.isInWater()) climbing = 0;
            else {
                if (!p.onGround) footing(p);
                Control.move(0, 0, true, false);
                return true;
            }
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
