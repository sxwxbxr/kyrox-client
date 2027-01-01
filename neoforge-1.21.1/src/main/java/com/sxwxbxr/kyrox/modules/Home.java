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
import java.util.stream.Stream;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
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

    private enum Leg { OFF, LOOK, OUT, IN, OPEN, WORK, UNPACK, BACK }

    /** This near to the marked base nothing is dug on the way home or for an order: a house is often larger than its marks. */
    private static final int MARGIN = 16;

    /** Ticks: without a step before the way is asked for again, for a window to open, for its content to arrive, for the storage network to have handed everything out. */
    private static final int STUCK = 200, ANSWER = 60, CONTENT = 5, SETTLED = 45;
    private static final int TRIES = 4;

    private final Setting.Spot corner1 = spot("ecke1", "Base, corner 1"), corner2 = spot("ecke2", "Base, corner 2");
    private final Setting.Spot start = spot("start", "Change exit: stand at the place outside");
    private final Setting.Text typed = text("koordinaten", "Coordinates of the exit (empty: found by itself)", "");
    private final Setting.Spot room1 = spot("lager1", "Chest room, corner 1"), room2 = spot("lager2", "Chest room, corner 2");
    private final Setting.Spot field1 = spot("feld1", "Field, corner 1"), field2 = spot("feld2", "Field, corner 2");
    private final Setting.Spot hunt1 = spot("jagd1", "Hunting area, corner 1 (Kyrox waits here)"), hunt2 = spot("jagd2", "Hunting area, corner 2");
    private final Setting.Num top = num("oben", "Top of the base, blocks higher or lower", 0, -64, 64, 1), bottom = num("unten", "Bottom of the base, blocks deeper or less deep", 0, -64, 64, 1);
    /** What of the finds may be used. */
    private final Map<Survey.Kind, Setting.Bool> uses = new java.util.EnumMap<>(Map.of(
            Survey.Kind.NETWORK, bool("nutztnetz", "Use Refined Storage", true), Survey.Kind.MACHINES, bool("nutztmaschinen", "Use machines", true),
            Survey.Kind.CHESTS, bool("nutztkisten", "Use chests", true), Survey.Kind.FIELD, bool("nutztfeld", "Use the field", true), Survey.Kind.TABLE, bool("nutzttisch", "Use Crafting Table and Furnace", true)));
    /** Coming home from mining was switched on once, when a base was there; whoever switches it off keeps that. */
    private final Setting.Bool adopted = bool("uebernommen", "Return home was switched on with the base", false);
    private final Setting.Bool outline = bool("rahmen", "Show base outline in the world", false);
    public final Survey survey = new Survey();
    /** The finds that the known contents were last compared with. */
    private List<Survey.Found> listed;
    private final Setting.Num meals = num("essen", "Food to take along", 32, 8, 128, 8);

    private final Setting.Text query = text("suche", "Search the storage", "");
    private final Setting.Places found = places("funde", "Found", this::visit);

    /** What was seen in the storage at the last visit. */
    private static final int SHOWN = 8;
    private final Stock stock = new Stock();
    private String asked;
    /** Ticks since the storage network was asked for something; it answers later. */
    private int asking;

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
    /** Only looks into what was never open. */
    private boolean peek;
    /** A working network was open on this way; another terminal shows the same. */
    private boolean served;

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
        super(Category.BARITONE, "heimkehr", "Base");
        found.none = "Nothing found";
        found.own = false;
        for (Setting<?> s : List.of(corner1, corner2, start, typed, room1, room2, field1, field2, hunt1, hunt2, top, bottom)) s.perWorld = true;
        uses.values().forEach(s -> s.perWorld = true);
        for (Setting<?> s : List.of(room1, room2, field1, field2, corner1, corner2, hunt1, hunt2, outline, adopted)) s.hidden = true;
        // A profile from before would switch the way home on again.
        adopted.byHand = true;
        uses.values().forEach(s -> s.hidden = true);
    }

    /** Into another world: neither the marks nor the content of the chests hold there. */
    public void moved() {
        if (running()) stop(MC.player);
        stock.load(Modules.kept("lager"));
        survey.load();
        asked = null;
    }

    public boolean uses(Survey.Kind kind) {
        return uses.containsKey(kind) && uses.get(kind).value;
    }

    /** What is typed goes before the mark, and that before the way out that was found. */
    private Zone.Spot target() {
        Zone base = base();
        BlockPos out = survey.exit();
        if (typed.value.isBlank()) return !start.value.isBlank() ? Zone.Spot.read(start.value) : base == null || out == null ? null : new Zone.Spot(out.getX(), out.getY(), out.getZ(), base.dimension());
        return Zone.Spot.typed(typed.value, base != null ? base.dimension() : MC.level == null ? "" : MC.level.dimension().location().getPath());
    }

    /** Only a place to go to and wait, without base and chests. */
    boolean only() {
        return corner1.value.isEmpty() && corner2.value.isEmpty();
    }

    /** The marked base, or null. Marked from the floor alone it reaches from the cellar to above the roof; the floor always belongs to it. */
    public Zone base() {
        Zone z = Zone.between(corner1.value, corner2.value);
        if (z == null) return null;
        Zone all = z.flat() ? z.grow(0, 8, 24) : z.grow(0, 1, 1);
        int down = Math.min(all.y1() - bottom.asInt(), z.y1()), up = Math.max(all.y2() + top.asInt(), z.y2());
        return new Zone(all.x1(), down, all.z1(), all.x2(), up, all.z2(), all.dimension());
    }

    /** In the marked base or at the start point, where the work is done. */
    boolean home(LocalPlayer p) {
        Zone.Spot here = new Zone.Spot(p.getBlockX(), p.getBlockY(), p.getBlockZ(), p.level().dimension().location().getPath());
        Zone base = base();
        Zone.Spot gate = target();
        return base != null && base.contains(here) || gate != null && new Zone(gate.x(), gate.y(), gate.z(), gate.x(), gate.y(), gate.z(), gate.dimension()).grow(4, 4, 4).contains(here);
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

    /** Around all plants in the base, null without one. */
    public Zone field() {
        List<Survey.Found> plants = survey.of(Survey.Kind.FIELD);
        if (plants.isEmpty() || walls() == null) return null;
        int[] x = plants.stream().mapToInt(f -> f.at().getX()).sorted().toArray(), y = plants.stream().mapToInt(f -> f.at().getY()).sorted().toArray(), z = plants.stream().mapToInt(f -> f.at().getZ()).sorted().toArray();
        int last = x.length - 1;
        return new Zone(x[0], y[0], z[0], x[last], y[last], z[last], walls().dimension());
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
        if (!Modules.known()) return "this world cannot be told apart from others";
        if (only()) return target() == null ? "mark two corners of your base first" : null;
        Zone base = base();
        if (base == null) return corner1.value.isEmpty() ? "corner 1 of the base is missing" : corner2.value.isEmpty() ? "corner 2 of the base is missing" : "the two corners lie in different dimensions";
        return vast() ? "the corners are too far apart, at most " + WIDEST + " blocks on each side" : null;
    }

    /** Too large to be looked through; nothing is dug there all the same. */
    public boolean vast() {
        Zone z = base();
        return z != null && Math.max(z.y2() - z.y1(), Math.max(z.x2() - z.x1(), z.z2() - z.z1())) >= WIDEST;
    }

    // ---- For the page of the menu

    private static final int WIDEST = 256;

    /** @return what has to be done before Kyrox can work in the base, null when it is ready */
    public String trouble() {
        if (base() == null) return corner1.value.isEmpty() ? "Corner 1 is missing" : corner2.value.isEmpty() ? "Corner 2 is missing" : "The two corners lie in different dimensions";
        if (vast()) return "Your corners are too far apart. At most " + WIDEST + " blocks on each side work";
        if (incomplete() != null) return incomplete();
        if (!survey.complete() && survey.all().isEmpty()) return "Kyrox is looking through your base";
        if (survey.of(Survey.Kind.NETWORK).isEmpty() && survey.of(Survey.Kind.CHESTS).isEmpty()) return "No Refined Storage grid and no chest found inside the corners";
        if (!survey.unreachable().isEmpty()) return "No way to " + survey.unreachable().get(0).block().getName().getString() + " without digging. Open a door or clear the way";
        return shutIn();
    }

    public Setting.Spot corner(int i) {
        return i == 1 ? corner1 : corner2;
    }

    public Setting.Spot hunt(int i) {
        return i == 1 ? hunt1 : hunt2;
    }

    public Setting.Bool use(Survey.Kind kind) {
        return uses.get(kind);
    }

    public Setting.Bool outline() {
        return outline;
    }

    /** Where the way out ends, null without one. */
    public BlockPos exit() {
        Zone.Spot s = target();
        return s == null ? null : new BlockPos(s.x(), s.y(), s.z());
    }

    /** @return why no way leads out of the base, or null */
    public String shutIn() {
        Zone.Spot gate = target();
        Zone base = base();
        if (gate == null) return !typed.value.isBlank() ? "The coordinates of the exit cannot be read, an example is 100 64 -200" : survey.complete() ? NO_EXIT : "Kyrox is still looking for a way out of the base";
        if (base == null) return null;
        return !gate.dimension().equals(base.dimension()) ? "The exit lies in another dimension than the base" : base.contains(gate) ? "The exit lies inside the base" : null;
    }

    private static final String NO_EXIT = "No way out of the base without digging. Open a door, or set the exit by hand under Advanced";

    /** Switched on, marked, with a way out, and in the same dimension. */
    boolean ready(LocalPlayer p) {
        return active() && incomplete() == null && shutIn() == null && target().dimension().equals(p.level().dimension().location().getPath());
    }

    /** @return why nobody can come home although it is wanted, or null */
    String obstacle(LocalPlayer p) {
        if (!active() || corner1.value.isEmpty() && corner2.value.isEmpty() && target() == null || ready(p)) return null;
        return incomplete() != null ? incomplete() : shutIn() != null ? shutIn() : "the base lies in another dimension";
    }

    /** @param tooled a usable tool is there @param fits this one would be */
    void go(LocalPlayer p, Predicate<LocalPlayer> tooled, Predicate<ItemStack> fits) {
        errand = null;
        work = null;
        station = null;
        peek = false;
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

    /** Looks into every storage of the base that was never open, without taking anything. */
    void peek(LocalPlayer p) {
        order(p, Map.of(), null, null);
        peek = true;
    }

    /** Chests that may be used and were never open. */
    public List<BlockPos> unopened() {
        return survey.of(Survey.Kind.CHESTS).stream().map(Survey.Found::at).filter(at -> !stock.knows(name(at))).toList();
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
        peek = false;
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

    /** How many steps at machines are left. */
    int steps() {
        return work == null ? 0 : work.size();
    }

    /** Own material that stayed in a machine, empty when none did. */
    String left() {
        return work == null || !loaded ? "" : " In the machine at " + chest.toShortString() + " there is still material.";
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
        gate = s == null ? null : new BlockPos(s.x(), s.y(), s.z());
        settled = typed.value.isBlank();
        Zone keep = margin();
        // An order has nothing to dig itself out of: mining brings the player to the start point by itself.
        bag = 0;
        digs = errand == null && (underground(p) || BaseGuard.dugAt(p.blockPosition()) && below(p)) && (keep == null || !keep.contains(new Zone.Spot(p.getBlockX(), p.getBlockY(), p.getBlockZ(), p.level().dimension().location().getPath())));
        chests.clear();
        Kyrox.LOG.info("Way home from {}, may dig {}", p.blockPosition().toShortString(), digs);
    }

    void stop(LocalPlayer p) {
        if (p != null && (leg == Leg.WORK || unpacking && Stores.BACKPACK.isOpen(p))) {
            // What a dead player takes out is lost.
            if (work != null && p.isAlive()) empty(p);
            p.closeContainer();
        }
        leg = Leg.OFF;
        unpacking = false;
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
            else if (gate != null) BaritoneLink.go(gate.getX(), gate.getY(), gate.getZ());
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
            if (leg == Leg.UNPACK) {
                // One that was asked for may still open, and is closed then.
                if (unpacking && Stores.BACKPACK.isOpen(p)) {
                    p.closeContainer();
                    unpacking = false;
                }
            }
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
                if (shutIn() != null) yield fail(p, shutIn());
                if (!settled) settle(p);
                if (digs && leg == Leg.OUT && p.onGround() && !underground(p) && !below(p)) {
                    digs = false;
                    walk(p);
                }
                if (p.blockPosition().distManhattan(gate) > 1 || !p.onGround()) yield walking(p);
                if (leg == Leg.BACK || only() || errand != null && errand.isEmpty() && work == null && station == null && !peek) {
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
                    if (loaded) yield fail(p, "The machine at " + chest.toShortString() + " does not open any more, there is still material in it");
                    yield another(p) ? Result.GOING : fail(p, "No fitting machine opens");
                }
                open(p);
                yield Result.GOING;
            }
            case UNPACK -> unpack(p);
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
            Kyrox.LOG.info("No step on the way home at {}, {}, in sight {}: {}", p.position(), leg, chest == null ? null : seen(p, chest), BaritoneLink.describe());
            walk(p);
            return Result.GOING;
        }
        if (leg != Leg.IN) return fail(p, digs && leg == Leg.OUT ? "No way to the exit" : "No way to the exit without digging. Kyrox leaves walls alone: open the way or set another exit");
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
            chests.sort(Comparator.comparing((BlockPos at) -> !network(p, at)).thenComparingDouble(at -> at.distSqr(p.blockPosition())));
            return another(p) ? Result.GOING : fail(p, station == Station.BENCH ? "There is no crafting table and no working Crafting Grid in the base" : "There is no furnace in the base");
        }
        dark = served = false;
        shut = null;
        chests.clear();
        List<BlockPos> boxes = new ArrayList<>(peek ? unopened() : survey.of(Survey.Kind.CHESTS).stream().map(Survey.Found::at).toList()), networks = new ArrayList<>(survey.of(Survey.Kind.NETWORK).stream().map(Survey.Found::at).toList());
        for (List<BlockPos> some : List.of(boxes, networks)) some.sort(Comparator.comparingDouble(at -> at.distSqr(p.blockPosition())));
        if (errand != null) boxes.sort(Comparator.comparing(at -> java.util.Collections.disjoint(stock.at(name(at)).keySet(), errand.keySet())));
        // The network comes first. Its other terminals only count when that one fails.
        if (!networks.isEmpty()) chests.add(networks.remove(0));
        chests.addAll(boxes);
        chests.addAll(networks);
        Kyrox.LOG.info("Storages in the base: {}", chests.size());
        if (chests.isEmpty() && (errand == null || !errand.isEmpty())) return fail(p, "There is no storage in the base that Kyrox may use");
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

    /** What stands in the base to craft at or to smelt in and works. */
    List<BlockPos> stations(LocalPlayer p, Station what) {
        return Stream.of(Survey.Kind.NETWORK, Survey.Kind.TABLE).flatMap(k -> survey.of(k).stream()).map(Survey.Found::at).filter(at -> serves(p.level().getBlockState(at), what)).toList();
    }

    /** The machines for the next step, nearest first. */
    private Result machine(LocalPlayer p) {
        Order.Step s = work.peek();
        loaded = false;
        if (s == null) {
            over();
            return Result.DONE;
        }
        chests.clear();
        for (Survey.Found f : survey.of(Survey.Kind.MACHINES)) if (operates.test(s.machine(), BuiltInRegistries.BLOCK.getKey(f.block()).toString())) chests.add(f.at());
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
        return another(p) ? Result.GOING : fail(p, same == null ? "There is no fitting machine in the base" : "The infuser with the rest of the additive at " + same.toShortString() + " is gone");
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
            return fail(p, "Another window opened");
        }
        if (in.isEmpty() || out.isEmpty() || !loaded && (in.stream().anyMatch(Slot::hasItem) || out.stream().anyMatch(Slot::hasItem))) {
            Kyrox.LOG.info("Machine in use: {}", chest.toShortString());
            p.closeContainer();
            return another(p) ? Result.GOING : fail(p, "All fitting machines are busy");
        }
        int have = p.getInventory().countItem(item(s.result()));
        if (!loaded || have != seen) waiting = 0;
        if (have != seen) stuck = 0;
        seen = have;
        if (have >= enough) {
            // An infuser with a full tank leaves what it did not need; the next one would find the machine in use.
            empty(p);
            p.closeContainer();
            if (loaded) return fail(p, "The inventory is full");
            if (additive(s) != null) infusers.put(additive(s), chest);
            work.poll();
            return machine(p);
        }
        for (List<Slot> all : List.of(in, out)) for (Slot o : all) if (o.hasItem() && !ours(o, s)) {
            empty(p);
            p.closeContainer();
            return fail(p, "In the machine at " + chest.toShortString() + " there is something else");
        }
        for (Slot o : out) if (o.hasItem()) {
            if (++stuck > ANSWER) {
                empty(p);
                p.closeContainer();
                return fail(p, "The inventory is full");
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
                    return fail(p, "A machine does not accept the material");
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
        return fail(p, "A machine does not work or gives nothing out (no power, or it passes the result on by itself)");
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
        while (!chests.isEmpty() && wants(p)) {
            chest = chests.remove(0);
            if (work == null && station == null && (network(p, chest) ? served : !peek && errand == null && !lacks(p) && !survey.of(Survey.Kind.NETWORK).isEmpty())) continue;
            enter(p, Leg.IN);
            return true;
        }
        return false;
    }

    private boolean wants(LocalPlayer p) {
        return station != null || peek || (work != null ? !work.isEmpty() : errand != null ? !errand.isEmpty() : lacks(p) || spares(p));
    }

    private boolean lacks(LocalPlayer p) {
        return !tooled.test(p) || Use.meals(p) < meals.value;
    }

    private static boolean network(LocalPlayer p, BlockPos at) {
        return BuiltInRegistries.BLOCK.getKey(p.level().getBlockState(at).getBlock()).getNamespace().equals("refinedstorage");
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
        // As long as there is a network everything goes into that, a chest only gives.
        if (errand == null && next < m.slots.size() && !Stores.REFINED.isOpen(p) && !survey.of(Survey.Kind.NETWORK).isEmpty()) next = m.slots.size();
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
        else served |= !dark;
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
        if (stock.knows(name(at)) && items.equals(stock.at(name(at)))) return;
        stock.put(name(at), items);
        Modules.keep("lager", stock.save());
        asked = null;
    }

    /** Notes what the player sees in an own chest. */
    void look(LocalPlayer p, BlockPos at) {
        BlockPos all = Survey.whole(p.level(), at);
        Zone base = walls();
        if (running() || base == null || !base.contains(new Zone.Spot(all.getX(), all.getY(), all.getZ(), p.level().dimension().location().getPath())) || survey.of(Survey.Kind.CHESTS).stream().noneMatch(f -> f.at().equals(all))) return;
        remember(p, p.containerMenu, all);
    }

    /** What may be used of the chests; storage networks count for themselves. */
    Map<String, Integer> chests() {
        return stock.total(survey.of(Survey.Kind.CHESTS).stream().map(f -> name(f.at())).toList());
    }

    private String name(BlockPos at) {
        return at.getX() + " " + at.getY() + " " + at.getZ() + " " + survey.dimension();
    }

    private void visit(String line) {
        Zone.Spot s = Zone.Spot.read(line.split(" · ")[0]);
        if (s == null || !BaritoneLink.loaded() || running() || Modules.AFK_MINING.enabled.value || !s.dimension().equals(MC.level.dimension().location().getPath())) {
            Modules.message("Cannot go there right now");
            return;
        }
        BaritoneLink.beside(s.x(), s.y(), s.z());
    }

    @Override protected void tick(LocalPlayer p) {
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
        if (errand == null) Modules.AFK_MINING.fetched(p);
        if (errand != null) over();
        else if (!spares(p) && !Modules.AFK_MINING.packed().isEmpty() && bag < Stores.backpacks(p)) {
            BaritoneLink.stop();
            leg = Leg.UNPACK;
            age = moved = 0;
        } else enter(p, Leg.BACK);
    }

    /** The backpack that is emptied next. */
    private int bag;
    /** The open backpack is the one asked for here, not one the player has opened. */
    private boolean unpacking;

    /** What mining has put into the backpacks comes out again, one click per tick, and then into the storage. */
    private Result unpack(LocalPlayer p) {
        if (!unpacking) {
            if (!Hands.screenFree() || !Hands.inventoryFree(p)) return Result.GOING;
            Stores.openBackpack(p, bag);
            unpacking = true;
            age = still = next = 0;
            return Result.GOING;
        }
        if (!Stores.BACKPACK.isOpen(p)) {
            if (age > ANSWER) {
                Kyrox.LOG.info("Backpack {} does not open", bag);
                bag++;
                unpacking = false;
                advance(p);
            }
            still = 0;
            return Result.GOING;
        }
        // The click would put what the player holds into the backpack.
        if (still++ < CONTENT || !p.containerMenu.getCarried().isEmpty()) return Result.GOING;
        Map<net.minecraft.world.item.Item, Integer> packed = Modules.AFK_MINING.packed();
        AbstractContainerMenu m = p.containerMenu;
        Slot to = m.slots.stream().filter(s -> s.container == p.getInventory() && s.getContainerSlot() < 36 && !s.hasItem()).findFirst().orElse(null);
        for (Slot s : to == null ? List.<Slot>of() : Stores.packed(m)) {
            net.minecraft.world.item.Item item = s.getItem().getItem();
            int n = s.getItem().getComponentsPatch().isEmpty() ? Math.min(packed.getOrDefault(item, 0), item.getDefaultMaxStackSize()) : 0;
            if (n == 0 || s.index < next) continue;
            int part = Stores.part(p, m, s, to, n);
            if (part == 0) {
                next = s.index + 1;
                return Result.GOING;
            }
            packed.computeIfPresent(item, (k, v) -> v > part ? v - part : null);
            moved++;
            return Result.GOING;
        }
        p.closeContainer();
        unpacking = false;
        Kyrox.LOG.info("Took {} stacks out of backpack {}", moved, bag);
        if (to != null || moved == 0) bag++;
        return begin(p);
    }

    /** Every tick, whether it is switched on or not. */
    public void survey(LocalPlayer p) {
        if (!adopted.value && base() != null) {
            adopted.value = enabled.value = true;
            Modules.save();
        }
        survey.tick(p, Modules.known() && !vast() ? walls() : null);
        if (survey.complete() && survey.all() != listed) {
            listed = survey.all();
            var there = listed.stream().filter(f -> f.kind() == Survey.Kind.CHESTS).map(f -> name(f.at())).collect(java.util.stream.Collectors.toSet());
            stock.keep(there::contains);
            asked = null;
        }
        // Only who has typed some in an earlier version still sees them, to take them out.
        typed.hidden = typed.value.isBlank();
        Zone base = base(), hunting = hunting();
        String here = p.level().dimension().location().getPath();
        Render.areas(!outline.value ? List.of() : Stream.of(base, hunting).filter(z -> z != null && z.dimension().equals(here)).toList());
    }

    @Override protected void onEnable(LocalPlayer p) {
        asked = null;
        String why = incomplete();
        if (why != null) Modules.message("Return Home: " + why);
    }

    @Override protected void onDisable(LocalPlayer p) {
        if (running()) stop(p);
    }
}
