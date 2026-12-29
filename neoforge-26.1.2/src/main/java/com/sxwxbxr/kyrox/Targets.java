package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Kind;
import com.sxwxbxr.kyrox.core.Reach;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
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
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What an entity is, seen from the client, and who may be attacked. */
public final class Targets {
    private Targets() {}

    /** @return null for everything that is neither a mob nor a player */
    public static Kind kind(Entity e) {
        if (e instanceof Player) return Kind.PLAYER;
        if (!(e instanceof Mob mob)) return null;
        // Packs give monsters names of their own, so a name protects only the others.
        if (mob.hasCustomName() && !(mob instanceof Enemy) || mob.isLeashed() || mob instanceof OwnableEntity o && o.getOwnerReference() != null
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

    /** Every cell from which a walker needs at most so many steps to the player. */
    public static Set<Reach.Cell> ways(LocalPlayer p, int length) {
        var level = p.level();
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        return Reach.from(new Reach.World() {
            private double top(int x, int y, int z) {
                BlockState s = level.getBlockState(at.set(x, y, z));
                if (s.getBlock() instanceof DoorBlock && s.getValue(DoorBlock.OPEN)) return 0;
                var shape = s.getCollisionShape(level, at);
                return shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
            }

            @Override public boolean free(int x, int y, int z) {
                // Carpets and snow are walked over.
                return top(x, y, z) < 0.3;
            }

            @Override public boolean carries(int x, int y, int z) {
                double below = top(x, y - 1, z);
                if (below > 0 && below <= 1) return true;
                BlockState s = level.getBlockState(at.set(x, y, z));
                return !s.getFluidState().isEmpty() || s.is(BlockTags.CLIMBABLE);
            }
        }, new Reach.Cell(p.getBlockX(), p.getBlockY(), p.getBlockZ()), length);
    }

    /** A jumping or swimming enemy is a bit above the cell it walks on. */
    public static boolean hasWay(Set<Reach.Cell> ways, Entity e) {
        for (int down = 0; down <= 1; down++) if (ways.contains(new Reach.Cell(e.getBlockX(), e.getBlockY() - down, e.getBlockZ()))) return true;
        return false;
    }
}
