package com.sxwxbxr.hausclient;

import com.sxwxbxr.hausclient.core.Kind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
import net.minecraft.util.math.Vec3d;

/** What an entity is, seen from the client, and who may be attacked. */
public final class Targets {
    private Targets() {}

    /** @return null for everything that is neither a mob nor a player */
    public static Kind kind(Entity e) {
        if (e instanceof EntityPlayer) return Kind.PLAYER;
        if (!(e instanceof EntityLiving)) return null;
        EntityLiving mob = (EntityLiving) e;
        if (mob.hasCustomName() || mob.getLeashed() || mob instanceof IEntityOwnable && ((IEntityOwnable) mob).getOwnerId() != null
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
}
