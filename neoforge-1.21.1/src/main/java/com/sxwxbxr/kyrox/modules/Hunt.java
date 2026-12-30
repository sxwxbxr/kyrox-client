package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Way;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Goes after a witch around corners and, during unattended mining, through a few blocks. Everywhere else blocks may belong to somebody. */
final class Hunt {
    /** Ticks spent on one enemy before it is given up, and for how long. */
    private static final int LIMIT = 200, IGNORE = 400;

    private final Map<Integer, Long> given = new HashMap<>();
    private int target = -1, spent;
    private long now, planned, stepped = -1000, dug = -1000;
    private Way.Step step;
    private BlockPos from;
    private boolean digging;

    boolean digging() {
        return digging;
    }

    /** Call once per tick. */
    void tick(long time) {
        now = time;
        digging = false;
    }

    void reset() {
        given.clear();
        target = -1;
        step = null;
        digging = false;
        stepped = -1000;
    }

    /** This one is being hunted right now. */
    boolean after(LivingEntity e) {
        return e.getId() == target && now - stepped < 20;
    }

    /** It stands in reach, so the time starts again. */
    void arrived(LivingEntity e) {
        if (e.getId() == target) spent = 0;
    }

    /** Whether there is a way to it that is not tried in vain. */
    boolean leads(LocalPlayer p, LivingEntity e, double reach) {
        if (given.getOrDefault(e.getId(), 0L) > now) return false;
        if (e.getId() != target) {
            if (target >= 0 && now - stepped < 20) return false;
            target = e.getId();
            spent = 0;
            planned = 0;
        }
        BlockPos feet = landing(p, BlockPos.containing(p.getX(), p.getY() + 0.01, p.getZ()));
        if (now >= planned || !feet.equals(from) && p.onGround() && now - dug > 2) {
            from = feet;
            planned = now + 10;
            BlockPos to = e.blockPosition().subtract(feet);
            step = Way.next(new Cells(p, e, feet, reach), to.getX(), to.getY(), to.getZ());
        }
        return step != null;
    }

    /** On the way down the edge still carries the body when its middle is already past it: then the step below counts, or the plan leads back up. */
    private static BlockPos landing(LocalPlayer p, BlockPos feet) {
        for (int i = 1; i <= 3; i++) {
            BlockPos at = feet.below(i);
            if (Control.dangerous(p.level().getBlockState(at))) return feet;
            if (!(p.level().getBlockState(at).getCollisionShape(p.level(), at).isEmpty())) return feet.below(i - 1);
        }
        return feet;
    }

    void step(LocalPlayer p, LivingEntity e) {
        if (step == null) return;
        if (now - stepped > 20) Kyrox.LOG.info("Going after {} at {}", e.getType(), e.blockPosition().toShortString());
        stepped = now;
        if (++spent > LIMIT) {
            Kyrox.LOG.info("Did not get to {} in time", e.getType());
            given.put(e.getId(), now + IGNORE);
            step = null;
            return;
        }
        for (int[] d : step.dig()) {
            BlockPos at = from.offset(d[0], d[1], d[2]);
            if (p.level().getBlockState(at).getCollisionShape(p.level(), at).isEmpty()) continue;
            // On the edge between two cells each has a plan of its own, and every change starts the block anew.
            double mx = from.getX() + 0.5 - p.getX(), mz = from.getZ() + 0.5 - p.getZ();
            boolean off = Math.max(Math.abs(mx), Math.abs(mz)) > 0.25;
            Control.move(off ? mx : 0, off ? mz : 0, false, false);
            dug = now;
            planned = now + 2;
            Hands.take(this, p);
            digging = true;
            Surface.dig(p, at);
            return;
        }
        double x = from.getX() + step.x() + 0.5, z = from.getZ() + step.z() + 0.5;
        Control.look(p, new Vec3(x, p.getEyeY(), z));
        Control.move(x - p.getX(), z - p.getZ(), step.y() > 0 && p.onGround(), step.y() == 0);
    }

    private static final class Cells implements Way.Cells {
        private final LocalPlayer p;
        private final LivingEntity e;
        private final BlockPos feet;
        private final double reach;
        private final boolean digs = Modules.AFK_MINING.active();
        private final Map<BlockState, Integer> known = new HashMap<>();

        Cells(LocalPlayer p, LivingEntity e, BlockPos feet, double reach) {
            this.p = p;
            this.e = e;
            this.feet = feet;
            this.reach = reach;
        }

        @Override public int ticks(int x, int y, int z) {
            BlockPos at = feet.offset(x, y, z);
            BlockState s = p.level().getBlockState(at);
            if (Control.dangerous(s)) return -1;
            // Not to where the breath runs out.
            if (!s.getFluidState().isEmpty() && !p.level().getFluidState(at.above()).isEmpty()) return -1;
            if (s.getCollisionShape(p.level(), at).isEmpty()) return 0;
            if (!digs || s.hasBlockEntity() || s.getBlock() instanceof FallingBlock) return -1;
            // Nothing that lets water or lava in or comes down.
            for (Direction d : Direction.values()) if (!p.level().getFluidState(at.relative(d)).isEmpty()) return -1;
            if (p.level().getBlockState(at.above()).getBlock() instanceof FallingBlock) return -1;
            return known.computeIfAbsent(s, k -> {
                float hardness = k.getDestroySpeed(p.level(), at);
                ItemStack tool = p.getInventory().getItem(Items.AutoTool.best(p, k));
                boolean right = !k.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(k);
                double ticks = 3 + hardness * (right ? 30 : 100) / Math.max(1, tool.getDestroySpeed(k));
                return hardness < 0 || ticks > 60 ? -1 : (int) Math.ceil(ticks);
            });
        }

        @Override public boolean floor(int x, int y, int z) {
            BlockPos at = feet.offset(x, y, z);
            BlockState s = p.level().getBlockState(at);
            return !Control.dangerous(s) && !s.getCollisionShape(p.level(), at).isEmpty();
        }

        @Override public boolean goal(int x, int y, int z) {
            Vec3 eyes = Vec3.atBottomCenterOf(feet.offset(x, y, z)).add(0, p.getEyeHeight(), 0);
            if (e.getBoundingBox().inflate(0.1).distanceToSqr(eyes) > (reach - 0.4) * (reach - 0.4)) return false;
            return p.level().clip(new ClipContext(eyes, e.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
        }
    }
}
