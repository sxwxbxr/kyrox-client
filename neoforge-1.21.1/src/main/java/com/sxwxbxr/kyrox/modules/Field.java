package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.BaseGuard;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.core.Zone;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Harvests the marked field for Procure: only what is ripe and wanted, and every plant is set again. */
final class Field {
    /** Ticks without a step before a place is given up, and for the server to take a plant back. */
    private static final int STUCK = 200, SURE = 20;
    /** Ticks without a plant or an item more after which the work ends, whatever keeps it. */
    private static final int IDLE = 1200;
    private static final int CLOSE = 24;

    /** @param clicked when it was planted, 0 before */
    private record Bare(Item seed, int clicked) {}

    private Map<String, Integer> goal = Map.of();
    private Zone zone;
    private final Map<BlockPos, Bare> bare = new HashMap<>();
    private final Set<BlockPos> skipped = new HashSet<>();
    /** Of what was cut this time; the rest is picked up although everything is planted again. */
    private final Set<Item> seeds = new HashSet<>();
    private final Set<BlockPos> near = new HashSet<>();
    private BlockPos target;
    private Vec3 place;
    /** On the way to the field, not yet in it. */
    private boolean far;
    private int age, still, selected, gained, last;
    private String problem = "";

    /** What a plant gives, as far as its name tells; the client does not know the loot. Empty when its seed is unknown, as it could not be set again. */
    static Set<String> gives(Block b) {
        if (!(b.asItem() instanceof BlockItem seed) || seed.getBlock() != b) return Set.of();
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
        String name = id.getPath(), plain = name.replaceFirst("_crop$", "");
        Set<String> out = new HashSet<>(Set.of(BuiltInRegistries.ITEM.getKey(seed).toString()));
        for (String n : List.of(name, plain, name.replaceFirst("s$", ""), plain + "_essence")) {
            ResourceLocation item = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), n);
            if (BuiltInRegistries.ITEM.containsKey(item)) out.add(item.toString());
        }
        return out;
    }

    /** What grows there, ripe or not, by item; null while not all of it is in sight. */
    static Map<String, Integer> grows(Level level, Zone z) {
        for (int x = z.x1() >> 4; x <= z.x2() >> 4; x++) for (int c = z.z1() >> 4; c <= z.z2() >> 4; c++) if (!level.hasChunk(x, c)) return null;
        Map<String, Integer> out = new HashMap<>();
        for (BlockPos at : all(z)) if (Items.AutoFarm.plant(level.getBlockState(at))) gives(level.getBlockState(at).getBlock()).forEach(id -> out.merge(id, 1, Integer::sum));
        return out;
    }

    /** Whoever marks a corner while standing on farmland is a bit lower than the plants. */
    private static Iterable<BlockPos> all(Zone z) {
        return BlockPos.betweenClosed(z.x1(), z.y1() - 1, z.z1(), z.x2(), z.y2() + 1, z.z2());
    }

    /** @param goal how many of each the inventory shall hold */
    void start(LocalPlayer p, Map<String, Integer> goal, Zone zone) {
        this.goal = goal;
        this.zone = zone;
        fresh();
        far = false;
        skipped.clear();
        seeds.clear();
        near.clear();
        target = null;
        age = still = gained = last = 0;
        selected = p.getInventory().selected;
        BaritoneLink.gentle(true);
        Kyrox.LOG.info("Harvesting {} in {}", goal, zone);
    }

    /** Before new work, so that nothing of the last one is told again. */
    void fresh() {
        bare.clear();
    }

    void stop(LocalPlayer p) {
        BaritoneLink.gentle(false);
        if (zone == null) return;
        zone = null;
        if (p != null) p.getInventory().selected = selected;
    }

    String problem() {
        return problem;
    }

    /** Places that could not be planted again. */
    String left() {
        return bare.isEmpty() ? "" : " Auf " + bare.size() + (bare.size() == 1 ? " Platz" : " Plätzen") + " im Feld fehlt die neue Pflanze.";
    }

    Home.Result step(LocalPlayer p, boolean busy) {
        age++;
        if (busy) {
            still = 0;
            last = age;
            return Home.Result.GOING;
        }
        if (Math.hypot(clamp(p.getX(), zone.x1(), zone.x2()) - p.getX(), clamp(p.getZ(), zone.z1(), zone.z2()) - p.getZ()) > CLOSE) {
            BlockPos edge = BlockPos.containing(clamp(p.getX(), zone.x1(), zone.x2()), zone.y1(), clamp(p.getZ(), zone.z1(), zone.z2()));
            if (!far) walk(p, edge, () -> BaritoneLink.go(edge.getX(), null, edge.getZ()));
            far = true;
            return stuck(p) ? fail("Kein Weg zum Feld ohne Abbauen") : Home.Result.GOING;
        }
        if (far) target = null;
        far = false;
        if (age % 2 != 0) return Home.Result.GOING;
        Level level = p.level();
        bare.entrySet().removeIf(e -> (e.getValue().clicked == 0 || age - e.getValue().clicked > SURE) && !level.getBlockState(e.getKey()).isAir());
        Map<String, Integer> own = Procure.own(p);
        int have = goal.keySet().stream().mapToInt(id -> own.getOrDefault(id, 0)).sum();
        if (have != gained) last = age;
        gained = have;
        if (age - last > IDLE) return fail("Im Feld geht es nicht weiter");
        Set<String> open = new HashSet<>();
        goal.forEach((id, n) -> { if (own.getOrDefault(id, 0) < n) open.add(id); });
        Predicate<BlockPos> plantable = at -> level.getBlockState(at).isAir() && (bare.get(at).clicked == 0 || age - bare.get(at).clicked > SURE) && Items.AutoFarm.seed(p, at, bare.get(at).seed) >= 0;
        List<BlockPos> plant = bare.keySet().stream().filter(plantable).toList();
        for (BlockPos at : plant) if (p.canInteractWithBlock(at.below(), 0)) {
            if (Hands.claim(this) && Hands.select(p, Items.AutoFarm.seed(p, at, bare.get(at).seed))) {
                BaseGuard.except(at, () -> Items.AutoFarm.plant(p, at));
                bare.put(at, new Bare(bare.get(at).seed, age));
            }
            return Home.Result.GOING;
        }
        boolean room = p.getInventory().getFreeSlot() >= 0;
        List<ItemEntity> dropped = level.getEntitiesOfClass(ItemEntity.class, new AABB(zone.x1() - 2, zone.y1() - 2, zone.z1() - 2, zone.x2() + 3, zone.y2() + 3, zone.z2() + 3));
        // What lies there already counts, or far more would be cut than is needed.
        Set<String> wanted = new HashSet<>(open);
        wanted.removeIf(id -> own.getOrDefault(id, 0) + dropped.stream().filter(e -> Recipes.id(e.getItem()).equals(id) && !skipped.contains(lies(e))).mapToInt(e -> e.getItem().getCount()).sum() >= goal.get(id));
        List<BlockPos> ripe = new ArrayList<>();
        // The whole field only when a new place is wanted.
        if (!wanted.isEmpty() && room) for (BlockPos at : target == null || age % 10 == 0 ? all(zone) : BlockPos.withinManhattan(p.blockPosition(), 4, 2, 4)) {
            BlockState s = level.getBlockState(at);
            if (inside(at) && Items.AutoFarm.ripe(s) && gives(s.getBlock()).stream().anyMatch(wanted::contains)) ripe.add(at.immutable());
        }
        for (BlockPos at : ripe) if (p.canInteractWithBlock(at, 0)) {
            if (!Hands.claim(this)) return Home.Result.GOING;
            bare.put(at, new Bare(level.getBlockState(at).getBlock().asItem(), 0));
            seeds.add(bare.get(at).seed);
            BaseGuard.except(at, () -> Minecraft.getInstance().gameMode.startDestroyBlock(at, Direction.UP));
            p.swing(InteractionHand.MAIN_HAND);
            still = 0;
            return Home.Result.GOING;
        }
        if (target != null) {
            // Where nobody can stand it is still picked up from beside it.
            if (stuck(p)) {
                if (!near.add(target)) skipped.add(target);
            } else if (p.position().distanceTo(Vec3.atBottomCenterOf(target)) > 1.2 && (level.getBlockState(target).isAir() || !ripe.isEmpty())) return Home.Result.GOING;
            target = null;
            return Home.Result.GOING;
        }
        List<BlockPos> lying = !room ? List.of() : dropped.stream().filter(e -> goal.containsKey(Recipes.id(e.getItem())) || seeds.contains(e.getItem().getItem())).map(Field::lies).toList();
        for (List<BlockPos> some : List.of(lying, plant, ripe)) {
            BlockPos next = some.stream().filter(at -> !skipped.contains(at)).min(Comparator.comparingDouble(at -> at.distSqr(p.blockPosition()))).orElse(null);
            if (next == null) continue;
            if (some == lying) walk(p, next, () -> {
                if (near.contains(next)) BaritoneLink.beside(next.getX(), next.getY(), next.getZ());
                else BaritoneLink.go(next.getX(), next.getY(), next.getZ());
            });
            else walk(p, next, () -> BaritoneLink.beside(next.getX(), next.getY(), next.getZ()));
            return Home.Result.GOING;
        }
        // The server may still take a plant back.
        if (bare.values().stream().anyMatch(b -> b.clicked > 0 && age - b.clicked <= SURE)) return Home.Result.GOING;
        if (open.isEmpty()) return Home.Result.DONE;
        if (!room) return fail("Das Inventar ist voll");
        return fail(ripe.isEmpty() ? "im Feld ist nichts mehr reif, es fehlen noch " + String.join(" und ", open.stream().map(id -> goal.get(id) - own.getOrDefault(id, 0) + " " + Procure.name(id)).toList()) : "Kein Weg zu den reifen Pflanzen ohne Abbauen");
    }

    /** On farmland it lies inside the block of the soil. */
    private static BlockPos lies(ItemEntity e) {
        return BlockPos.containing(e.getX(), e.getY() + 0.2, e.getZ());
    }

    private boolean inside(BlockPos at) {
        return zone.contains(at.getX(), Math.max(zone.y1(), Math.min(zone.y2(), at.getY())), at.getZ()) && at.getY() >= zone.y1() - 1 && at.getY() <= zone.y2() + 1;
    }

    private static double clamp(double v, int low, int high) {
        return Math.max(low, Math.min(high, v));
    }

    private void walk(LocalPlayer p, BlockPos to, Runnable way) {
        target = to;
        place = p.position();
        still = 0;
        BaritoneLink.stop();
        way.run();
    }

    private boolean stuck(LocalPlayer p) {
        if (p.position().distanceTo(place) > 1) {
            place = p.position();
            still = 0;
        }
        return ++still > STUCK / (BaritoneLink.working() ? 1 : 5);
    }

    private Home.Result fail(String why) {
        problem = why;
        Kyrox.LOG.info("Harvest over: {}", why);
        return Home.Result.FAILED;
    }
}
