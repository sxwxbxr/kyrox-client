package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.Stores;
import com.sxwxbxr.kyrox.Use;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.Stock;
import com.sxwxbxr.kyrox.core.Zone;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The way from the mine into the marked base and back. From the start point on nothing is dug or placed. */
public final class Home extends Module {
    enum Result { GOING, DONE, FAILED }

    private enum Leg { OFF, OUT, IN, OPEN, WORK, BACK }

    /** Ticks: without a step before the way is asked for again, for a window to open, for its content to arrive, for the storage network to have handed everything out. */
    private static final int STUCK = 200, ANSWER = 60, CONTENT = 5, SETTLED = 45;
    private static final int TRIES = 4;

    private final Setting.Spot corner1 = spot("ecke1", "Basis, erste Ecke"), corner2 = spot("ecke2", "Basis, gegenüberliegende Ecke");
    private final Setting.Spot start = spot("start", "Startpunkt vor der Basis");
    private final Setting.Text typed = text("koordinaten", "Oder Koordinaten eintippen (x y z)", "");
    private final Setting.Places waypoints = places("wegpunkte", "Oder JourneyMap-Wegpunkt", line -> chosen(line));
    private final Setting.Spot room1 = spot("lager1", "Kistenraum, erste Ecke"), room2 = spot("lager2", "Kistenraum, gegenüberliegende Ecke");
    private final Setting.Num meals = num("essen", "Essen mitnehmen", 32, 8, 128, 8);

    private final Setting.Text query = text("suche", "Lager durchsuchen", "");
    private final Setting.Places found = places("funde", "Gefunden", this::visit);

    /** What was seen in the storage at the last visit. */
    private static final int SHOWN = 8;
    private final Stock stock = new Stock();
    private String asked;
    /** Ticks since the storage network was asked for something; it answers later. */
    private int asking;

    /** From JourneyMap, when it is there. */
    private java.util.function.Function<LocalPlayer, List<String>> source;
    /** Where the ways lead; a typed height or that of a waypoint can be some blocks off. */
    private BlockPos gate;
    private boolean settled;
    /** The way to the start point digs only where there is no other one, and again tries without once under the open sky: buildings nobody has marked stay whole. */
    private boolean digs, outside;
    private static final int NEAR = 24, OFF = 6;

    private Leg leg = Leg.OFF;
    private final List<BlockPos> chests = new ArrayList<>();
    private BlockPos chest;
    private int age, still, tries, next, moved, unreachable;
    private Vec3 place;
    private String problem = "";
    /** What is mined, for the choice of a tool. */
    private Predicate<LocalPlayer> tooled;
    private Predicate<ItemStack> fits;
    /** What still has to be brought out of the storage; null when the way is one of AFK mining. */
    private Map<String, Integer> errand;

    public Home() {
        super(Category.BARITONE, "heimkehr", "Heimkehren");
        found.none = "Nichts gefunden";
        waypoints.none = "Keine in dieser Dimension";
        waypoints.act = "NEHMEN";
        found.own = waypoints.own = false;
        for (Setting<?> s : List.of(corner1, corner2, start, typed, room1, room2)) s.perWorld = true;
    }

    public void waypoints(java.util.function.Function<LocalPlayer, List<String>> source) {
        this.source = source;
    }

    /** Into another world: neither the marks nor the content of the chests hold there. */
    public void moved() {
        if (running()) stop(MC.player);
        stock.load(Modules.kept("lager"));
        asked = null;
    }

    private void chosen(String line) {
        typed.value = line.substring(line.lastIndexOf(" · ") + 3);
        Modules.save();
    }

    /** What is typed goes before the mark. */
    private Zone.Spot target() {
        if (typed.value.isBlank()) return Zone.Spot.read(start.value);
        Zone base = base();
        return Zone.Spot.typed(typed.value, base != null ? base.dimension() : MC.level == null ? "" : MC.level.dimension().location().getPath());
    }

    /** Only a place to go to and wait, without base and chests. */
    boolean only() {
        return corner1.value.isEmpty() && corner2.value.isEmpty() && room1.value.isEmpty() && room2.value.isEmpty();
    }

    /** The marked base, or null. */
    public Zone base() {
        return Zone.between(corner1.value, corner2.value);
    }

    private Zone room() {
        return Zone.between(room1.value, room2.value);
    }

