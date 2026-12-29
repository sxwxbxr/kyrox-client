package com.sxwxbxr.hausclient;

import com.sxwxbxr.hausclient.core.Kind;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.golem.AbstractGolem;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What an entity is, seen from the client, and who may be attacked. */
public final class Targets {
    private Targets() {}

    /** @return null for everything that is neither a mob nor a player */
    public static Kind kind(Entity e) {
        if (e instanceof Player) return Kind.PLAYER;
        if (!(e instanceof Mob mob)) return null;
        if (mob.hasCustomName() || mob.isLeashed() || mob instanceof OwnableEntity o && o.getOwnerReference() != null
                || mob instanceof AbstractHorse h && h.isTamed()) return Kind.PET;
        // Shulkers extend AbstractGolem too, so an Enemy is never a helper.
        if (mob instanceof Npc || mob instanceof AbstractGolem && !(mob instanceof Enemy)
                || BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace().equals("guardvillagers")) return Kind.VILLAGER;
        if (mob instanceof EnderMan m) return m.isCreepy() ? Kind.HOSTILE : Kind.NEUTRAL;
        if (mob.isAggressive() || mob instanceof NeutralMob n && n.isAngry()) return Kind.HOSTILE;
        if (mob instanceof NeutralMob) return Kind.NEUTRAL;
        return mob instanceof Enemy ? Kind.HOSTILE : Kind.ANIMAL;
    }

    public static double distance(LocalPlayer p, Entity e) {
        AABB box = e.getBoundingBox();
        Vec3 eye = p.getEyePosition();
        return Math.sqrt(box.distanceToSqr(eye));
    }

    /** Allowed targets within range, nearest first. */
    public static List<LivingEntity> near(LocalPlayer p, double range, boolean players, boolean animals, boolean visible) {
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : p.level().getEntities(p, p.getBoundingBox().inflate(range + 1))) {
            if (!(e instanceof LivingEntity l) || !l.isAlive() || l.isSpectator() || l.isInvulnerable()) continue;
            Kind kind = kind(l);
            if (kind == null || !kind.isTarget(players, animals) || distance(p, l) > range) continue;
            if (l instanceof Player other && other.isCreative()) continue;
            if (!visible || p.hasLineOfSight(l)) out.add(l);
        }
        out.sort(Comparator.comparingDouble(l -> distance(p, l)));
        return out;
    }
}
