package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Way;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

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
    boolean after(EntityLivingBase e) {
        return e.getEntityId() == target && now - stepped < 20;
    }

    /** It stands in reach, so the time starts again. */
    void arrived(EntityLivingBase e) {
        if (e.getEntityId() == target) spent = 0;
    }

    /** Whether there is a way to it that is not tried in vain. */
    boolean leads(EntityPlayerSP p, EntityLivingBase e, double reach) {
        if (given.getOrDefault(e.getEntityId(), 0L) > now) return false;
        if (e.getEntityId() != target) {
            if (target >= 0 && now - stepped < 20) return false;
            target = e.getEntityId();
            spent = 0;
            planned = 0;
        }
        BlockPos feet = landing(p, new BlockPos(p.posX, p.posY + 0.01, p.posZ));
        if (now >= planned || !feet.equals(from) && p.onGround && now - dug > 2) {
            from = feet;
            planned = now + 10;
            BlockPos to = new BlockPos(e).subtract(feet);
            step = Way.next(new Cells(p, e, feet, reach), to.getX(), to.getY(), to.getZ());
        }
        return step != null;
    }

    /** On the way down the edge still carries the body when its middle is already past it: then the step below counts, or the plan leads back up. */
    private static BlockPos landing(EntityPlayerSP p, BlockPos feet) {
        for (int i = 1; i <= 3; i++) {
            BlockPos at = feet.down(i);
            if (Control.dangerous(p.world.getBlockState(at))) return feet;
            if (!(p.world.getBlockState(at).getCollisionBoundingBox(p.world, at) == null)) return feet.down(i - 1);
        }
        return feet;
    }

    void step(EntityPlayerSP p, EntityLivingBase e) {
        if (step == null) return;
        if (now - stepped > 20) Kyrox.LOG.info("Going after {} at {}", e.getName(), new BlockPos(e));
        stepped = now;
        if (++spent > LIMIT) {
            Kyrox.LOG.info("Did not get to {} in time", e.getName());
            given.put(e.getEntityId(), now + IGNORE);
            step = null;
            return;
        }
        for (int[] d : step.dig()) {
            BlockPos at = from.add(d[0], d[1], d[2]);
            if (p.world.getBlockState(at).getCollisionBoundingBox(p.world, at) == null) continue;
            // On the edge between two cells each has a plan of its own, and every change starts the block anew.
            double mx = from.getX() + 0.5 - p.posX, mz = from.getZ() + 0.5 - p.posZ;
            boolean off = Math.max(Math.abs(mx), Math.abs(mz)) > 0.25;
            Control.move(off ? mx : 0, off ? mz : 0, false, false);
            dug = now;
            planned = now + 2;
            Hands.take(this, p);
            digging = true;
            Modules.SHELTER.dig(p, at);
            return;
        }
        double x = from.getX() + step.x() + 0.5, z = from.getZ() + step.z() + 0.5;
        Control.look(p, new Vec3d(x, p.posY + p.getEyeHeight(), z));
        Control.move(x - p.posX, z - p.posZ, step.y() > 0 && p.onGround, step.y() == 0);
    }

    private static final class Cells implements Way.Cells {
        private final EntityPlayerSP p;
        private final EntityLivingBase e;
        private final BlockPos feet;
        private final double reach;
        private final boolean digs = Modules.AFK_MINING.active();
        private final Map<IBlockState, Integer> known = new HashMap<>();

        Cells(EntityPlayerSP p, EntityLivingBase e, BlockPos feet, double reach) {
            this.p = p;
            this.e = e;
            this.feet = feet;
            this.reach = reach;
        }

        @Override public int ticks(int x, int y, int z) {
            BlockPos at = feet.add(x, y, z);
            IBlockState s = p.world.getBlockState(at);
            if (Control.dangerous(s)) return -1;
            // Not to where the breath runs out.
            if (s.getMaterial().isLiquid() && p.world.getBlockState(at.up()).getMaterial().isLiquid()) return -1;
            if (s.getCollisionBoundingBox(p.world, at) == null) return 0;
            if (!digs || s.getBlock().hasTileEntity(s) || s.getBlock() instanceof BlockFalling) return -1;
            // Nothing that lets water or lava in or comes down.
            for (EnumFacing d : EnumFacing.values()) if (p.world.getBlockState(at.offset(d)).getMaterial().isLiquid()) return -1;
            if (p.world.getBlockState(at.up()).getBlock() instanceof BlockFalling) return -1;
            return known.computeIfAbsent(s, k -> {
                float hardness = k.getBlockHardness(p.world, at);
                ItemStack tool = p.inventory.getStackInSlot(Items.AutoTool.best(p, k));
                boolean right = k.getMaterial().isToolNotRequired() || tool.canHarvestBlock(k);
                double ticks = 3 + hardness * (right ? 30 : 100) / Math.max(1, tool.getDestroySpeed(k));
                return hardness < 0 || ticks > 60 ? -1 : (int) Math.ceil(ticks);
            });
        }

        @Override public boolean floor(int x, int y, int z) {
            BlockPos at = feet.add(x, y, z);
            IBlockState s = p.world.getBlockState(at);
            return !Control.dangerous(s) && s.getCollisionBoundingBox(p.world, at) != null;
        }

        @Override public boolean goal(int x, int y, int z) {
            Vec3d eyes = new Vec3d(feet.add(x, y, z)).add(0.5, p.getEyeHeight(), 0.5);
            net.minecraft.util.math.AxisAlignedBB b = e.getEntityBoundingBox();
            double dx = eyes.x - net.minecraft.util.math.MathHelper.clamp(eyes.x, b.minX, b.maxX), dy = eyes.y - net.minecraft.util.math.MathHelper.clamp(eyes.y, b.minY, b.maxY), dz = eyes.z - net.minecraft.util.math.MathHelper.clamp(eyes.z, b.minZ, b.maxZ);
            if (dx * dx + dy * dy + dz * dz > (reach - 0.4) * (reach - 0.4)) return false;
            return p.world.rayTraceBlocks(eyes, e.getPositionEyes(1), false, true, false) == null;
        }
    }
}