    public boolean running() {
        return leg != Leg.OFF;
    }

    String problem() {
        return problem;
    }

    /** @return what is wrong with the marks, or null */
    public String incomplete() {
        if (!Modules.known()) return "diese Welt lässt sich nicht von anderen unterscheiden";
        Zone base = base(), room = room();
        Zone.Spot gate = target();
        if (gate == null) return typed.value.isBlank() ? "der Startpunkt fehlt" : "die Koordinaten sind nicht lesbar, richtig ist zum Beispiel 100 64 -200";
        if (only()) return null;
        if (base == null) return "die Basis ist nicht markiert";
        if (room == null) return "der Kistenraum ist nicht markiert";
        if (!gate.dimension().equals(base.dimension()) || !room.dimension().equals(base.dimension())) return "Basis, Startpunkt und Kistenraum liegen nicht in derselben Dimension";
        if (base.contains(gate)) return "der Startpunkt liegt in der Basis";
        return null;
    }

    /** Switched on, marked, and in the same dimension. */
    boolean ready(LocalPlayer p) {
        return active() && incomplete() == null && target().dimension().equals(p.level().dimension().location().getPath());
    }

    /** @param tooled a usable tool is there @param fits this one would be */
    void go(LocalPlayer p, Predicate<LocalPlayer> tooled, Predicate<ItemStack> fits) {
        errand = null;
        begin(p, tooled, fits);
    }

    /** Only fetches these plain items, stores nothing. */
    void fetch(LocalPlayer p, Map<String, Integer> items) {
        errand = new HashMap<>(items);
        begin(p, x -> true, s -> false);
    }

    private void begin(LocalPlayer p, Predicate<LocalPlayer> tooled, Predicate<ItemStack> fits) {
        this.tooled = tooled;
        this.fits = fits;
        unreachable = 0;
        Zone.Spot s = target();
        gate = new BlockPos(s.x(), s.y(), s.z());
        settled = typed.value.isBlank();
        digs = false;
        outside = sky(p);
        chests.clear();
        Kyrox.LOG.info("Way home from {}", p.blockPosition().toShortString());
        enter(p, Leg.OUT);
    }

    void stop(LocalPlayer p) {
        if (leg == Leg.WORK && p != null) p.closeContainer();
        leg = Leg.OFF;
        BaritoneLink.gentle(false);
    }

    private void enter(LocalPlayer p, Leg to) {
        leg = to;
        tries = 0;
        walk(p);
    }

    /** Asks Baritone for the way of this leg. */
    private void walk(LocalPlayer p) {
        age = still = 0;
        place = p.position();
        BaritoneLink.stop();
        BaritoneLink.gentle(leg != Leg.OUT || !digs);
        if (leg == Leg.OUT || leg == Leg.BACK) {
            BaritoneLink.go(gate.getX(), gate.getY(), gate.getZ());
        } else if (leg == Leg.IN) {
            BaritoneLink.beside(chest.getX(), chest.getY(), chest.getZ());
        }
    }

    private Result fail(LocalPlayer p, String why) {
        problem = why;
        Kyrox.LOG.info("Way home failed: {}, at {}, {}", why, p.blockPosition().toShortString(), BaritoneLink.describe());
        return Result.FAILED;
    }

    /** Every tick. @param busy fighting, eating or in the shelter */
    Result step(LocalPlayer p, boolean busy) {
        if (busy) {
            if (leg == Leg.WORK || leg == Leg.OPEN) {
                if (leg == Leg.WORK) {
                    if (cap != null && p.containerMenu != p.inventoryMenu && !Stores.REFINED.isOpen(p)) remember(p, p.containerMenu, chest);
                    p.closeContainer();
                }
                leg = Leg.OPEN;
                age = 0;
            }
            still = 0;
            return Result.GOING;
        }
        age++;
        return switch (leg) {
            case OFF -> Result.DONE;
            case OUT, BACK -> {
                if (!settled) settle(p);
                if (digs && !outside && leg == Leg.OUT && p.onGround() && sky(p)) {
                    outside = true;
                    digs = false;
                    walk(p);
                }
                if (p.blockPosition().distManhattan(gate) > 1 || !p.onGround()) yield walking(p);
                if (leg == Leg.BACK || only()) {
                    BaritoneLink.stop();
                    BaritoneLink.gentle(false);
                    leg = Leg.OFF;
                    Kyrox.LOG.info(only() ? "At the place to wait" : "Back at the start point");
                    yield Result.DONE;
                }
                yield begin(p);
            }
            case IN -> {
                if (!reaches(p, chest) || BaritoneLink.pathing() || !p.onGround()) yield walking(p);
                leg = Leg.OPEN;
                age = 0;
                yield Result.GOING;
            }
            case OPEN -> {
                open(p);
                yield Result.GOING;
            }
            case WORK -> {
                work(p);
                yield Result.GOING;
            }
        };
    }

