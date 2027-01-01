package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaseGuard;
import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Machines;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.Stores;
import com.sxwxbxr.kyrox.Use;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.Order;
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

    private enum Leg { OFF, LOOK, OUT, IN, OPEN, WORK, BACK }

    /** This near to the marked base nothing is dug on the way home or for an order: a house is often larger than its marks. */
    private static final int MARGIN = 16;

    /** Ticks: without a step before the way is asked for again, for a window to open, for its content to arrive, for the storage network to have handed everything out. */
    private static final int STUCK = 200, ANSWER = 60, CONTENT = 5, SETTLED = 45;
    private static final int TRIES = 4;

    private final Setting.Spot corner1 = spot("ecke1", "Basis, erste Ecke"), corner2 = spot("ecke2", "Basis, gegenüberliegende Ecke");
    private final Setting.Spot start = spot("start", "Startpunkt vor der Basis");
    private final Setting.Text typed = text("koordinaten", "Oder Koordinaten eintippen (x y z)", "");
    private final Setting.Places waypoints = places("wegpunkte", "Oder JourneyMap-Wegpunkt", line -> chosen(line));
    private final Setting.Spot room1 = spot("lager1", "Kistenraum, erste Ecke"), room2 = spot("lager2", "Kistenraum, gegenüberliegende Ecke");
    private final Setting.Spot field1 = spot("feld1", "Feld, erste Ecke"), field2 = spot("feld2", "Feld, gegenüberliegende Ecke");
    private final Setting.Spot hunt1 = spot("jagd1", "Jagdplatz, erste Ecke (hier wartet die Figur)"), hunt2 = spot("jagd2", "Jagdplatz, gegenüberliegende Ecke");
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
    /** The way to the start point digs only out of the own mine, and no longer once under the open sky: buildings nobody has marked stay whole. */
    private boolean digs;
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
    /** Work at machines of the base for Procure; null when the way is another one. */
    private java.util.ArrayDeque<Order.Step> work;
    private java.util.function.BiPredicate<String, String> operates;
    /** Only goes to something of the base to craft at, or to smelt in. */
    private Station station;

    enum Station { BENCH, OVEN }
    /** Of the current step: how many the inventory holds in the end. */
    private int enough;
    /** How much of each input is still to be put in, that for the chemical of an infuser first: another chemical in the machine shows there. */
    private final Map<String, Integer> input = new java.util.LinkedHashMap<>();
    /** Of this order: which infuser got what for its chemical. */
    private final Map<String, BlockPos> infusers = new HashMap<>();
    /** Own material lies in the machine. */
    private boolean loaded;
    /** Ticks without a new result after which a machine counts as standing still. */
    static final int IDLE = 1200;
    private int waiting, seen;
    /** Ticks in which a click on the machine moved nothing. */
    private int stuck;
    private boolean dark;
    private String shut;

    public Home() {
        super(Category.BARITONE, "heimkehr", "Heimkehren");
        found.none = "Nichts gefunden";
        waypoints.none = "Keine in dieser Dimension";
        waypoints.act = "NEHMEN";
        found.own = waypoints.own = false;
        for (Setting<?> s : List.of(corner1, corner2, start, typed, room1, room2, field1, field2, hunt1, hunt2)) s.perWorld = true;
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

    /** The marked base, or null. Marked from the floor alone it reaches from the cellar to above the roof; the floor always belongs to it. */
    public Zone base() {
        Zone z = Zone.between(corner1.value, corner2.value);
        return z == null ? null : z.flat() ? z.grow(0, 8, 24) : z.grow(0, 1, 1);
    }

    /** In the marked base or at the start point, where the work is done. */
    boolean home(LocalPlayer p) {
        Zone.Spot here = new Zone.Spot(p.getBlockX(), p.getBlockY(), p.getBlockZ(), p.level().dimension().location().getPath());
        Zone base = base(), door = Zone.between(start.value, start.value);
        return base != null && base.contains(here) || door != null && door.grow(4, 4, 4).contains(here);
    }

    /** With the blocks around it: whoever marks from inside stands in front of the walls and of what lines them. */
    public Zone walls() {
        Zone z = base();
        return z == null ? null : z.grow(1, 0, 0);
    }

    /** Where Baritone does not dig; without a marked base around the place to come home to. */
    public Zone margin() {
        Zone z = walls();
        Zone.Spot gate = z == null ? target() : null;
        if (gate != null) z = new Zone(gate.x(), gate.y(), gate.z(), gate.x(), gate.y(), gate.z(), gate.dimension());
        return z == null ? null : z.grow(MARGIN, MARGIN, MARGIN);
    }

    /** Near enough to go straight to the storage instead of over the start point. */
    boolean near(LocalPlayer p) {
        return !only() && incomplete() == null && (home(p) || margin().contains(new Zone.Spot(p.getBlockX(), p.getBlockY(), p.getBlockZ(), p.level().dimension().location().getPath())));
    }

    /** Looked through as a whole, so not without end. */
    private static final long LARGEST = 65536;

    /** The marked field, null without one or when it is too large. */
    public Zone field() {
        Zone z = Zone.between(field1.value, field2.value);
        return z == null || z.blocks() > LARGEST ? null : z;
    }

    /** @return why the marked field does not count, or null */
    String oversized() {
        Zone z = Zone.between(field1.value, field2.value);
        return z == null || z.blocks() <= LARGEST ? null : "Das markierte Feld hat " + z.blocks() + " Blöcke, höchstens " + LARGEST + " gehen";
    }

    /** Where monsters are hunted, null without marks; they are made on the floor. */
    Zone hunting() {
        Zone z = Zone.between(hunt1.value, hunt2.value);
        return z == null ? null : z.grow(0, 2, 3);
    }

    /** The first mark, where the hunter waits. */
    BlockPos post() {
        Zone.Spot s = Zone.Spot.read(hunt1.value);
        return new BlockPos(s.x(), s.y(), s.z());
    }

    private Zone room() {
        Zone z = Zone.between(room1.value, room2.value);
        return z == null ? null : z.room();
    }

    public boolean running() {
        return leg != Leg.OFF;
    }

    String problem() {
        return problem;
    }

    /** Whether a terminal of the last way was off: no power, or not connected. */
    boolean dark() {
        return dark;
    }

    /** A storage of the last way that did not open, or null. */
    String shut() {
        return shut;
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
        work = null;
        station = null;
        begin(p, tooled, fits);
        enter(p, Leg.OUT);
    }

    /** Only to the start point. */
    void out(LocalPlayer p) {
        order(p, Map.of(), null, null);
        enter(p, Leg.OUT);
    }

    /** Only fetches these plain items, stores nothing, and stays there. */
    void fetch(LocalPlayer p, Map<String, Integer> items) {
        order(p, items, null, null);
    }

    /** To the nearest one of these in the base. */
    void visit(LocalPlayer p, Station what) {
        order(p, Map.of(), null, what);
    }

    /** Where the last visit has led. */
    BlockPos station() {
        return chest;
    }

    private void order(LocalPlayer p, Map<String, Integer> items, java.util.ArrayDeque<Order.Step> steps, Station what) {
        errand = new HashMap<>(items);
        work = steps;
        station = what;
        begin(p, x -> true, s -> false);
        if (near(p)) leg = Leg.LOOK;
        else enter(p, Leg.OUT);
    }

    /** Lets machines in the base do these steps, each with one kind of input, or two for an infuser. @param operates whether a kind of recipe is done by a block */
    void operate(LocalPlayer p, List<Order.Step> steps, java.util.function.BiPredicate<String, String> operates) {
        this.operates = operates;
        loaded = false;
        order(p, Map.of(), new java.util.ArrayDeque<>(steps), null);
    }

    /** Before new work, so that nothing of the last one is told again. */
    void fresh() {
        loaded = false;
        infusers.clear();
    }

    /** Own material that stayed in a machine, empty when none did. */
    String left() {
        return work == null || !loaded ? "" : " In der Maschine bei " + chest.toShortString() + " liegt noch Material.";
    }

    /** @return the step at which the work ended, null when all are done */
    Order.Step open() {
        return work == null ? null : work.peek();
    }

    private void begin(LocalPlayer p, Predicate<LocalPlayer> tooled, Predicate<ItemStack> fits) {
        this.tooled = tooled;
        this.fits = fits;
        unreachable = 0;
        Zone.Spot s = target();
        gate = new BlockPos(s.x(), s.y(), s.z());
        settled = typed.value.isBlank();
        Zone keep = margin();
        // An order has nothing to dig itself out of: mining brings the player to the start point by itself.
        digs = errand == null && (underground(p) || BaseGuard.dugAt(p.blockPosition()) && below(p)) && (keep == null || !keep.contains(new Zone.Spot(p.getBlockX(), p.getBlockY(), p.getBlockZ(), p.level().dimension().location().getPath())));
        chests.clear();
        Kyrox.LOG.info("Way home from {}, may dig {}", p.blockPosition().toShortString(), digs);
    }

    void stop(LocalPlayer p) {
        if (leg == Leg.WORK && p != null) {
            // What a dead player takes out is lost.
            if (work != null && p.isAlive()) empty(p);
            p.closeContainer();
        }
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
            // Its own tunnel can end at the margin of the base, where nothing is dug: then first up into the open, no matter where.
            if (digs && leg == Leg.OUT && tries % 2 == 1) BaritoneLink.level(top(p, net.minecraft.core.Direction.Plane.HORIZONTAL.stream().min(Comparator.comparingInt(d -> top(p, d))).orElseThrow()));
            else BaritoneLink.go(gate.getX(), gate.getY(), gate.getZ());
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
            case LOOK -> begin(p);
            case OUT, BACK -> {
                if (!settled) settle(p);
                if (digs && leg == Leg.OUT && p.onGround() && !underground(p) && !below(p)) {
                    digs = false;
                    walk(p);
                }
                if (p.blockPosition().distManhattan(gate) > 1 || !p.onGround()) yield walking(p);
                if (leg == Leg.BACK || only() || errand != null && errand.isEmpty() && work == null && station == null) {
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
                if (station != null) {
                    over();
                    yield Result.DONE;
                }
                leg = Leg.OPEN;
                age = 0;
                yield Result.GOING;
            }
            case OPEN -> {
                if (work != null && age > ANSWER && p.containerMenu == p.inventoryMenu) {
                    Kyrox.LOG.info("Machine does not open: {}", chest.toShortString());
                    // Never on to another one while own material lies in this one.
                    if (loaded) yield fail(p, "Die Maschine bei " + chest.toShortString() + " geht nicht mehr auf, dort liegt noch Material");
                    yield another(p) ? Result.GOING : fail(p, "Keine passende Maschine geht auf");
                }
                open(p);
                yield Result.GOING;
            }
            case WORK -> {
                if (work != null) yield operate(p);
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

    /** An order ends where it is done. */
    private void over() {
        BaritoneLink.stop();
        BaritoneLink.gentle(false);
        leg = Leg.OFF;
    }

    /** Under rock that nobody has built, also at the bottom of an open shaft; a roof is thinner and of other blocks. */
    private static boolean underground(LocalPlayer p) {
        int deep = 0;
        for (int[] side : new int[][] {{0, 0}, {3, 0}, {-3, 0}, {0, 3}, {0, -3}}) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(p.getBlockX() + side[0], p.getBlockY() + 2, p.getBlockZ() + side[1]);
            int rock = 0;
            for (int top = p.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()); at.getY() < top && rock < ROCK; at.move(0, 1, 0)) {
                var s = p.level().getBlockState(at);
                if (!s.getCollisionShape(p.level(), at).isEmpty() && (s.is(net.minecraft.tags.BlockTags.OVERWORLD_CARVER_REPLACEABLES) || s.is(net.minecraft.tags.BlockTags.NETHER_CARVER_REPLACEABLES))) rock++;
            }
            if (rock >= ROCK) deep++;
        }
        return deep >= 3;
    }

    private static final int ROCK = 4;

    /** Covered, or in a pit that no jump leads out of: the ground is higher on at least three sides. */
    private static boolean below(LocalPlayer p) {
        if (!p.level().canSeeSky(p.blockPosition())) return true;
        int higher = 0;
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL)
            if (top(p, d) > p.getBlockY() + 1) higher++;
        return higher >= 3;
    }

    /** Where one could stand three blocks that way. The height map without leaves is never sent to a client. */
    private static int top(LocalPlayer p, net.minecraft.core.Direction d) {
        return p.level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, p.getBlockX() + 3 * d.getStepX(), p.getBlockZ() + 3 * d.getStepZ());
    }

    private static boolean free(LocalPlayer p, BlockPos at) {
        return p.level().getBlockState(at).getCollisionShape(p.level(), at).isEmpty();
    }

    /** In sight too: the server would open it through a wall as well, but no player could. */
    private static boolean reaches(LocalPlayer p, BlockPos at) {
        return p.canInteractWithBlock(at, 0) && seen(p, at) != null;
    }

    /** A point of the block the player sees, or null. Under a shelf only the front shows, the line to the middle grazes the shelf. */
    private static Vec3 seen(LocalPlayer p, BlockPos at) {
        Vec3 eye = p.getEyePosition(), middle = Vec3.atCenterOf(at);
        List<Vec3> points = new ArrayList<>(List.of(middle));
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) points.add(middle.add(Vec3.atLowerCornerOf(d.getNormal()).scale(0.4)));
        for (Vec3 to : points) if (p.level().clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p)).getBlockPos().equals(at)) return to;
        return null;
    }

    private Result walking(LocalPlayer p) {
        if (p.position().distanceTo(place) > 2) {
            place = p.position();
            still = 0;
        } else {
            still += BaritoneLink.working() ? 1 : 5;
        }
        if (still < STUCK) return Result.GOING;
        if (++tries < TRIES) {
            Kyrox.LOG.info("No step on the way home at {}: {}", p.blockPosition().toShortString(), BaritoneLink.describe());
            walk(p);
            return Result.GOING;
        }
        if (leg != Leg.IN) return fail(p, digs && leg == Leg.OUT ? "No way to the start point" : "No way to the start point without digging. Kyrox leaves walls alone: open the way or move the start point");
        // One chest behind a machine does not spoil the others.
        unreachable++;
        Kyrox.LOG.info("Chest out of reach: {}", chest.toShortString());
        return another(p) ? Result.GOING : fail(p, "No way to the " + (work != null ? "machine" : station == Station.BENCH ? "crafting table or Crafting Grid" : station == Station.OVEN ? "furnace" : "storage") + " without digging. Kyrox leaves walls alone: open the way");
    }

    /** At the start point: which chests are there. */
    private Result begin(LocalPlayer p) {
        if (work != null) return machine(p);
        if (station != null) {
            chests.clear();
            for (BlockPos at : stations(p, station)) chests.add(at);
            chests.sort(Comparator.comparingDouble(at -> at.distSqr(p.blockPosition())));
            return another(p) ? Result.GOING : fail(p, station == Station.BENCH ? "There is no crafting table and no working Crafting Grid in the base" : "There is no furnace in the base");
        }
        Zone room = room();
        dark = false;
        shut = null;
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
        if (chests.isEmpty() && (errand == null || !errand.isEmpty())) return fail(p, "Im Kistenraum steht keine Kiste");
        chest = null;
        // Nothing to store and nothing to fetch: that was all.
        advance(p);
        return Result.GOING;
    }

    private static boolean serves(net.minecraft.world.level.block.state.BlockState s, Station what) {
        if (what == Station.OVEN) return s.is(net.minecraft.world.level.block.Blocks.FURNACE);
        return s.getBlock() instanceof net.minecraft.world.level.block.CraftingTableBlock || grid(s) && s.getValues().entrySet().stream().noneMatch(e -> e.getKey().getName().equals("active") && e.getValue().equals(false));
    }

    private static final java.util.regex.Pattern GRID = java.util.regex.Pattern.compile("refinedstorage:(\\w+_)?crafting_grid");

    /** A Crafting Grid of Refined Storage. */
    static boolean grid(net.minecraft.world.level.block.state.BlockState s) {
        return GRID.matcher(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString()).matches();
    }

    /** What stands in the base to craft at or to smelt in, as far as it is loaded. */
    List<BlockPos> stations(LocalPlayer p, Station what) {
        Zone z = walls();
        List<BlockPos> out = new ArrayList<>();
        if (z == null || !z.dimension().equals(p.level().dimension().location().getPath())) return out;
        for (int cx = z.x1() >> 4; cx <= z.x2() >> 4; cx++) for (int cz = z.z1() >> 4; cz <= z.z2() >> 4; cz++) {
            if (!p.level().hasChunk(cx, cz)) continue;
            var chunk = p.level().getChunk(cx, cz);
            for (int cy = z.y1() >> 4; cy <= z.y2() >> 4; cy++) {
                int i = chunk.getSectionIndexFromSectionY(cy);
                if (i < 0 || i >= chunk.getSectionsCount() || !chunk.getSection(i).maybeHas(s -> serves(s, what))) continue;
                for (BlockPos at : BlockPos.betweenClosed(Math.max(z.x1(), cx << 4), Math.max(z.y1(), cy << 4), Math.max(z.z1(), cz << 4), Math.min(z.x2(), (cx << 4) + 15), Math.min(z.y2(), (cy << 4) + 15), Math.min(z.z2(), (cz << 4) + 15)))
                    if (serves(chunk.getBlockState(at), what)) out.add(at.immutable());
            }
        }
        return out;
    }

    /** The machines for the next step, nearest first. */
    private Result machine(LocalPlayer p) {
        Order.Step s = work.peek();
        loaded = false;
        if (s == null) {
            over();
            return Result.DONE;
        }
        Zone base = walls();
        chests.clear();
        for (int cx = SectionPos.blockToSectionCoord(base.x1()); cx <= SectionPos.blockToSectionCoord(base.x2()); cx++)
            for (int cz = SectionPos.blockToSectionCoord(base.z1()); cz <= SectionPos.blockToSectionCoord(base.z2()); cz++)
                for (BlockEntity e : p.level().getChunk(cx, cz).getBlockEntities().values()) {
                    BlockPos at = e.getBlockPos();
                    if (base.contains(at.getX(), at.getY(), at.getZ()) && operates.test(s.machine(), BuiltInRegistries.BLOCK.getKey(e.getBlockState().getBlock()).toString())) chests.add(at.immutable());
                }
        chests.sort(Comparator.comparingDouble(at -> at.distSqr(p.blockPosition())));
        // What the steps before left of a chemical is in that one, and the amounts count on it.
        BlockPos same = additive(s) == null ? null : infusers.get(additive(s));
        if (same != null) chests.retainAll(List.of(same));
        // One with the rest of another chemical takes nothing.
        else if (additive(s) != null) chests.sort(Comparator.comparing(infusers::containsValue));
        enough = p.getInventory().countItem(item(s.result())) + (int) s.made();
        input.clear();
        List<String> all = new java.util.ArrayList<>(s.uses().keySet());
        java.util.Collections.reverse(all);
        all.forEach(id -> input.put(id, s.uses().get(id).intValue()));
        Kyrox.LOG.info("{} {} at one of {} machines", s.made(), s.result(), chests.size());
        return another(p) ? Result.GOING : fail(p, same == null ? "In der Basis steht keine passende Maschine" : "Der Infuser mit dem Rest des Zusatzes bei " + same.toShortString() + " ist nicht mehr da");
    }

    private static net.minecraft.world.item.Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    /** One click per tick: results out, material in. */
    private Result operate(LocalPlayer p) {
        AbstractContainerMenu m = p.containerMenu;
        if (m == p.inventoryMenu) {
            // Closed by the server or the player: again, what lies in it is ours.
            leg = Leg.OPEN;
            age = 0;
            return Result.GOING;
        }
        if (age < CONTENT) return Result.GOING;
        Order.Step s = work.peek();
        String first = s.uses().keySet().iterator().next();
        List<Slot> main = Machines.inputs(m), extra = Machines.extras(m), in = java.util.stream.Stream.concat(main.stream(), extra.stream()).toList(), out = Machines.outputs(m);
        if (loaded && (in.isEmpty() || out.isEmpty())) {
            // Not the window of this machine; on to another one would leave the material behind.
            p.closeContainer();
            return fail(p, "Ein anderes Fenster ging auf");
        }
        if (in.isEmpty() || out.isEmpty() || !loaded && (in.stream().anyMatch(Slot::hasItem) || out.stream().anyMatch(Slot::hasItem))) {
            Kyrox.LOG.info("Machine in use: {}", chest.toShortString());
            p.closeContainer();
            return another(p) ? Result.GOING : fail(p, "Alle passenden Maschinen sind belegt");
        }
        int have = p.getInventory().countItem(item(s.result()));
        if (!loaded || have != seen) waiting = 0;
        if (have != seen) stuck = 0;
        seen = have;
        if (have >= enough) {
            // An infuser with a full tank leaves what it did not need; the next one would find the machine in use.
            empty(p);
            p.closeContainer();
            if (loaded) return fail(p, "Das Inventar ist voll");
            if (additive(s) != null) infusers.put(additive(s), chest);
            work.poll();
            return machine(p);
        }
        for (List<Slot> all : List.of(in, out)) for (Slot o : all) if (o.hasItem() && !ours(o, s)) {
            empty(p);
            p.closeContainer();
            return fail(p, "In der Maschine bei " + chest.toShortString() + " liegt etwas anderes");
        }
        for (Slot o : out) if (o.hasItem()) {
            if (++stuck > ANSWER) {
                empty(p);
                p.closeContainer();
                return fail(p, "Das Inventar ist voll");
            }
            if (stuck % 10 == 1) MC.gameMode.handleInventoryMouseClick(m.containerId, o.index, 0, ClickType.QUICK_MOVE, p);
            return Result.GOING;
        }
        int share = Order.share(s.uses().get(first), s.goes(), main.size(), item(first).getDefaultMaxStackSize()), each = (int) (s.uses().get(first) / s.goes());
        // A slot that got only a part of a go comes first, or the material runs out before it is whole.
        main = main.stream().sorted(Comparator.comparing(o -> o.getItem().getCount() % each == 0)).toList();
        for (String id : input.keySet()) for (Slot to : id.equals(first) ? main : extra) if (input.get(id) > 0 && (!to.hasItem() || Recipes.id(to.getItem()).equals(id) && to.getItem().getCount() < Math.min(to.getItem().getMaxStackSize(), id.equals(first) ? share : 64)))
            for (Slot from : m.slots) if (from.container == p.getInventory() && from.hasItem() && from.getItem().getComponentsPatch().isEmpty() && Recipes.id(from.getItem()).equals(id)) {
                if (++stuck > ANSWER) {
                    empty(p);
                    p.closeContainer();
                    // An infuser with another chemical in it; the next one may be free.
                    if (!loaded && another(p)) return Result.GOING;
                    return fail(p, "Eine Maschine nimmt das Material nicht an");
                }
                if (stuck % 10 != 1) return Result.GOING;
                int before = p.getInventory().countItem(item(id));
                Stores.part(p, m, from, to, Math.min(input.get(id), Math.min(id.equals(first) ? share : 64, to.getItem().isEmpty() ? 64 : to.getItem().getMaxStackSize()) - to.getItem().getCount()));
                int put = before - p.getInventory().countItem(item(id));
                input.merge(id, -put, Integer::sum);
                if (put > 0) {
                    loaded = true;
                    stuck = 0;
                }
                return Result.GOING;
            }
        if (++waiting <= IDLE) return Result.GOING;
        empty(p);
        p.closeContainer();
        return fail(p, "Eine Maschine arbeitet nicht oder gibt nichts heraus (kein Strom, oder sie schiebt das Ergebnis automatisch weiter)");
    }

    /** @return what an infuser turns into its chemical, null for other machines */
    private static String additive(Order.Step s) {
        return s.uses().size() == 2 ? List.copyOf(s.uses().keySet()).get(1) : null;
    }

    /** Result or input of the step. */
    private static boolean ours(Slot o, Order.Step s) {
        String id = Recipes.id(o.getItem());
        return id.equals(s.result()) || s.uses().containsKey(id);
    }

    /** Takes the own material out of the open machine again. */
    private void empty(LocalPlayer p) {
        AbstractContainerMenu m = p.containerMenu;
        Order.Step step = work.peek();
        if (!loaded || step == null || Machines.inputs(m).isEmpty()) return;
        for (List<Slot> all : List.of(Machines.outputs(m), Machines.inputs(m), Machines.extras(m))) for (Slot s : all)
            if (s.hasItem() && ours(s, step)) MC.gameMode.handleInventoryMouseClick(m.containerId, s.index, 0, ClickType.QUICK_MOVE, p);
        // With a full inventory something stays in it.
        loaded = java.util.stream.Stream.of(Machines.outputs(m), Machines.inputs(m), Machines.extras(m)).flatMap(List::stream).anyMatch(s -> s.hasItem() && ours(s, step));
    }

    public static boolean storage(BlockEntity e) {
        if (e == null || e instanceof TrappedChestBlockEntity) return false;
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
        return station != null || (work != null ? !work.isEmpty() : errand != null ? !errand.isEmpty() : !tooled.test(p) || Use.meals(p) < meals.value || spares(p));
    }

    private static boolean spares(LocalPlayer p) {
        for (int i = 0; i < 36; i++) if (Modules.AFK_MINING.spare(p, p.getInventory().getItem(i))) return true;
        return false;
    }

    private void open(LocalPlayer p) {
        if (p.containerMenu != p.inventoryMenu) {
            leg = Leg.WORK;
            cap = null;
            dark |= Stores.REFINED.isOpen(p) && p.level().getBlockState(chest).getValues().entrySet().stream().anyMatch(e -> e.getKey().getName().equals("active") && e.getValue().equals(false));
            age = next = moved = asking = stuck = 0;
        } else if (age > ANSWER) {
            Kyrox.LOG.info("Chest does not open: {}", chest.toShortString());
            shut = chest.toShortString();
            advance(p);
        } else if (age % 20 == 1 && Hands.claim(this)) {
            // An upgrade, installer or configurator would work on the machine, a dye on a terminal, and the base guard refuses a block.
            boolean plain = work == null && p.level().getBlockState(chest).getMenuProvider(p.level(), chest) != null;
            if (!plain && !harmless(p.getMainHandItem()) && (calm(p) || work != null)) return;
            Vec3 to = seen(p, chest);
            if (to == null) to = Vec3.atCenterOf(chest);
            Control.look(p, to);
            MC.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(to, net.minecraft.core.Direction.UP, chest, false));
        }
    }

    /** Takes something harmless into the hand. @return false when there is nothing, or nothing to change */
    static boolean calm(LocalPlayer p) {
        if (harmless(p.getMainHandItem())) return false;
        int to = -1;
        for (int i = 35; i >= 0; i--) if (harmless(p.getInventory().getItem(i)) && (to < 0 || p.getInventory().getItem(i).isEmpty() || !p.getInventory().getItem(to).isEmpty())) to = i;
        if (to >= 0) Hands.select(p, to);
        return to >= 0;
    }

    /** Nothing in the hand, or an item without a use of its own like an ingot. */
    private static boolean harmless(ItemStack s) {
        return s.isEmpty() || s.getItem().getClass() == net.minecraft.world.item.Item.class;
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

    /** A chest room is marked, but no chest in it was ever opened. */
    boolean unseen() {
        return room() != null && stock.total().isEmpty();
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
        if (another(p)) return;
        if (errand != null) over();
        else enter(p, Leg.BACK);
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
