package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Steady;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/** Movement and look set by a module. Pressing a movement key always wins. */
public final class Control {
    private static boolean wanted, jump, sprint, sneak, force;
    private static double dx, dz;
    private static int dug;

    private Control() {}

    /** Direction in world coordinates for the next tick only; zero stands still. */
    public static void move(double x, double z, boolean jumping, boolean sprinting) {
        wanted = true;
        force = sneak = false;
        dx = x;
        dz = z;
        jump = jumping;
        sprint = sprinting;
    }

    /** Stands still and sneaks. @param overKeys even while movement keys are pressed */
    public static void stand(boolean overKeys) {
        move(0, 0, false, false);
        sneak = true;
        force = overKeys;
    }

    public static boolean playerSteers() {
        Options o = Minecraft.getInstance().options;
        return o.keyUp.isDown() || o.keyDown.isDown() || o.keyLeft.isDown() || o.keyRight.isDown() || o.keyJump.isDown();
    }

    /** Baritone swims up while it digs. In shallow water the look then swings between two blocks and none of them ever breaks. */
    private static void standInWater(MovementInputUpdateEvent e) {
        var p = e.getEntity();
        // Between two hits it does not press the key for a moment.
        dug = BaritoneLink.digging() ? 10 : dug - 1;
        if (dug > 0 && !playerSteers() && p.isInWater() && !p.isUnderWater() && !p.level().noCollision(p, p.getBoundingBox().expandTowards(0, -1.2, 0))) e.getInput().jumping = false;
    }

    static void apply(MovementInputUpdateEvent e) {
        standInWater(e);
        if (!wanted) return;
        wanted = false;
        if (playerSteers() && !force) return;
        double yaw = Math.toRadians(e.getEntity().getYRot()), length = Math.hypot(dx, dz);
        double forward = 0, left = 0;
        if (length > 1e-3) {
            forward = (-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / length;
            left = (Math.cos(yaw) * dx + Math.sin(yaw) * dz) / length;
        }
        var input = e.getInput();
        float scale = sneak ? 0.3f : 1;
        input.up = forward > 0.3;
        input.down = forward < -0.3;
        input.left = left > 0.3;
        input.right = left < -0.3;
        input.jumping = jump;
        input.shiftKeyDown = sneak;
        input.forwardImpulse = (float) forward * scale;
        input.leftImpulse = (float) left * scale;
        // There is no sprint key in the input here; the game keeps it up while walking forward.
        if (sprint && !sneak && input.up && e.getEntity() instanceof LocalPlayer p && p.getFoodData().getFoodLevel() > 6) p.setSprinting(true);
    }

    /** Towards it, but no faster than a head turns. */
    public static void turn(LocalPlayer p, Vec3 at, float most) {
        float yaw = p.getYRot(), pitch = p.getXRot();
        look(p, at);
        p.setYRot(Steady.turn(yaw, p.getYRot(), most));
        p.setXRot(Steady.turn(pitch, p.getXRot(), most));
    }

    public static void look(LocalPlayer p, Vec3 at) {
        Vec3 d = at.subtract(p.getEyePosition());
        p.setYRot((float) Math.toDegrees(Mth.atan2(-d.x, d.z)));
        p.setXRot((float) -Math.toDegrees(Mth.atan2(d.y, d.horizontalDistance())));
    }

    /** A jump leads onto the block in the way; before a wall it would only be hopping. */
    public static boolean climbs(LocalPlayer p, double dx, double dz) {
        double l = Math.hypot(dx, dz);
        return l > 1e-3 && p.horizontalCollision && p.onGround() && p.level().noCollision(p, p.getBoundingBox().move(dx * 0.6 / l, 1.05, dz * 0.6 / l));
    }

    /** Walking straight to this place stays out of walls, lava, fire and deep drops. */
    public static boolean walkable(LocalPlayer p, double tx, double tz) {
        double x = p.getX(), z = p.getZ(), y = Math.floor(p.getY() + 0.01);
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(tx - x, tz - z) / 0.8));
        for (int i = 1; i <= steps; i++) {
            double sx = x + (tx - x) * i / steps, sz = z + (tz - z) * i / steps;
            double floor = floor(p, sx, y, sz);
            if (Double.isNaN(floor)) return false;
            y = floor;
        }
        return true;
    }

    /** Height of the feet on the ground from one block up to {@code walkDepth} down, NaN when there is none or it hurts. */
    private static double floor(LocalPlayer p, double x, double y, double z) {
        for (int down = -1; down <= Modules.ANTI_FALL.walkDepth(); down++) {
            BlockPos feet = BlockPos.containing(x, y - down, z), below = feet.below();
            BlockState ground = p.level().getBlockState(below);
            var shape = ground.getCollisionShape(p.level(), below);
            if (dangerous(p.level().getBlockState(feet)) || dangerous(ground)) return Double.NaN;
            if (shape.isEmpty()) continue;
            double top = below.getY() + shape.max(Direction.Axis.Y);
            AABB body = p.getDimensions(p.getPose()).makeBoundingBox(x, top + 0.01, z);
            if (p.level().noCollision(p, body.deflate(0.05, 0, 0.05))) return Math.floor(top + 0.01);
            if (down >= 0) return Double.NaN;
        }
        return Double.NaN;
    }

    /** Nothing to land on within this depth below the box, or lava. Water is a soft landing. */
    public static boolean deep(LocalPlayer p, AABB box, double depth) {
        for (int i = 0; i < depth; i++) {
            AABB strip = new AABB(box.minX, box.minY - Math.min(i + 1, depth), box.minZ, box.maxX, box.minY - i, box.maxZ);
            if (!p.level().noCollision(p, strip)) return false;
            boolean water = false;
            for (BlockPos at : BlockPos.betweenClosed(BlockPos.containing(strip.minX + 1e-6, strip.minY + 1e-6, strip.minZ + 1e-6),
                    BlockPos.containing(strip.maxX - 1e-6, strip.maxY - 1e-6, strip.maxZ - 1e-6))) {
                var fluid = p.level().getFluidState(at);
                if (fluid.is(FluidTags.LAVA)) return true;
                water |= fluid.is(FluidTags.WATER);
            }
            if (water) return false;
        }
        // Ground exactly at the limit counts; above, only what reaches into a strip, or lava would hide behind its own floor.
        return p.level().noCollision(p, new AABB(box.minX, box.minY - depth - 0.001, box.minZ, box.maxX, box.minY - depth, box.maxZ));
    }

    /** Whether one of the neighbouring places is a drop, so that a jump or a hop is not safe here. */
    public static boolean besideCliff(LocalPlayer p) {
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (deep(p, p.getBoundingBox().move(x, 0, z), Modules.ANTI_FALL.walkDepth())) return true;
        return false;
    }

    private static boolean dangerous(BlockState s) {
        return s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.CACTUS)
                || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.COBWEB);
    }
}
