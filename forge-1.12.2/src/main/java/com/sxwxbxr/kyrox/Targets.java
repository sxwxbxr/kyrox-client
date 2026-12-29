package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Kind;
import com.sxwxbxr.kyrox.core.Reach;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.block.BlockDoor;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.IEntityOwnable;
import net.minecraft.entity.INpc;
import net.minecraft.entity.monster.EntityEnderman;
import net.minecraft.entity.monster.EntityGolem;
import net.minecraft.entity.monster.EntityPigZombie;
import net.minecraft.entity.monster.IMob;
import net.minecraft.entity.passive.AbstractHorse;
import net.minecraft.entity.passive.EntityWolf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** What an entity is, seen from the client, and who may be attacked. */
public final class Targets {
    private Targets() {}

    /** @return null for everything that is neither a mob nor a player */
    public static Kind kind(Entity e) {
        if (e instanceof EntityPlayer) return Kind.PLAYER;
        if (!(e instanceof EntityLiving)) return null;
        EntityLiving mob = (EntityLiving) e;
        // Packs give monsters names of their own, so a name protects only the others.
        if (mob.hasCustomName() && !(mob instanceof IMob) || mob.getLeashed() || mob instanceof IEntityOwnable && ((IEntityOwnable) mob).getOwnerId() != null
                || mob instanceof AbstractHorse && ((AbstractHorse) mob).isTame()) return Kind.PET;
        // Shulkers extend EntityGolem too, so an IMob is never a helper.
        if (mob instanceof INpc || mob instanceof EntityGolem && !(mob instanceof IMob)) return Kind.VILLAGER;
        if (mob instanceof EntityEnderman) return ((EntityEnderman) mob).isScreaming() ? Kind.HOSTILE : Kind.NEUTRAL;
        if (mob instanceof EntityPigZombie) return ((EntityPigZombie) mob).isArmsRaised() ? Kind.HOSTILE : Kind.NEUTRAL;
        if (mob instanceof EntityWolf) return ((EntityWolf) mob).isAngry() ? Kind.HOSTILE : Kind.NEUTRAL;
        return mob instanceof IMob ? Kind.HOSTILE : Kind.ANIMAL;
    }

    public static double distance(EntityPlayerSP p, Entity e) {
        AxisAlignedBB box = e.getEntityBoundingBox();
        Vec3d eye = p.getPositionEyes(1);
        double x = Math.max(0, Math.max(box.minX - eye.x, eye.x - box.maxX));
        double y = Math.max(0, Math.max(box.minY - eye.y, eye.y - box.maxY));
        double z = Math.max(0, Math.max(box.minZ - eye.z, eye.z - box.maxZ));
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** Allowed targets within range, nearest first. */
    public static List<EntityLivingBase> near(EntityPlayerSP p, double range, boolean players, boolean animals, boolean visible) {
        List<EntityLivingBase> out = new ArrayList<>();
        for (Entity e : p.world.getEntitiesWithinAABBExcludingEntity(p, p.getEntityBoundingBox().grow(range + 1))) {
            if (!(e instanceof EntityLivingBase)) continue;
            EntityLivingBase l = (EntityLivingBase) e;
            if (!l.isEntityAlive() || l.getIsInvulnerable()) continue;
            Kind kind = kind(l);
            if (kind == null || !kind.isTarget(players, animals) || distance(p, l) > range) continue;
            if (l instanceof EntityPlayer && (((EntityPlayer) l).isCreative() || ((EntityPlayer) l).isSpectator())) continue;
            if (!visible || p.canEntityBeSeen(l)) out.add(l);
        }
        out.sort(Comparator.comparingDouble(l -> distance(p, l)));
        return out;
    }

    /** Every cell from which a walker needs at most so many steps to the player. */
    public static Set<Reach.Cell> ways(EntityPlayerSP p, int length) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        return Reach.from(new Reach.World() {
            private double top(int x, int y, int z) {
                IBlockState s = p.world.getBlockState(at.setPos(x, y, z));
                if (s.getBlock() instanceof BlockDoor && s.getActualState(p.world, at).getValue(BlockDoor.OPEN)) return 0;
                AxisAlignedBB shape = s.getCollisionBoundingBox(p.world, at);
                return shape == null ? 0 : shape.maxY;
            }

            @Override public boolean free(int x, int y, int z) {
                // Carpets and snow are walked over.
                return top(x, y, z) < 0.3;
            }

            @Override public boolean carries(int x, int y, int z) {
                double below = top(x, y - 1, z);
                if (below > 0 && below <= 1) return true;
                IBlockState s = p.world.getBlockState(at.setPos(x, y, z));
                return s.getMaterial().isLiquid() || s.getBlock().isLadder(s, p.world, at, p);
            }
        }, cell(p, 0), length);
    }

    private static Reach.Cell cell(Entity e, int down) {
        BlockPos at = new BlockPos(e);
        return new Reach.Cell(at.getX(), at.getY() - down, at.getZ());
    }

    /** A jumping or swimming enemy is a bit above the cell it walks on. */
    public static boolean hasWay(Set<Reach.Cell> ways, Entity e) {
        return ways.contains(cell(e, 0)) || ways.contains(cell(e, 1));
    }
}