    /** Near enough to see the ground there: the closest height at which the player can stand. */
    private void settle(LocalPlayer p) {
        if (Math.abs(p.getX() - gate.getX()) > NEAR || Math.abs(p.getZ() - gate.getZ()) > NEAR || !p.level().isLoaded(gate)) return;
        settled = true;
        for (int i = 0; i <= 2 * OFF; i++) {
            BlockPos at = gate.above(i % 2 == 0 ? i / 2 : -(i + 1) / 2);
            if (!free(p, at) || !free(p, at.above()) || free(p, at.below())) continue;
            if (!at.equals(gate)) {
                Kyrox.LOG.info("Place to stand for {}: {}", gate.toShortString(), at.toShortString());
                gate = at;
                walk(p);
            }
            return;
        }
    }

    private static boolean sky(LocalPlayer p) {
        return p.level().canSeeSky(p.blockPosition());
    }

    private static boolean free(LocalPlayer p, BlockPos at) {
        return p.level().getBlockState(at).getCollisionShape(p.level(), at).isEmpty();
    }

    /** In sight too: the server would open it through a wall as well, but no player could. */
    private static boolean reaches(LocalPlayer p, BlockPos at) {
        if (!p.canInteractWithBlock(at, 0)) return false;
        BlockHitResult hit = p.level().clip(new ClipContext(p.getEyePosition(), Vec3.atCenterOf(at), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        return hit.getBlockPos().equals(at);
    }

    private Result walking(LocalPlayer p) {
        if (p.position().distanceTo(place) > 2) {
            place = p.position();
            still = 0;
        } else {
            still += BaritoneLink.working() ? 1 : 5;
        }
        if (still < STUCK) return Result.GOING;
        if (leg == Leg.OUT && !digs) {
            Kyrox.LOG.info("No way home without digging at {}", p.blockPosition().toShortString());
            digs = true;
            walk(p);
            return Result.GOING;
        }
        if (++tries < TRIES) {
            Kyrox.LOG.info("No step on the way home at {}: {}", p.blockPosition().toShortString(), BaritoneLink.describe());
            walk(p);
            return Result.GOING;
        }
        if (leg != Leg.IN) return fail(p, leg == Leg.OUT ? "Kein Weg zum Startpunkt" : "Kein Rückweg zum Startpunkt ohne Abbauen");
        // One chest behind a machine does not spoil the others.
        unreachable++;
        Kyrox.LOG.info("Chest out of reach: {}", chest.toShortString());
        return another(p) ? Result.GOING : fail(p, "Kein Weg zu den Kisten ohne Abbauen");
    }

    /** At the start point: which chests are there. */
    private Result begin(LocalPlayer p) {
        Zone room = room();
        chests.clear();
        for (int cx = SectionPos.blockToSectionCoord(room.x1()); cx <= SectionPos.blockToSectionCoord(room.x2()); cx++)
            for (int cz = SectionPos.blockToSectionCoord(room.z1()); cz <= SectionPos.blockToSectionCoord(room.z2()); cz++)
                for (BlockEntity e : p.level().getChunk(cx, cz).getBlockEntities().values()) {
                    BlockPos at = e.getBlockPos();
                    if (room.contains(at.getX(), at.getY(), at.getZ()) && storage(e)) chests.add(at.immutable());
                }
        chests.sort(Comparator.comparingDouble(at -> at.distSqr(p.blockPosition())));
        if (errand != null) chests.sort(Comparator.comparing(at -> java.util.Collections.disjoint(stock.at(name(p, at)).keySet(), errand.keySet())));
        Kyrox.LOG.info("At the start point, chests: {}", chests.size());
        var there = chests.stream().map(at -> name(p, at)).toList();
        stock.keep(there::contains);
        if (chests.isEmpty()) return fail(p, "Im Kistenraum steht keine Kiste");
        chest = null;
        // Nothing to store and nothing to fetch: that was all.
        advance(p);
        return Result.GOING;
    }

    private static boolean storage(BlockEntity e) {
        if (e instanceof TrappedChestBlockEntity) return false;
        ResourceLocation id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(e.getType());
        return e instanceof ChestBlockEntity || e instanceof BarrelBlockEntity || id.getNamespace().equals("sophisticatedstorage") || id.toString().matches("refinedstorage:(crafting_)?grid");
    }

    /** The next chest while there is something to do, else false. */
    private boolean another(LocalPlayer p) {
        if (chests.isEmpty() || !wants(p)) return false;
        chest = chests.remove(0);
        enter(p, Leg.IN);
        return true;
    }

    private boolean wants(LocalPlayer p) {
        return errand != null ? !errand.isEmpty() : !tooled.test(p) || Use.meals(p) < meals.value || spares(p);
    }

    private static boolean spares(LocalPlayer p) {
        for (int i = 0; i < 36; i++) if (Modules.AFK_MINING.spare(p, p.getInventory().getItem(i))) return true;
        return false;
    }

    private void open(LocalPlayer p) {
        if (p.containerMenu != p.inventoryMenu) {
            leg = Leg.WORK;
            cap = null;
            age = next = moved = asking = 0;
        } else if (age > ANSWER) {
            Kyrox.LOG.info("Chest does not open: {}", chest.toShortString());
            advance(p);
        } else if (age % 20 == 1 && Hands.claim(this)) {
            Control.look(p, Vec3.atCenterOf(chest));
            MC.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(chest), net.minecraft.core.Direction.UP, chest, false));
        }
    }

