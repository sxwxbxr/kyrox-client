package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Edge;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.util.MovementInput;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Stops at deep edges like sneaking does (asked by Hooks); whoever falls all the same gets a block underneath. */
public final class AntiFall extends Module {
    private final Setting.Num depth = num("tiefe", "Bremsen ab mehr Blöcken Falltiefe als", 4, 2, 20, 1);
    /** Since the ground was left: by the own jump key, hit by something, rescue under way. */
    private boolean jumped, hit, rescuing;
    private Vec3d ground;

    public AntiFall() {
        super(Category.BEWEGEN, "antifall", "AntiFall");
    }

    /** How far down AutoFight and the other own steering go: never further than the guard lets them. */
    public int walkDepth() {
        return active() ? Math.min(3, depth.asInt()) : 3;
    }

    public boolean rescuing() {
        return active() && rescuing;
    }

    private static boolean exempt(EntityPlayerSP p) {
        return p.capabilities.isFlying || Modules.FLIGHT.active() || p.isOnLadder() || p.isInWater() || p.isElytraFlying() || p.isRiding() || p.isSpectator();
    }

    /**
     * The edge guard, without a mixin: works out the step this tick will make and, where it would lead over a deep drop,
     * makes the shortened one the speed and drops the input.
     */
    public void guard(EntityPlayerSP p, MovementInput in) {
        // Sneaking keeps its own, stricter rule; jumping is meant.
        if (!active() || !p.onGround || p.motionY > 0 || in.sneak || in.jump || exempt(p) || BaritoneLink.pathing()) return;
        // As EntityPlayerSP and EntityLivingBase.travel compute it after this event.
        double slow = p.isHandActive() ? 0.2 * 0.98 : 0.98;
        double strafe = in.moveStrafe * slow, forward = in.moveForward * slow;
        double speed = p.getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED).getAttributeValue();
        // Sprinting may still begin this tick.
        if (!p.isSprinting() && in.moveForward >= 0.8f) speed *= 1.3;
        BlockPos under = new BlockPos(p.posX, p.getEntityBoundingBox().minY - 1, p.posZ);
        IBlockState state = p.world.getBlockState(under);
        double friction = state.getBlock().getSlipperiness(state, p.world, under, p) * 0.91;
        double push = speed * 0.16277136 / (friction * friction * friction) / Math.max(1, Math.sqrt(strafe * strafe + forward * forward));
        double yaw = Math.toRadians(p.rotationYaw), sin = Math.sin(yaw), cos = Math.cos(yaw);
        double x = (Math.abs(p.motionX) < 0.003 ? 0 : p.motionX) + (strafe * cos - forward * sin) * push;
        double z = (Math.abs(p.motionZ) < 0.003 ? 0 : p.motionZ) + (forward * cos + strafe * sin) * push;
        AxisAlignedBB box = p.getEntityBoundingBox();
        double[] to = Edge.clip(x, z, (a, b) -> Control.deep(p, box.offset(a, 0, b), depth.asInt()));
        if (to[0] == x && to[1] == z) return;
        p.motionX = to[0];
        p.motionZ = to[1];
        in.moveStrafe = in.moveForward = 0;
    }

    @Override protected void onEnable(EntityPlayerSP p) {
        jumped = hit = rescuing = false;
        ground = p.getPositionVector();
    }

    @Override protected void tick(EntityPlayerSP p) {
        if (p.onGround || exempt(p)) {
            jumped = hit = rescuing = false;
            ground = p.getPositionVector();
            return;
        }
        if (MC.gameSettings.keyBindJump.isKeyDown() && p.motionY > 0) jumped = true;
        hit |= p.hurtTime > 0;
        // A jump of one's own is meant; Baritone plans its falls, but not being hit.
        if (jumped || !hit && BaritoneLink.pathing()) return;
        boolean deep = Control.deep(p, p.getEntityBoundingBox(), Math.max(1, depth.asInt() - p.fallDistance));
        // Once begun, the steering goes on until there is ground.
        rescuing |= deep;
        if (!rescuing) return;
        BlockPos placed = deep ? place(p) : null;
        Vec3d to = placed != null ? new Vec3d(placed).add(0.5, 0.5, 0.5) : ground;
        double x = to.x - p.posX, z = to.z - p.posZ;
        Control.move(Math.abs(x) < 0.2 ? 0 : x, Math.abs(z) < 0.2 ? 0 : z, false, false);
    }

    /** One block as close under the feet as there is a face to click on, or null. */
    private BlockPos place(EntityPlayerSP p) {
        List<Integer> slots = Modules.SHELTER.materials(p);
        if (slots.isEmpty()) return null;
        BlockPos under = new BlockPos(p.posX, MathHelper.floor(p.posY + 1e-3) - 1, p.posZ);
        Vec3d eye = p.getPositionEyes(1);
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos at : BlockPos.getAllInBox(under.add(-2, -3, -2), under.add(2, 0, 2)))
            if (p.world.getBlockState(at).getBlock().isReplaceable(p.world, at) && eye.distanceTo(new Vec3d(at).add(0.5, 0.5, 0.5)) <= MC.playerController.getBlockReachDistance()) cells.add(at);
        // Right below first, then the neighbours it can be built on from.
        cells.sort(Comparator.<BlockPos>comparingDouble(at -> Math.max(Math.abs(at.getX() + 0.5 - p.posX), Math.abs(at.getZ() + 0.5 - p.posZ)))
                .thenComparingInt(at -> -at.getY()));
        Hands.take(this, p);
        for (BlockPos at : cells) if (Shelter.put(p, at, slots)) return at;
        return null;
    }
}
