package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.Targets;
import com.sxwxbxr.kyrox.core.Zone;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Waits at the marked place for monsters and picks up what they drop. AFK mining keeps the player safe meanwhile, and the fighting is done by AutoFight. */
final class Prey {
    /** Which monsters of the overworld give what, by their loot tables, as the client does not know those. Witches are not worth the danger. */
    private static final Map<String, Set<String>> GIVERS = Map.of(
            "minecraft:rotten_flesh", Set.of("minecraft:zombie", "minecraft:husk", "minecraft:drowned", "minecraft:zombie_villager"),
            "minecraft:bone", Set.of("minecraft:skeleton", "minecraft:stray", "minecraft:bogged"),
            "minecraft:string", Set.of("minecraft:spider", "minecraft:cave_spider"),
            "minecraft:spider_eye", Set.of("minecraft:spider", "minecraft:cave_spider"),
            "minecraft:gunpowder", Set.of("minecraft:creeper"),
            "minecraft:slime_ball", Set.of("minecraft:slime"));
    static final Set<String> DROPS = GIVERS.keySet();
    static final String NO_WAY = "No way to the hunting area without digging";
    /** Ticks without a step before a target is given up. */
    private static final int STUCK = 200;
    private static final double CLOSE = 3;

    /** The mark is a place where somebody has stood, so it can be reached and waited at. */
    private final BlockPos post;
    private final Zone zone;
    private final Set<Integer> skipped = new HashSet<>();
    /** What it walks to: an entity, or the post with 0. */
    private Integer target;
    private Vec3 place;
    private int still;

    Prey(BlockPos post, Zone zone) {
        this.post = post;
        this.zone = zone;
    }

    /** Somebody else has used Baritone meanwhile. */
    void again() {
        target = null;
        BaritoneLink.stop();
        BaritoneLink.gentle(true);
    }

    private static boolean gives(Entity e, Set<String> wanted) {
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        return wanted.stream().anyMatch(id -> GIVERS.getOrDefault(id, Set.of()).contains(type));
    }

    /** Only while nobody fights. @param wanted items still to be picked up @return false when the place cannot be reached */
    boolean step(LocalPlayer p, Set<String> wanted) {
        if (p.tickCount % 5 != 0) return true;
        if (target != null && place != null) {
            still = p.position().distanceTo(place) > 1 ? 0 : still + 5;
            if (still == 0) place = p.position();
            if (still > STUCK / (BaritoneLink.working() ? 1 : 5)) {
                if (target == 0) return false;
                skipped.add(target);
                target = null;
            }
        }
        Entity next = p.level().getEntitiesOfClass(ItemEntity.class, new AABB(zone.x1(), zone.y1(), zone.z1(), zone.x2() + 1, zone.y2() + 1, zone.z2() + 1).inflate(4, 2, 4), e -> wanted.contains(Recipes.id(e.getItem())) && !skipped.contains(e.getId()))
                .stream().min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        // Most come by themselves; of the others only those that give it are met, inside the marks.
        if (next == null) next = Targets.near(p, 32, false, false, true).stream().filter(e -> gives(e, wanted) && !skipped.contains(e.getId()) && Targets.distance(p, e) > CLOSE && zone.contains(e.getBlockX(), e.getBlockY(), e.getBlockZ())).findFirst().orElse(null);
        if (next == null && p.blockPosition().closerThan(post, CLOSE)) {
            target = null;
            BaritoneLink.stop();
            return true;
        }
        int id = next == null ? 0 : next.getId();
        // Whoever walks is somewhere else soon.
        if (target != null && target == id && (next instanceof ItemEntity || next == null || p.tickCount % 20 != 0)) return true;
        if (target == null || target != id) {
            place = p.position();
            still = 0;
        }
        target = id;
        BlockPos to = next == null ? post : BlockPos.containing(next.getX(), next.getY() + 0.2, next.getZ());
        if (next == null || next instanceof ItemEntity) BaritoneLink.go(to.getX(), to.getY(), to.getZ());
        else BaritoneLink.beside(to.getX(), to.getY(), to.getZ());
        return true;
    }
}