    /** First everything into the chest, then what is missing out of it, one click per tick. */
    private void work(LocalPlayer p) {
        AbstractContainerMenu m = p.containerMenu;
        if (m == p.inventoryMenu) {
            advance(p);
            return;
        }
        if (age < CONTENT) return;
        if (errand != null && cap == null) {
            cap = new HashMap<>();
            // There may be less in it than at the last visit, and a part has to stay.
            if (!Stores.REFINED.isOpen(p)) {
                remember(p, m, chest);
                errand.forEach((id, n) -> cap.put(id, Modules.PROCURE.allow(id, n)));
            }
        }
        for (; errand != null && !Stores.REFINED.isOpen(p) && next < m.slots.size(); next++) {
            Slot s = m.slots.get(next);
            int n = s.container == p.getInventory() || !s.hasItem() || !s.getItem().getComponentsPatch().isEmpty() ? 0 : Math.min(errand.getOrDefault(Recipes.id(s.getItem()), 0), cap.getOrDefault(Recipes.id(s.getItem()), 0));
            Slot to = n == 0 ? null : m.slots.stream().filter(t -> t.container == p.getInventory() && t.getContainerSlot() < 36 && !t.hasItem()).findFirst().orElse(null);
            if (to == null) continue;
            String id = Recipes.id(s.getItem());
            int part = Stores.part(p, m, s, to, n);
            got(id, part);
            cap.merge(id, -part, Integer::sum);
            Modules.PROCURE.took(id, part, true);
            moved++;
            next++;
            return;
        }
        for (; errand == null && next < 2 * m.slots.size(); next++) {
            Slot s = m.slots.get(next % m.slots.size());
            boolean own = s.container == p.getInventory(), out = next >= m.slots.size();
            if (!s.hasItem() || own == out || !(out ? missing(p, s.getItem()) : Modules.AFK_MINING.spare(p, s.getItem()))) continue;
            int before = s.getItem().getCount();
            MC.gameMode.handleInventoryMouseClick(m.containerId, s.index, 0, ClickType.QUICK_MOVE, p);
            if (s.getItem().getCount() < before) moved++;
            next++;
            return;
        }
        boolean network = Stores.REFINED.isOpen(p);
        if (network && errand != null && Modules.PROCURE.ordering(p)) return;
        if (network && asking++ < SETTLED) {
            if (asking == CONTENT) fetch(p);
            return;
        }
        if (!network) remember(p, m, chest);
        p.closeContainer();
        Kyrox.LOG.info("Moved {} stacks at chest {}", moved, chest.toShortString());
        advance(p);
    }

