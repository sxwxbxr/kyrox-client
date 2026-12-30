package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Steady;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovementInput;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.client.event.InputUpdateEvent;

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
        GameSettings o = Minecraft.getMinecraft().gameSettings;
        return o.keyBindForward.isKeyDown() || o.keyBindBack.isKeyDown() || o.keyBindLeft.isKeyDown() || o.keyBindRight.isKeyDown() || o.keyBindJump.isKeyDown();
    }

    /** Baritone swims up while it digs. In shallow water the look then swings between two blocks and none of them ever breaks. */
    private static void standInWater(InputUpdateEvent e) {
        net.minecraft.entity.player.EntityPlayer p = e.getEntityPlayer();
        // Between two hits it does not press the key for a moment.
        dug = BaritoneLink.digging() ? 10 : dug - 1;
        if (dug > 0 && !playerSteers() && p.isInWater() && !p.isInsideOfMaterial(Material.WATER) && !p.world.getCollisionBoxes(p, p.getEntityBoundingBox().expand(0, -1.2, 0)).isEmpty()) e.getMovementInput().jump = false;
    }

    static void apply(InputUpdateEvent e) {
        standInWater(e);
        if (!wanted) return;
        wanted = false;
        if (playerSteers() && !force) return;
        double yaw = Math.toRadians(e.getEntityPlayer().rotationYaw), length = Math.hypot(dx, dz);
        double forward = 0, left = 0;
        if (length > 1e-3) {
            forward = (-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / length;
            left = (Math.cos(yaw) * dx + Math.sin(yaw) * dz) / length;
        }
        MovementInput in = e.getMovementInput();
        in.forwardKeyDown = forward > 0.3;
        in.backKeyDown = forward < -0.3;
        in.leftKeyDown = left > 0.3;
        in.rightKeyDown = left < -0.3;
        in.jump = jump;
        in.sneak = sneak;
        float slow = sneak ? 0.3f : 1;
        in.moveForward = (float) forward * slow;
        in.moveStrafe = (float) left * slow;
        if (sprint && forward > 0.8) e.getEntityPlayer().setSprinting(true);
    }

    /** Towards it, but no faster than a head turns. */
    public static void turn(EntityPlayerSP p, Vec3d at, float most) {
        float yaw = p.rotationYaw, pitch = p.rotationPitch;
        look(p, at);
        p.rotationYaw = Steady.turn(yaw, p.rotationYaw, most);
        p.rotationPitch = Steady.turn(pitch, p.rotationPitch, most);
    }

    public static void look(EntityPlayerSP p, Vec3d at) {
        Vec3d d = at.subtract(p.getPositionEyes(1));
        p.rotationYaw = (float) Math.toDegrees(MathHelper.atan2(-d.x, d.z));
        p.rotationPitch = (float) -Math.toDegrees(MathHelper.atan2(d.y, Math.hypot(d.x, d.z)));
    }

    /** A jump leads onto the block in the way; before a wall it would only be hopping. */
    public static boolean climbs(EntityPlayerSP p, double dx, double dz) {
        double l = Math.hypot(dx, dz);
        return l > 1e-3 && p.collidedHorizontally && p.onGround && p.world.getCollisionBoxes(p, p.getEntityBoundingBox().offset(dx * 0.6 / l, 1.05, dz * 0.6 / l)).isEmpty();
    }

    /** Walking straight to this place stays out of walls, lava, fire and deep drops. */
    public static boolean walkable(EntityPlayerSP p, double tx, double tz) {
        double x = p.posX, z = p.posZ, y = Math.floor(p.posY + 0.01);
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
    private static double floor(EntityPlayerSP p, double x, double y, double z) {
        for (int down = -1; down <= Modules.ANTI_FALL.walkDepth(); down++) {
            BlockPos feet = new BlockPos(x, y - down, z), below = feet.down();
            IBlockState ground = p.world.getBlockState(below);
            AxisAlignedBB shape = ground.getCollisionBoundingBox(p.world, below);
            if (dangerous(p.world.getBlockState(feet)) || dangerous(ground)) return Double.NaN;
            if (shape == null) continue;
            double top = below.getY() + shape.maxY;
            AxisAlignedBB body = new AxisAlignedBB(x - p.width / 2, top + 0.01, z - p.width / 2, x + p.width / 2, top + 0.01 + p.height, z + p.width / 2);
            if (p.world.getCollisionBoxes(p, body.grow(-0.05, 0, -0.05)).isEmpty()) return Math.floor(top + 0.01);
            if (down >= 0) return Double.NaN;
        }
        return Double.NaN;
    }

    /** Nothing to land on within this depth below the box, or lava. Water is a soft landing. */
    public static boolean deep(EntityPlayerSP p, AxisAlignedBB box, double depth) {
        for (int i = 0; i < depth; i++) {
            AxisAlignedBB strip = new AxisAlignedBB(box.minX, box.minY - Math.min(i + 1, depth), box.minZ, box.maxX, box.minY - i, box.maxZ);
            if (!p.world.getCollisionBoxes(p, strip).isEmpty()) return false;
            boolean water = false;
            for (BlockPos at : BlockPos.getAllInBox(new BlockPos(strip.minX + 1e-6, strip.minY + 1e-6, strip.minZ + 1e-6),
                    new BlockPos(strip.maxX - 1e-6, strip.maxY - 1e-6, strip.maxZ - 1e-6))) {
                Material m = p.world.getBlockState(at).getMaterial();
                if (m == Material.LAVA) return true;
                water |= m == Material.WATER;
            }
            if (water) return false;
        }
        // Ground exactly at the limit counts; above, only what reaches into a strip, or lava would hide behind its own floor.
        return p.world.getCollisionBoxes(p, new AxisAlignedBB(box.minX, box.minY - depth - 0.001, box.minZ, box.maxX, box.minY - depth, box.maxZ)).isEmpty();
    }

    /** Whether one of the neighbouring places is a drop, so that a jump or a hop is not safe here. */
    public static boolean besideCliff(EntityPlayerSP p) {
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (deep(p, p.getEntityBoundingBox().offset(x, 0, z), Modules.ANTI_FALL.walkDepth())) return true;
        return false;
    }

    private static boolean dangerous(IBlockState s) {
        Material m = s.getMaterial();
        return m == Material.LAVA || m == Material.FIRE || m == Material.CACTUS || s.getBlock() == Blocks.MAGMA || s.getBlock() == Blocks.WEB;
    }
}
