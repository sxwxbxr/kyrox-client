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
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Stops at deep edges like sneaking does (mixin.PlayerMixin); whoever falls all the same gets a block underneath. */
public final class AntiFall extends Module {
    private final Setting.Num depth = num("tiefe", "Brake before falls of more blocks than", 4, 2, 20, 1);
    /** Since the ground was left: by the own jump key, hit by something, rescue under way. */
    private boolean jumped, hit, rescuing;
    private Vec3 ground;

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

    private static boolean exempt(LocalPlayer p) {
        return p.getAbilities().flying || Modules.FLIGHT.active() || p.onClimbable() || p.isInWater() || p.isFallFlying() || p.isPassenger() || p.isSpectator();
    }

    /** The edge guard: the step this tick, shortened so that it does not lead over a deep drop. */
    public Vec3 guard(LocalPlayer p, Vec3 step) {
        // Sneaking keeps its own, stricter rule; upwards is a jump.
        if (!active() || step.y > 0 || !p.onGround() || p.isShiftKeyDown() || exempt(p) || BaritoneLink.pathing()) return step;
        AABB box = p.getBoundingBox();
        double[] to = Edge.clip(step.x, step.z, (x, z) -> Control.deep(p, box.move(x, 0, z), depth.asInt()));
        return new Vec3(to[0], step.y, to[1]);
    }

    @Override protected void onEnable(LocalPlayer p) {
        jumped = hit = rescuing = false;
        ground = p.position();
    }

    @Override protected void tick(LocalPlayer p) {
        if (p.onGround() || exempt(p)) {
            jumped = hit = rescuing = false;
            ground = p.position();
            return;
        }
        if (MC.options.keyJump.isDown() && p.getDeltaMovement().y > 0) jumped = true;
        hit |= p.hurtTime > 0;
        // A jump of one's own is meant; Baritone plans its falls, but not being hit.
        if (jumped || !hit && BaritoneLink.pathing()) return;
        boolean deep = Control.deep(p, p.getBoundingBox(), Math.max(1, depth.asInt() - p.fallDistance));
        // Once begun, the steering goes on until there is ground.
        rescuing |= deep;
        if (!rescuing) return;
        BlockPos placed = deep ? place(p) : null;
        Vec3 to = placed != null ? Vec3.atCenterOf(placed) : ground;
        double x = to.x - p.getX(), z = to.z - p.getZ();
        Control.move(Math.abs(x) < 0.2 ? 0 : x, Math.abs(z) < 0.2 ? 0 : z, false, false);
    }

    /** One block as close under the feet as there is a face to click on, or null. */
    private BlockPos place(LocalPlayer p) {
        List<Integer> slots = Modules.SHELTER.materials(p);
        if (slots.isEmpty()) return null;
        BlockPos under = BlockPos.containing(p.getX(), Mth.floor(p.getY() + 1e-3) - 1, p.getZ());
        List<BlockPos> cells = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(under.offset(-2, -3, -2), under.offset(2, 0, 2)))
            if (p.level().getBlockState(at).canBeReplaced() && p.getEyePosition().distanceTo(Vec3.atCenterOf(at)) <= p.blockInteractionRange()) cells.add(at.immutable());
        // Right below first, then the neighbours it can be built on from.
        cells.sort(Comparator.<BlockPos>comparingDouble(at -> Math.max(Math.abs(at.getX() + 0.5 - p.getX()), Math.abs(at.getZ() + 0.5 - p.getZ())))
                .thenComparingInt(at -> -at.getY()));
        Hands.take(this, p);
        for (BlockPos at : cells) if (Shelter.put(p, at, slots)) return at;
        return null;
    }
}