    /** Food and a tool out of the storage network. */
    private void fetch(LocalPlayer p) {
        if (errand != null) {
            Map<String, Integer> there = Stores.REFINED.read(p);
            Modules.PROCURE.sight(Stores.REFINED, there);
            for (String id : List.copyOf(errand.keySet())) {
                int n = Modules.PROCURE.allow(id, Math.min(errand.get(id), there.getOrDefault(id, 0)));
                if (n == 0) continue;
                Modules.PROCURE.took(id, n, false);
                Stores.REFINED.take(p, id, n);
                got(id, n);
            }
            return;
        }
        int hungry = meals.asInt() - Use.meals(p);
        boolean bare = !tooled.test(p);
        for (var e : Stores.REFINED.read(p).entrySet()) {
            ItemStack s = BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey())).getDefaultInstance();
            if (hungry > 0 && Use.meal(s)) {
                int n = Math.min(hungry, e.getValue());
                Stores.REFINED.take(p, e.getKey(), n);
                hungry -= n;
            } else if (bare && fits.test(s)) {
                Stores.REFINED.take(p, e.getKey(), 1);
                bare = false;
            }
        }
    }

    /** Of each item, how many may still leave the open chest. */
    private Map<String, Integer> cap;

    private void got(String id, int n) {
        errand.compute(id, (k, v) -> v > n ? v - n : null);
    }

    private void remember(LocalPlayer p, AbstractContainerMenu m, BlockPos at) {
        Map<String, Integer> items = new HashMap<>();
        for (Slot s : m.slots) if (s.container != p.getInventory() && s.hasItem()) items.merge(Recipes.id(s.getItem()) + (s.getItem().getComponentsPatch().isEmpty() ? "" : Stock.OWN), s.getItem().getCount(), Integer::sum);
        if (items.equals(stock.at(name(p, at)))) return;
        stock.put(name(p, at), items);
        Modules.keep("lager", stock.save());
        asked = null;
    }

    /** Notes what the player sees in an own chest. */
    void look(LocalPlayer p, BlockPos at) {
        Zone room = room();
        if (running() || room == null || !room.contains(new Zone.Spot(at.getX(), at.getY(), at.getZ(), p.level().dimension().location().getPath())) || !storage(p.level().getBlockEntity(at))) return;
        remember(p, p.containerMenu, at);
    }

    /** What may be used of the chests; storage networks count for themselves. */
    Map<String, Integer> chests() {
        return stock.total();
    }

    private static String name(LocalPlayer p, BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ() + " " + p.level().dimension().location().getPath();
    }

    private void visit(String line) {
        Zone.Spot s = Zone.Spot.read(line.split(" · ")[0]);
        if (s == null || !BaritoneLink.loaded() || running() || Modules.AFK_MINING.enabled.value || !s.dimension().equals(MC.level.dimension().location().getPath())) {
            Modules.message("Dorthin geht es gerade nicht");
            return;
        }
        BaritoneLink.beside(s.x(), s.y(), s.z());
    }

    @Override protected void tick(LocalPlayer p) {
        if (source != null && p.tickCount % 20 == 0) {
            try {
                waypoints.value = new ArrayList<>(source.apply(p));
            } catch (RuntimeException | LinkageError e) {
                source = null;
                Kyrox.LOG.error("This version of JourneyMap does not fit", e);
            }
        }
        if (query.value.equals(asked)) return;
        asked = query.value;
        found.value = stock.find(asked, id -> BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDescription().getString(), SHOWN);
    }

    /** Enchanted and named things are the player's own. */
    private boolean missing(LocalPlayer p, ItemStack s) {
        if (s.isEnchanted() || s.has(DataComponents.CUSTOM_NAME)) return false;
        return Use.meal(s) && Use.meals(p) < meals.value || !tooled.test(p) && fits.test(s);
    }

    private void advance(LocalPlayer p) {
        if (!another(p)) enter(p, Leg.BACK);
    }

    @Override protected void onEnable(LocalPlayer p) {
        asked = null;
        String why = incomplete();
        if (why != null) Modules.message("Heimkehren: " + why);
    }

    @Override protected void onDisable(LocalPlayer p) {
        if (running()) stop(p);
    }
}
