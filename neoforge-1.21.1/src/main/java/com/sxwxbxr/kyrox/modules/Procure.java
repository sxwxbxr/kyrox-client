package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaseGuard;
import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Cookbook;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.MenuScreen;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.Stores;
import com.sxwxbxr.kyrox.core.Craft;
import com.sxwxbxr.kyrox.core.Order;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.Stock;
import com.sxwxbxr.kyrox.core.Zone;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Shows how to get an item: what is there, what is missing, which steps. After a second click it fetches the material and does the steps. */
public final class Procure extends Module {
    private static final int SHOWN = 8, LINES = 40;
    /** Without a marked base machines count this far away. */
    private static final int NEAR = 24;
    private static final String MACHINES = "Machines", FIELD = "Field";
    private static final String START = "CRAFT", SURE = "REALLY?", AGAIN = "ORDER ANYWAY", STOP = "CANCEL";
    /** Stands for the wanted items together with the tools for the work; never an item. */
    private static final String ALL = "kyrox:all", SMELT = "minecraft:smelting", COAL = "minecraft:coal", CHARCOAL = "minecraft:charcoal", STICK = "crafting_on_a_stick:crafting_table";
    /** What something from the marked field or place for hunting costs in a plan, as much as raw material. */
    private static final double HARVEST = 10;
    /** Slots that stay free for what is made on the way. */
    private static final int ROOM = 3;
    /** Among the storages: what Refined Storage has patterns for. */
    private static final String PATTERNS = "Patterns in Refined Storage", NETWORK = "kyrox:network";
    /** Ticks without a new item after which an order has failed, and to wait for the window. */
    private static final int PATIENCE = 1200, BEGUN = 6000, ANSWER = 200;

    private final Setting.Text query = text("suche", "Search an item", "");
    private final Setting.Places hits = places("treffer", "Hits", this::choose);
    private final Setting.Press wish = press("wunsch", "Chosen (click removes it)", "NOTHING YET", () -> choose(null));
    private final Setting.Num amount = num("menge", "Amount", 1, 1, 256, 1);
    private final Setting.Press favourite = press("favorit", "Favorite", "ADD", this::favour);
    private final Setting.Press make = press("herstellen", "Fetch and craft (second click starts)", START, this::press);
    private final Setting.Places missing = places("fehlt", "Missing", l -> {});
    private final Setting.Places taken = places("nimmt", "From the stock", l -> {});
    private final Setting.Places steps = places("schritte", "Steps", l -> {});
    private final Setting.Num rest = num("rest", "Leave in the storage (%)", 20, 0, 50, 5);
    private final Setting.Bool network = bool("bestellen", "Order in Refined Storage where there is a pattern", true);
    private final Setting.Places favourites = places("favoriten", "Favorites", this::choose);

    /** What each storage network and the backpack held when they were last open, and the machines of the base. */
    private final Stock seen = new Stock();

    /** Reading the recipes of a large pack takes seconds, so nothing of it runs in the game's own thread. */
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "kyrox-plan");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    /** Both only touched by the worker. */
    private Cookbook book;
    private Object bookOf;

    private Supplier<ItemStack> pointed = () -> null;
    /** By kind of recipe. */
    private Map<String, Set<String>> catalysts = Map.of();

    private String wanted, asked, planned, jobItem;
    private Double jobAmount;
    private int run;
    private Order.Plan plan;
    /** What the plan counts on in the base, and the same of the job. */
    private Set<Home.Station> stands = Set.of(), used = Set.of();
    /** The steps to do once the way is done, and where. */
    private List<Order.Step> batch = List.of();
    private Home.Station station;

    enum Phase { IDLE, WALK, HARVEST, GATHER, ORDER, TAKE, FETCH, STATION, MAKE, MACHINE, PEEK, THINK }

    private Phase phase = Phase.IDLE;
    /** The plan at work; the one in the menu may be another one by then. */
    private Order.Plan job;
    private LocalPlayer self;
    private String jobName;
    /** Of the job: what has to be mined, and how many of each item are not stored meanwhile. */
    private final Map<String, Integer> gather = new HashMap<>(), keep = new HashMap<>();
    /** Of the job: what the field has to give. */
    private final Map<String, Integer> reap = new HashMap<>();
    private final Field field = new Field();
    /** Of the job: what monsters have to give. */
    private final Map<String, Integer> prey = new HashMap<>();
    /** Still to come out of the storage network, and what was there before the order; null until it is sent. */
    private final Map<String, Integer> orders = new HashMap<>();
    private Map<String, Integer> before;
    private int arrived, waited;
    /** Items the network could not make; the next plan goes another way. */
    private final Set<String> refused = new HashSet<>();
    /** The same for lack of material. */
    private final Set<String> starved = new HashSet<>();
    private int looked = -1;
    /** In the inventory when the first step began. */
    private Map<String, Integer> ready = Map.of();
    /** What is left of the job's steps. */
    private final java.util.ArrayDeque<Order.Step> todo = new java.util.ArrayDeque<>();
    private static final String INFUSE = "mekanism:metallurgic_infusing";
    /** Machines of the base that take their material by hand. */
    private static final Map<String, Pattern> OPERATED = Map.of(
            SMELT, Pattern.compile("mekanism:(energized_smelter|\\w+_smelting_factory)"),
            "mekanism:enriching", Pattern.compile("mekanism:(enrichment_chamber|\\w+_enriching_factory)"),
            "mekanism:crushing", Pattern.compile("mekanism:(crusher|\\w+_crushing_factory)"),
            INFUSE, Pattern.compile("mekanism:(metallurgic_infuser|\\w+_infusing_factory)"));
    /** The smelter when it did not work; the next plan takes an oven. */
    private final Set<String> idle = new HashSet<>();
    static final String DEAD = "you died";
    /** The server drops what lay in the crafting field before anything here can take it. */
    private static final String AWAY = "you are in another dimension. What was in the crafting field lies on the ground at the old place";
    /** What storage networks held before anything was taken, and which of them were really seen since the start. */
    private final Map<Stores, Map<String, Integer>> shelf = new EnumMap<>(Stores.class);
    private final Set<Stores> sighted = new HashSet<>();
    /** Taken out of any storage, out of chests, and made by the network for this work. */
    private final Map<String, Integer> gone = new HashMap<>(), unpacked = new HashMap<>(), ordered = new HashMap<>();
    /** The part that has to stay has kept something back. */
    private boolean tight;
    /** Ticks without the window of the network, and with an enemy around. */
    private int shut, held;

    /** An order that goes on without the player. @param amount in the network once it is done @param until when it no longer counts, in milliseconds */
    private record Running(int amount, long until) {}

    private static final long ORDERED = 30 * 60_000;
    private static final String GOING = "bestellt";
    private final Map<String, Running> going = new HashMap<>();
    /** Shown once the player is in a world again. */
    private String told;

    public Procure() {
        super(Category.ALLTAG, "beschaffen", "Craft Item", true);
        for (Setting<?> s : List.of(query, hits, wish, amount, favourite, make, missing, taken, steps, favourites)) s.hidden = true;
        hits.none = "Nothing found";
        missing.none = taken.none = steps.none = "–";
        favourites.none = "None yet";
        hits.act = favourites.act = "CHOOSE";
        missing.act = taken.act = steps.act = "";
        hits.own = missing.own = taken.own = steps.own = false;
    }

    /** From JEI, when it is there. @param catalysts read once, as the planner runs beside the game and must not touch JEI */
    public void viewer(Supplier<ItemStack> pointed, Map<String, Set<String>> catalysts) {
        this.pointed = pointed;
        this.catalysts = catalysts;
        planned = null;
    }

    /** Into another world: its storage is another one. */
    public void moved() {
        refused.clear();
        starved.clear();
        idle.clear();
        going.clear();
        Modules.kept(GOING).forEach((id, v) -> {
            String[] s = v.toString().split(" ");
            try {
                going.put(id.toString(), new Running(Integer.parseInt(s[0]), Long.parseLong(s[1])));
            } catch (RuntimeException e) {
                Kyrox.LOG.warn("Not an order: {}", v);
            }
        });
        seen.load(Modules.kept("bestand"));
        // Names of earlier versions, they would count twice.
        seen.keep(place -> !Set.of("Feld", "Maschinen", "Rucksack", "Muster in Refined Storage").contains(place));
        planned = null;
    }

    @Override protected void run(LocalPlayer p) {
        MenuScreen.open(this);
    }

    /** Its key over an item in the recipe view. @return whether there was one */
    public boolean point() {
        ItemStack s;
        try {
            s = pointed.get();
        } catch (RuntimeException | LinkageError e) {
            pointed = () -> null;
            Kyrox.LOG.error("This version of JEI does not fit", e);
            return false;
        }
        if (s == null || s.isEmpty()) return false;
        choose(Recipes.id(s));
        MenuScreen.open(this);
        return true;
    }

    /** @param line an id, alone or behind a name, null for nothing */
    public void choose(String line) {
        wanted = line == null ? null : line.substring(line.lastIndexOf(" · ") < 0 ? 0 : line.lastIndexOf(" · ") + 3);
        query.value = "";
        planned = null;
        wish.value = wanted == null ? "NOTHING YET" : cut(name(wanted).toUpperCase(Locale.GERMAN), 24);
        missing.value = new ArrayList<>();
        taken.value = new ArrayList<>();
        steps.value = new ArrayList<>();
        plan = null;
        if (!running()) make.value = START;
        // Chosen again: the network or a machine may work by now.
        refused.clear();
        starved.clear();
        idle.clear();
        mark();
    }

    // ---- Doing it

    public boolean running() {
        return phase != Phase.IDLE;
    }

    private void press() {
        LocalPlayer p = MC.player;
        if (p == null) return;
        if (running()) {
            cancel(p);
            return;
        }
        String why = obstacle(p);
        if (why != null) {
            make.value = START;
            Modules.message(why);
            return;
        }
        String open = ordered();
        // The player may have ended it there, which nobody tells the client.
        if (open != null && !make.value.equals(AGAIN)) {
            make.value = AGAIN;
            Modules.message(already(open));
        } else if (open == null && !make.value.equals(SURE)) make.value = SURE;
        else begin(p);
    }

    /** @return something of the plan that the network still has to make from before, or null */
    private String ordered() {
        if (plan == null) return null;
        if (going.entrySet().removeIf(e -> System.currentTimeMillis() > e.getValue().until || seen.at(Stores.REFINED.label).getOrDefault(e.getKey(), 0) >= e.getValue().amount)) keep();
        return plan.steps().stream().filter(s -> s.machine().equals(NETWORK) && going.containsKey(s.result())).map(Order.Step::result).findFirst().orElse(null);
    }

    private String already(String open) {
        return name(open) + " is already ordered in Refined Storage. Open the storage when it is done, or press once more to order it anyway";
    }

    /** @return why the plan cannot be carried out, or null */
    private String obstacle(LocalPlayer p) {
        if (failed) return "Turned off after an error, the game has to be restarted";
        for (Module m : List.of(this, Modules.HOME, Modules.RESTOCK)) if (m.broken != null) return m.name + ": " + m.broken;
        if (plan == null) return "Choose an item first";
        boolean peeks = peeks();
        if (!peeks && !plan.machines().isEmpty()) return "Something is still missing";
        if (!peeks) for (String id : plan.missing().keySet()) if (ores(id).isEmpty() && !grows(id) && !hunts(id)) return seen.at(FIELD).containsKey(id) ? NO_FIELD : Prey.DROPS.contains(id) ? name(id) + " is missing. Set a hunting area in this dimension, then Kyrox hunts there" : name(id) + " is missing. Kyrox can neither mine it nor harvest it in your base";
        if (Modules.AFK_MINING.enabled.value) return "Turn off AFK Mining first";
        if (Modules.HOME.running() || Modules.RESTOCK.running()) return "Kyrox is busy right now";
        if (peeks) return near(p);
        Map<String, Integer> ordered = new HashMap<>();
        boolean machines = false;
        for (Order.Step s : plan.steps()) {
            if (s.machine().equals(NETWORK)) {
                ordered.put(s.result(), (int) Math.min(s.made(), 64 * 36));
                continue;
            }
            if (operated(s)) {
                machines = true;
                continue;
            }
            if (!s.machine().equals(Cookbook.HAND) && !s.machine().equals(Cookbook.POCKET) && !s.machine().equals(SMELT)) return "«" + machine(s.machine()) + "» cannot be used by Kyrox yet";
            if (!Modules.RESTOCK.can(p, s)) return "The recipe for " + name(s.result()) + " cannot be made by Kyrox";
        }
        Map<Stores, Map<String, Integer>> from = new EnumMap<>(Stores.class);
        Map<String, Integer> chests = sources(p, plan, from);
        int stacks = ROOM, free = 0;
        for (Map<String, Integer> m : from.values()) stacks += stacks(m);
        stacks += stacks(chests);
        Map<String, Integer> mined = new HashMap<>();
        plan.missing().forEach((id, n) -> mined.put(id, (int) Math.min(n, 64 * 36)));
        stacks += stacks(mined) + stacks(ordered);
        for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).isEmpty()) free++;
        if (free < stacks) return "Too little room: " + stacks + " slots have to be free, there are " + free;
        if (!machines && plan.steps().stream().noneMatch(s -> station(p, s, stands) != null) && chests.isEmpty() && mined.isEmpty() && (ordered.isEmpty() || Stores.REFINED.carried(p))) return null;
        if (!mined.isEmpty() && Modules.AFK_MINING.weak(p) != null) return Modules.AFK_MINING.weak(p);
        if (near(p) != null) return near(p);
        if (!mined.isEmpty() && Modules.HOME.shutIn() != null) return Modules.HOME.shutIn();
        if (mined.keySet().stream().anyMatch(id -> !grows(id)) && !Modules.HOME.active()) return "To mine and hunt, turn on «Return home from mining» on the page Base";
        if (mined.keySet().stream().anyMatch(this::hunts) && noHunting() != null) return noHunting();
        return null;
    }

    /** @return why there is no way to the base, or null */
    private static String near(LocalPlayer p) {
        if (!BaritoneLink.loaded()) return "Baritone is missing, Kyrox needs it to walk";
        String home = Modules.HOME.only() ? "mark two corners of your base first" : Modules.HOME.incomplete();
        if (home != null) return "Base: " + home;
        if (!Modules.HOME.near(p) && Modules.HOME.shutIn() != null) return Modules.HOME.shutIn();
        return p.level().dimension().location().getPath().equals(Modules.HOME.base().dimension()) ? null : "You have to be in the dimension of your base";
    }

    /** Only one look for each order, whatever did not open then. */
    private boolean peeked;

    /** Something is missing, and some chests were never open. */
    private boolean peeks() {
        return !peeked && plan != null && !plan.missing().isEmpty() && !Modules.HOME.only() && Modules.HOME.incomplete() == null
                && (!Modules.HOME.unopened().isEmpty() || seen.at(Stores.REFINED.label).isEmpty() && !Modules.HOME.survey.of(Survey.Kind.NETWORK).isEmpty());
    }

    private boolean operated(Order.Step s) {
        return s.uses().keySet().stream().noneMatch(id -> id.startsWith(Cookbook.CHEMICAL)) && (!s.machine().equals(SMELT) || smelter()) && seen.at(MACHINES).keySet().stream().anyMatch(b -> operates(s.machine(), b));
    }

    /** Without a marked base or after a failure an oven does it. */
    private boolean smelter() {
        return !idle.contains(SMELT) && !Modules.HOME.only() && Modules.HOME.incomplete() == null && seen.at(MACHINES).keySet().stream().anyMatch(b -> operates(SMELT, b));
    }

    /** Whether Kyrox can work with this machine. */
    static boolean operated(String block) {
        return OPERATED.values().stream().anyMatch(p -> p.matcher(block).matches());
    }

    private static boolean operates(String kind, String block) {
        return OPERATED.containsKey(kind) && OPERATED.get(kind).matcher(block).matches();
    }

    private static int stacks(Map<String, Integer> items) {
        return items.entrySet().stream().mapToInt(e -> {
            int most = BuiltInRegistries.ITEM.get(ResourceLocation.parse(e.getKey())).getDefaultMaxStackSize();
            return (e.getValue() + most - 1) / most;
        }).sum();
    }

    /** @param from gets what carried storages give @return what is left for the chest room */
    private Map<String, Integer> sources(LocalPlayer p, Order.Plan plan, Map<Stores, Map<String, Integer>> from) {
        Map<String, Integer> own = own(p), out = new HashMap<>();
        plan.taken().forEach((id, all) -> {
            int rest = (int) (all - own.getOrDefault(id, 0));
            for (Stores s : Stores.values()) {
                int n = s.carried(p) ? Math.min(rest, seen.at(s.label).getOrDefault(id, 0)) : 0;
                if (n <= 0) continue;
                from.computeIfAbsent(s, k -> new HashMap<>()).put(id, n);
                rest -= n;
            }
            if (rest > 0) out.put(id, rest);
        });
        return out;
    }

    private static final String NO_FIELD = "The field is gone or lies in another dimension";

    /** The marks can change at any time. */
    private static boolean reachable(String dimension) {
        Zone z = Modules.HOME.field();
        return z != null && z.dimension().equals(dimension);
    }

    /** A field in another dimension gives nothing now. */
    private Set<String> grown() {
        return MC.level != null && reachable(MC.level.dimension().location().getPath()) ? seen.at(FIELD).keySet() : Set.of();
    }

    private boolean grows(String id) {
        return grown().contains(id);
    }

    /** What can be had from monsters at the marked place. Nether and End are too dangerous for now. */
    private static Set<String> hunted() {
        Zone z = Modules.HOME.hunting();
        return z != null && MC.level != null && MC.level.dimension() != Level.NETHER && MC.level.dimension() != Level.END && z.dimension().equals(MC.level.dimension().location().getPath()) ? Prey.DROPS : Set.of();
    }

    /** Asked before the order and again before the way there, as the marks may have changed. @return why nobody hunts at the marked place, or null */
    private static String noHunting() {
        Zone hunting = Modules.HOME.hunting(), walls = Modules.HOME.walls(), plants = Modules.HOME.field();
        if (hunting == null) return "The hunting area is no longer set";
        if (hunted().isEmpty()) return "The hunting area lies in another dimension";
        // No shelter can be built in the base, and a fight tramples the field.
        return walls != null && hunting.overlaps(walls) || plants != null && hunting.overlaps(plants.grow(0, 1, 1)) ? "The hunting area lies in the base, set it outside" : null;
    }

    private boolean hunts(String id) {
        return !grows(id) && hunted().contains(id);
    }

    /** The blocks an item can be mined from here, by the common tags; empty when there are none. */
    private static List<String> ores(String id) {
        if (id.equals("minecraft:cobblestone")) return List.of("minecraft:stone");
        // Nether and End are too dangerous for now.
        if (MC.level.dimension() == Level.NETHER || MC.level.dimension() == Level.END) return List.of();
        List<String> out = new ArrayList<>();
        for (String kind : id.equals("minecraft:coal") ? List.of("coal") : BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDefaultInstance().getTags()
                .filter(t -> t.location().getNamespace().equals("c")).map(t -> t.location().getPath()).filter(t -> t.matches("(raw_materials|gems)/.+|dusts/redstone")).map(t -> t.substring(t.indexOf('/') + 1)).toList())
            for (var b : BuiltInRegistries.BLOCK.getTagOrEmpty(tag("ores/" + kind))) if (!b.is(tag("ores_in_ground/netherrack"))) out.add(b.getRegisteredName());
        // Ores of other mods may drop their own kind of the material.
        String own = id.substring(0, id.indexOf(':') + 1);
        return out.stream().anyMatch(b -> b.startsWith(own)) ? out.stream().filter(b -> b.startsWith(own)).toList() : out;
    }

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", path));
    }

    /** How many of an item the work still needs in the inventory. */
    int needed(String id) {
        return !running() ? 0 : phase == Phase.WALK || phase == Phase.HARVEST || phase == Phase.GATHER ? keep.getOrDefault(id, 0) : 64 * 36;
    }

    private void begin(LocalPlayer p) {
        self = p;
        job = plan;
        used = stands;
        jobItem = wanted;
        jobAmount = amount.value;
        jobName = amount.asInt() + " " + name(wanted);
        make.value = STOP;
        doing = lines(p, job);
        if (peeks()) {
            Kyrox.LOG.info("Making {}: first a look into {} chests", jobName, Modules.HOME.unopened().size());
            Modules.message("Looking into " + Modules.HOME.unopened().size() + " chests that were never open");
            MC.setScreen(null);
            orders.clear();
            reap.clear();
            owned = own(p);
            before = null;
            Modules.RESTOCK.fresh();
            Modules.HOME.fresh();
            field.fresh();
            peeked = true;
            phase = Phase.PEEK;
            Modules.HOME.peek(p);
            return;
        }
        MC.setScreen(null);
        gather.clear();
        reap.clear();
        prey.clear();
        field.fresh();
        keep.clear();
        orders.clear();
        owned = own(p);
        before = null;
        Modules.RESTOCK.fresh();
        Modules.HOME.fresh();
        shelf.clear();
        for (Stores s : List.of(Stores.REFINED, Stores.APPLIED)) shelf.put(s, seen.at(s.label));
        sighted.clear();
        gone.clear();
        unpacked.clear();
        tight = false;
        Map<String, Long> taken = new TreeMap<>(job.taken());
        for (Order.Step s : job.steps()) if (s.machine().equals(NETWORK)) {
            orders.merge(s.result(), (int) s.made(), Integer::sum);
            taken.merge(s.result(), s.made(), Long::sum);
        }
        ordered.clear();
        ordered.putAll(orders);
        job = new Order.Plan(taken, job.steps().stream().filter(s -> !s.machine().equals(NETWORK)).toList(), job.missing(), job.machines());
        Modules.message("Craft Item: " + jobName);
        if (job.missing().isEmpty()) {
            fetch(p);
            return;
        }
        Map<String, Integer> own = own(p);
        Map<String, Long> all = new TreeMap<>(job.taken());
        job.missing().forEach((id, n) -> {
            all.merge(id, n, Long::sum);
            (grows(id) ? reap : hunts(id) ? prey : gather).put(id, (int) (own.getOrDefault(id, 0) + n));
        });
        all.forEach((id, n) -> keep.put(id, (int) Math.max(n, Math.max(gather.getOrDefault(id, 0), Math.max(prey.getOrDefault(id, 0), reap.getOrDefault(id, 0))))));
        // Once it is mined it is there like everything else.
        job = new Order.Plan(all, job.steps(), Map.of(), job.machines());
        Kyrox.LOG.info("Making {}: mining {}, harvesting {}, hunting {}", jobName, gather, reap, prey);
        phase = Phase.WALK;
        Modules.AFK_MINING.protect(p);
        Modules.HOME.out(p);
    }

    /** An order comes first when the network is at hand, else on the way through the chest room. */
    private void fetch(LocalPlayer p) {
        if (orders.isEmpty() || !Stores.REFINED.carried(p)) {
            collect(p);
            return;
        }
        phase = Phase.ORDER;
        waited = shut = held = 0;
    }

    /** A storage network shows what it really holds; only the first look counts, before anything is taken. */
    void sight(Stores s, Map<String, Integer> there) {
        if (s != Stores.BACKPACK && sighted.add(s)) shelf.put(s, there);
    }

    /** @return how many of n may leave the storage, so that the chosen part of what is really there stays */
    int allow(String id, int n) {
        int there = Modules.HOME.chests().getOrDefault(id, 0) + unpacked.getOrDefault(id, 0);
        for (Map<String, Integer> m : shelf.values()) there += m.getOrDefault(id, 0);
        // What is ordered counts only once the order is out, or a chest on the way would give its part as well.
        int may = Math.max(0, Order.usable(there, rest.asInt()) + (before == null ? 0 : ordered.getOrDefault(id, 0)) - gone.getOrDefault(id, 0));
        if (may < n) tight = true;
        return Math.min(n, may);
    }

    void took(String id, int n, boolean chest) {
        gone.merge(id, n, Integer::sum);
        if (chest) unpacked.merge(id, n, Integer::sum);
    }

    /** With the window of the network open. @return whether it still has to stay open */
    boolean ordering(LocalPlayer p) {
        if (orders.isEmpty()) return false;
        Map<String, Integer> there = Stores.REFINED.read(p);
        if (before == null) {
            before = there;
            sight(Stores.REFINED, there);
            arrived = waited = 0;
            // The pattern may be gone since the last visit.
            Set<String> known = Stores.patterns(p).keySet();
            orders.keySet().stream().filter(id -> !known.contains(id)).forEach(refused::add);
            orders.keySet().retainAll(known);
            ordered.keySet().retainAll(known);
            if (orders.isEmpty()) return false;
            Kyrox.LOG.info("Ordering {} in Refined Storage", orders);
            orders.forEach(Stores::order);
            later();
            return true;
        }
        int now = orders.keySet().stream().mapToInt(id -> there.getOrDefault(id, 0) - before.getOrDefault(id, 0)).sum();
        if (now != arrived) waited = 0;
        arrived = now;
        int open = orders.size();
        orders.entrySet().removeIf(e -> {
            boolean made = there.getOrDefault(e.getKey(), 0) - before.getOrDefault(e.getKey(), 0) >= e.getValue();
            if (made) going.remove(e.getKey());
            return made;
        });
        List<String> lacking = orders.keySet().stream().filter(id -> Boolean.FALSE.equals(Stores.begun(id))).toList();
        for (String id : lacking) {
            Kyrox.LOG.info("Refined Storage has refused {}", id);
            refused.add(id);
            starved.add(id);
            ordered.put(id, 0);
            orders.remove(id);
            going.remove(id);
        }
        if (orders.size() < open) keep();
        // Once begun it comes, and a machine may need its time.
        if (!orders.isEmpty() && ++waited > (orders.keySet().stream().allMatch(id -> Boolean.TRUE.equals(Stores.begun(id))) ? BEGUN : PATIENCE)) {
            Kyrox.LOG.info("Refined Storage did not make {}", orders);
            refused.addAll(orders.keySet());
            later();
            orders.keySet().forEach(id -> ordered.put(id, Math.max(0, there.getOrDefault(id, 0) - before.getOrDefault(id, 0))));
            orders.clear();
        }
        return !orders.isEmpty();
    }

    private void order(LocalPlayer p) {
        if (!Restock.quiet(p)) {
            if (Stores.REFINED.isOpen(p)) p.closeContainer();
            shut = 0;
            if (++held > Restock.TOO_LONG) end("enemies nearby for too long");
            return;
        }
        held = 0;
        if (!Stores.REFINED.isOpen(p)) {
            if (++shut > ANSWER) end(before == null ? "Refined Storage does not open" : "Refined Storage does not open any more");
            else if (p.containerMenu == p.inventoryMenu && shut % 20 == 5) Stores.REFINED.open(p);
            return;
        }
        shut = 0;
        // The content comes a moment after the window.
        if (before == null && Stores.REFINED.read(p).isEmpty() && waited++ < ANSWER) return;
        if (ordering(p)) return;
        look(p);
        p.closeContainer();
        collect(p);
    }

    private void collect(LocalPlayer p) {
        Map<Stores, Map<String, Integer>> from = new EnumMap<>(Stores.class);
        Map<String, Integer> chests = sources(p, job, from);
        Kyrox.LOG.info("Making {}: {} from carried storages, {} from chests, {} steps", jobName, from, chests, job.steps().size());
        phase = Phase.TAKE;
        Modules.RESTOCK.order(p, from, List.of(), Map.of());
    }

    private void cancel(LocalPlayer p) {
        if (phase == Phase.GATHER) {
            Modules.AFK_MINING.enabled.value = false;
            end("cancelled");
        } else if (phase == Phase.ORDER) {
            p.closeContainer();
            end("cancelled");
        } else if (walking()) {
            Modules.HOME.stop(p);
            BaritoneLink.stop();
            end("cancelled");
        } else Modules.RESTOCK.cancel(p);
    }

    /** On the way with Baritone in or around the base. */
    private boolean walking() {
        return phase == Phase.FETCH || phase == Phase.WALK || phase == Phase.HARVEST || phase == Phase.MACHINE || phase == Phase.STATION || phase == Phase.PEEK;
    }

    /** What the finished steps have left behind when the work ends early. */
    private String halfway() {
        Map<String, Integer> now = MC.player == null || job == null ? Map.of() : own(MC.player);
        List<String> out = job == null ? List.of() : job.steps().stream().map(Order.Step::result).distinct().filter(id -> now.getOrDefault(id, 0) > owned.getOrDefault(id, 0))
                .map(id -> now.get(id) - owned.getOrDefault(id, 0) + " " + name(id)).toList();
        return out.isEmpty() ? "" : " Already made of it: " + String.join(", ", out) + ".";
    }

    /** Ends the work whatever it is doing. @param p null when the world is gone */
    public void abort(LocalPlayer p, String why) {
        if (!running()) return;
        if (phase == Phase.GATHER) Modules.AFK_MINING.enabled.value = false;
        phase = Phase.IDLE;
        make.value = START;
        Modules.HOME.stop(p);
        Modules.RESTOCK.quit(p);
        if (BaritoneLink.loaded()) BaritoneLink.stop();
        if (p != null && p.containerMenu != p.inventoryMenu) p.closeContainer();
        end(why);
    }

    /** The network may still make what was ordered, so it is not ordered again soon, not even after a new start. */
    private void later() {
        orders.forEach((id, n) -> going.put(id, new Running(before.getOrDefault(id, 0) + n, System.currentTimeMillis() + ORDERED)));
        keep();
    }

    private void keep() {
        var out = new java.util.Properties();
        going.forEach((id, r) -> out.setProperty(id, r.amount + " " + r.until));
        Modules.keep(GOING, out);
    }

    private void end(String trouble) {
        peeked = false;
        phase = Phase.IDLE;
        field.stop(MC.player);
        make.value = START;
        planned = null;
        String text = trouble == null ? jobName + " in your inventory." : "Craft Item ended: " + trouble + ".";
        if (trouble != null && !trouble.equals(DEAD)) text += (trouble.equals(AWAY) || Modules.RESTOCK.elsewhere() || !Modules.HOME.left().isEmpty() ? "" : " The material is in your inventory.") + halfway();
        if (trouble != null && BaseGuard.leftOut()) text += " One area was left out, the server lets nobody mine there.";
        text += Modules.RESTOCK.left() + Modules.HOME.left() + (reap.isEmpty() ? "" : field.left());
        if (before != null && !orders.isEmpty()) {
            text += " Refined Storage goes on making: " + String.join(", ", orders.entrySet().stream().map(e -> e.getValue() + " " + name(e.getKey())).toList()) + ".";
            later();
        }
        orders.clear();
        before = null;
        Kyrox.LOG.info("Making {}: {}", jobName, trouble == null ? "done" : text);
        if (MC.player == null) told = text;
        else Modules.message(text);
    }

    private void act(LocalPlayer p) {
        // Another player object: dead and back already, or in another dimension. Mining sees it by itself and tells the phone.
        if ((!p.isAlive() || p != self) && !(phase == Phase.GATHER && Modules.AFK_MINING.enabled.value)) {
            String why = !p.isAlive() || self.getHealth() <= 0 || self.level().dimension() == p.level().dimension() ? DEAD : AWAY;
            if (walking()) {
                Modules.HOME.stop(p);
                BaritoneLink.stop();
            } else Modules.RESTOCK.quit(p);
            end(why);
            return;
        }
        if (phase == Phase.ORDER) {
            order(p);
            return;
        }
        if (phase == Phase.THINK) {
            // With what the chests have shown, and for what was ordered: another item may be chosen in the menu by now.
            if (!jobItem.equals(wanted) || !jobAmount.equals(amount.value)) {
                choose(jobItem);
                amount.value = jobAmount;
            }
            if (planned == null) {
                plan = null;
                replan(p);
            }
            if (plan == null && ++waited < PATIENCE) return;
            phase = Phase.IDLE;
            String why = plan == null ? "no plan" : obstacle(p);
            if (why != null) end(why);
            else begin(p);
            return;
        }
        if (phase == Phase.GATHER) {
            String over = Modules.AFK_MINING.gathered();
            if (over == null) return;
            Map<String, Integer> own = own(p);
            Map<String, Integer> done = prey.isEmpty() ? gather : prey;
            if (Modules.AFK_MINING.enabled.value || !done.entrySet().stream().allMatch(e -> own.getOrDefault(e.getKey(), 0) >= e.getValue())) {
                end(over);
                return;
            }
            // Not before it has really ended, or it would not notice that it is switched on again.
            if (Modules.AFK_MINING.active()) return;
            done.clear();
            if (gather.isEmpty()) fetch(p);
            else gather(p);
            return;
        }
        if (Modules.AFK_MINING.enabled.value && walking()) {
            cancel(p);
            return;
        }
        if (walking()) {
            boolean busy = Modules.AUTO_FIGHT.defending() || Modules.SHELTER.running() || Hands.using() || p.hurtTime > 0;
            switch (phase == Phase.HARVEST ? field.step(p, busy) : Modules.HOME.step(p, busy)) {
                case GOING -> {}
                case FAILED -> {
                    if (phase == Phase.MACHINE && Modules.HOME.open() != null && Modules.HOME.open().machine().equals(SMELT)) idle.add(SMELT);
                    String why = phase == Phase.HARVEST ? field.problem() : Modules.HOME.problem();
                    Modules.HOME.stop(p);
                    BaritoneLink.stop();
                    end(why);
                }
                case DONE -> {
                    if (phase == Phase.PEEK) {
                        phase = Phase.THINK;
                        planned = null;
                        waited = 0;
                    } else if (phase == Phase.FETCH) make(p);
                    else if (phase == Phase.MACHINE) proceed(p);
                    else if (phase == Phase.STATION) craft(p);
                    else if (phase == Phase.WALK && !reap.isEmpty()) {
                        if (!reachable(p.level().dimension().location().getPath())) {
                            abort(p, NO_FIELD);
                            return;
                        }
                        phase = Phase.HARVEST;
                        field.start(p, reap, Modules.HOME.field(), Modules.HOME.survey.of(Survey.Kind.FIELD).stream().map(Survey.Found::at).toList());
                    } else if (gather.isEmpty() && prey.isEmpty()) {
                        field.stop(p);
                        BaritoneLink.stop();
                        fetch(p);
                    } else {
                        if (phase == Phase.HARVEST) field.stop(p);
                        gather(p);
                    }
                }
            }
            return;
        }
        if (Modules.RESTOCK.running()) {
            Modules.RESTOCK.work(p);
            return;
        }
        String trouble = Modules.RESTOCK.trouble();
        Modules.RESTOCK.done();
        if (trouble != null) {
            end(trouble);
            return;
        }
        if (phase == Phase.MAKE) {
            proceed(p);
            return;
        }
        Map<String, Integer> own = own(p), rest = new HashMap<>();
        job.taken().forEach((id, n) -> {
            if (n > own.getOrDefault(id, 0)) rest.put(id, (int) (n - own.getOrDefault(id, 0)));
        });
        if (rest.isEmpty()) {
            make(p);
            return;
        }
        phase = Phase.FETCH;
        Modules.HOME.fetch(p, rest);
    }

    /** From monsters first, then out of the ground; AFK mining looks after the player in both. */
    private void gather(LocalPlayer p) {
        if (!prey.isEmpty() && noHunting() != null) {
            abort(p, noHunting());
            return;
        }
        if (Modules.AFK_MINING.weak(p) != null) {
            abort(p, Modules.AFK_MINING.weak(p));
            return;
        }
        phase = Phase.GATHER;
        if (!prey.isEmpty()) Modules.AFK_MINING.hunt(Map.copyOf(prey), new Prey(Modules.HOME.post(), Modules.HOME.hunting()));
        else Modules.AFK_MINING.gather(Map.copyOf(gather), gather.keySet().stream().collect(java.util.stream.Collectors.toMap(id -> id, Procure::ores)));
    }

    private void make(LocalPlayer p) {
        Map<String, Integer> own = own(p);
        List<String> lacking = job.taken().entrySet().stream().filter(e -> own.getOrDefault(e.getKey(), 0) < e.getValue()).map(e -> e.getValue() - own.getOrDefault(e.getKey(), 0) + " " + name(e.getKey())).toList();
        if (!lacking.isEmpty() && p.getInventory().getFreeSlot() < 0) {
            end("The inventory is full");
            return;
        }
        if (!lacking.isEmpty()) {
            end((job.taken().keySet().stream().anyMatch(starved::contains) ? "Refined Storage refused the order, mostly because ingredients are missing; open: " : job.taken().keySet().stream().anyMatch(refused::contains) ? "Refined Storage did not make everything, missing: " : Modules.HOME.dark() ? "the Refined Storage grid is off, check power and cables; missing: " : Modules.HOME.shut() != null ? "the chest at " + Modules.HOME.shut() + " does not open (claimed land or blocked); missing: " : "the storage is now short of ") + String.join(" and ", lacking.subList(0, Math.min(3, lacking.size()))) + (tight && starved.isEmpty() ? ", the reserve stays there" : "")
                    + (job.taken().keySet().stream().anyMatch(id -> refused.contains(id) && going.containsKey(id)) ? ". The order may still be open in Refined Storage, cancel it in the Autocrafting Monitor" : ""));
            return;
        }
        todo.clear();
        todo.addAll(job.steps());
        ready = own;
        proceed(p);
    }

    /** What of the base a step is done at; null for the inventory, and for a table or oven of the own. */
    private static Home.Station station(LocalPlayer p, Order.Step s, Set<Home.Station> there) {
        Home.Station out = s.machine().equals(Cookbook.HAND) && !own(p).containsKey(STICK) ? Home.Station.BENCH : s.machine().equals(SMELT) ? Home.Station.OVEN : null;
        return out != null && there.contains(out) ? out : null;
    }

    /** The next steps that are done at the same place: at the machines, at a table or oven of the base, or by hand. */
    private void proceed(LocalPlayer p) {
        if (todo.isEmpty()) {
            end(null);
            return;
        }
        boolean machine = operated(todo.peek());
        batch = new ArrayList<>();
        station = null;
        while (!todo.isEmpty() && operated(todo.peek()) == machine) {
            Order.Step next = todo.peek();
            Home.Station at = machine ? null : station(p, next, used);
            boolean pocket = next.machine().equals(Cookbook.POCKET);
            if (!batch.isEmpty() && !pocket && at != station && !(station == null && batch.stream().allMatch(s -> s.machine().equals(Cookbook.POCKET)))) break;
            if (at != null) station = at;
            batch.add(todo.poll());
        }
        if (machine) {
            phase = Phase.MACHINE;
            Modules.HOME.operate(p, batch, Procure::operates);
            return;
        }
        Zone.Spot here = new Zone.Spot(p.getBlockX(), p.getBlockY(), p.getBlockZ(), p.level().dimension().location().getPath());
        Zone base = Modules.HOME.base(), plants = Modules.HOME.field();
        // An own table or oven is never put down in the base or between the plants, so that is done at the start point.
        boolean puts = batch.stream().anyMatch(s -> s.machine().equals(SMELT) || s.machine().equals(Cookbook.HAND) && !own(p).containsKey(STICK));
        boolean inside = base != null && Modules.HOME.incomplete() == null && (base.contains(here) || plants != null && plants.grow(3, 3, 3).contains(here));
        phase = Phase.STATION;
        if (station != null) Modules.HOME.visit(p, station);
        else if (puts && inside) Modules.HOME.out(p);
        else craft(p);
    }

    private void craft(LocalPlayer p) {
        phase = Phase.MAKE;
        // What earlier steps have used up of it no longer counts as planned.
        Map<String, Integer> own = own(p);
        Map<String, Long> planned = new HashMap<>(job.taken());
        planned.replaceAll((id, n) -> n - Math.max(0, ready.getOrDefault(id, 0) - own.getOrDefault(id, 0)));
        Modules.RESTOCK.order(p, Map.of(), batch, planned, station, station == null ? null : Modules.HOME.station());
    }

    /** Plain items in the inventory. */
    static Map<String, Integer> own(LocalPlayer p) {
        Map<String, Integer> out = new HashMap<>();
        // Worn armour and what is in the other hand stay there.
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!s.isEmpty() && s.getComponentsPatch().isEmpty()) out.merge(Recipes.id(s), s.getCount(), Integer::sum);
        }
        return out;
    }

    // ---- The plan

    private void favour() {
        if (wanted == null) return;
        String line = line(wanted);
        if (!favourites.value.remove(line)) favourites.add(line);
        mark();
        Modules.save();
    }

    private void mark() {
        favourite.value = wanted != null && favourites.value.contains(line(wanted)) ? "REMOVE" : "ADD";
    }

    private static String line(String id) {
        return name(id) + " · " + id;
    }

    private static String cut(String s, int most) {
        return s.length() > most ? s.substring(0, most - 1) + "…" : s;
    }

    /** Lists are stored with commas between the entries. */
    static String name(String id) {
        if (id.startsWith(Cookbook.CHEMICAL)) return words(id) + " (chemical)";
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDescription().getString().replace(',', ' ');
    }

    private static String words(String id) {
        StringBuilder out = new StringBuilder();
        for (String w : id.substring(id.lastIndexOf(':') + 1).split("[_/]")) if (!w.isEmpty()) out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return out.toString();
    }

    /** Every tick, whether it is switched on or not. */
    public void step(LocalPlayer p) {
        if (told != null && MC.screen == null) {
            Modules.message(told);
            told = null;
        }
        if (p.containerMenu != p.inventoryMenu && p.tickCount % 10 == 0) look(p);
        if (running()) act(p);
        if (!(MC.screen instanceof MenuScreen) || p.tickCount % 5 != 0) return;
        if (!query.value.equals(asked)) search();
        if (wanted == null) return;
        replan(p);
    }

    private void replan(LocalPlayer p) {
        if (p.tickCount % 40 == 0 || planned == null) machines(p);
        Map<String, Integer> have = have(p);
        String now = wanted + " " + amount.asInt() + " " + have.hashCode() + " " + seen.at(MACHINES).keySet() + " " + grown() + " " + hunted() + " " + (network.value ? seen.at(PATTERNS).size() : 0) + " " + refused + " " + idle + " " + there(p);
        if (now.equals(planned)) return;
        planned = now;
        plan(p, have);
    }

    private void search() {
        asked = query.value;
        String q = asked.trim().toLowerCase(Locale.ROOT);
        hits.value = new ArrayList<>();
        if (q.length() < 2) return;
        record Hit(String line, int length) {}
        List<Hit> all = new ArrayList<>();
        for (Item i : BuiltInRegistries.ITEM) {
            String id = BuiltInRegistries.ITEM.getKey(i).toString(), name = i.getDescription().getString();
            if (name.toLowerCase(Locale.ROOT).contains(q) || id.contains(q)) all.add(new Hit(line(id), name.length()));
        }
        // The shortest name fits best: "Iron Ingot" before everything made of it.
        all.stream().sorted(Comparator.comparingInt(Hit::length)).limit(SHOWN).forEach(h -> hits.value.add(h.line));
    }

    /** Notes what an open storage holds, no matter who opened it. */
    private void look(LocalPlayer p) {
        for (Stores s : Stores.values()) if (s.isOpen(p)) {
            Map<String, Integer> items = s.read(p);
            // The list of patterns comes with the window and does not change.
            if (s == Stores.REFINED && looked != p.containerMenu.containerId) {
                looked = p.containerMenu.containerId;
                seen.put(PATTERNS, Stores.patterns(p));
                Modules.keep("bestand", seen.save());
            }
            if (items.equals(seen.at(s.label))) return;
            seen.put(s.label, items);
            Modules.keep("bestand", seen.save());
            return;
        }
        if (MC.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) Modules.HOME.look(p, h.getBlockPos());
    }

    /** Plain items in the inventory when the work began. */
    private Map<String, Integer> owned = Map.of();

    /** The plain things that may be used up. Enchanted, named and filled ones are never counted. */
    private Map<String, Integer> have(LocalPlayer p) {
        Map<String, Integer> out = new TreeMap<>(own(p)), storage = Modules.HOME.chests();
        if (Stores.BACKPACK.carried(p)) seen.at(Stores.BACKPACK.label).forEach((id, n) -> out.merge(id, n, Integer::sum));
        for (Stores s : List.of(Stores.REFINED, Stores.APPLIED)) seen.at(s.label).forEach((id, n) -> storage.merge(id, n, Integer::sum));
        storage.forEach((id, n) -> {
            int use = Order.usable(n, rest.asInt());
            if (use > 0) out.merge(id, use, Integer::sum);
        });
        return out;
    }

    private void field(LocalPlayer p) {
        Zone base = Modules.HOME.walls();
        if (base != null && !Modules.HOME.survey.complete()) return;
        Map<String, Integer> out = new HashMap<>();
        for (Survey.Found f : Modules.HOME.survey.of(Survey.Kind.FIELD)) Field.gives(f.block()).forEach(id -> out.merge(id, 1, Integer::sum));
        if (out.keySet().equals(seen.at(FIELD).keySet())) return;
        seen.put(FIELD, out);
        Modules.keep("bestand", seen.save());
    }

    /** Machines in the base, or around the player when none is marked. */
    private void machines(LocalPlayer p) {
        field(p);
        Zone base = Modules.HOME.walls();
        BlockPos a = p.blockPosition().offset(-NEAR, -NEAR, -NEAR), b = p.blockPosition().offset(NEAR, NEAR, NEAR);
        Map<String, Integer> out = new HashMap<>();
        if (base != null) {
            // What was noted last counts until the base was seen.
            if (!Modules.HOME.survey.complete()) return;
            for (Survey.Found f : Modules.HOME.survey.of(Survey.Kind.MACHINES)) out.merge(BuiltInRegistries.BLOCK.getKey(f.block()).toString(), 1, Integer::sum);
        } else for (int x = a.getX() >> 4; x <= b.getX() >> 4; x++) for (int z = a.getZ() >> 4; z <= b.getZ() >> 4; z++) {
            // Too far away to see all of it: what was noted last still counts.
            if (!p.level().hasChunk(x, z)) return;
            for (BlockEntity e : p.level().getChunk(x, z).getBlockEntities().values()) {
                BlockPos at = e.getBlockPos();
                if (at.getX() < a.getX() || at.getY() < a.getY() || at.getZ() < a.getZ() || at.getX() > b.getX() || at.getY() > b.getY() || at.getZ() > b.getZ()) continue;
                out.merge(BuiltInRegistries.BLOCK.getKey(e.getBlockState().getBlock()).toString(), 1, Integer::sum);
            }
        }
        for (Home.Station what : Home.Station.values()) if (!Modules.HOME.stations(p, what).isEmpty()) out.put(what.name(), 1);
        if (out.equals(seen.at(MACHINES))) return;
        seen.put(MACHINES, out);
        Modules.keep("bestand", seen.save());
    }

    /** Machines that JEI does not have to tell. */
    private static final Map<String, Pattern> KNOWN = Map.of(
            "minecraft:smelting", Pattern.compile("(?!.*blast).*furnace|mekanism:(energized_smelter|\\w+_smelting_factory)"),
            "mekanism:enriching", Pattern.compile("mekanism:(enrichment_chamber|\\w+_enriching_factory)"),
            "mekanism:crushing", Pattern.compile("mekanism:(crusher|\\w+_crushing_factory)"),
            "mekanism:metallurgic_infusing", Pattern.compile("mekanism:(metallurgic_infuser|\\w+_infusing_factory)"));
    private static final Map<String, String> NAMES = Map.of(NETWORK, "order in Refined Storage", Cookbook.HAND, "Crafting Table", Cookbook.POCKET, "Inventory", Cookbook.INSIDE, "in the machine", "minecraft:smelting", "Furnace", "minecraft:blasting", "Blast Furnace",
            "minecraft:stonecutting", "Stonecutter", "mekanism:enriching", "Enrichment Chamber", "mekanism:crushing", "Crusher", "mekanism:metallurgic_infusing", "Metallurgic Infuser");

    private static String machine(String kind) {
        return NAMES.getOrDefault(kind, words(kind));
    }

    /** What of the base can be worked at from here. */
    private Set<Home.Station> there(LocalPlayer p) {
        if (!BaritoneLink.loaded() || !Modules.HOME.near(p)) return Set.of();
        return java.util.Arrays.stream(Home.Station.values()).filter(w -> seen.at(MACHINES).containsKey(w.name())).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private void plan(LocalPlayer p, Map<String, Integer> have) {
        Set<Home.Station> there = there(p);
        int number = ++run, n = amount.asInt();
        String target = wanted;
        var manager = p.level().getRecipeManager();
        var all = manager.getRecipes();
        var access = p.registryAccess();
        Set<String> standing = Set.copyOf(seen.at(MACHINES).keySet()), grown = Set.copyOf(grown()), hunted = hunted();
        Map<String, Boolean> ready = new HashMap<>();
        Map<String, Set<String>> known = catalysts;
        List<Order.Recipe> whole = new ArrayList<>();
        Set<String> patterns = network.value ? new HashSet<>(seen.at(PATTERNS).keySet()) : Set.of();
        if (!patterns.isEmpty()) patterns.removeAll(refused);
        boolean smelter = smelter();
        CompletableFuture.supplyAsync(() -> {
            long start = System.nanoTime();
            if (book == null || bookOf != all) {
                book = new Cookbook(all, access);
                bookOf = all;
            }
            // An oven is brought along or made, so smelting is always possible.
            Order planner = new Order(id -> id.equals(ALL) ? whole : patterns.contains(id) ? List.of(new Order.Recipe(id, 1, NETWORK, List.of())) : book.of(id), kind -> ready.computeIfAbsent(kind, k -> k.equals(NETWORK) || k.equals(Cookbook.HAND) || k.equals(Cookbook.POCKET) || k.equals(Cookbook.INSIDE) || k.equals(SMELT)
                    || standing.stream().anyMatch(b -> KNOWN.containsKey(k) && KNOWN.get(k).matcher(b).matches()) || known.getOrDefault(k, Set.of()).stream().anyMatch(standing::contains)), id -> id.equals(ALL) ? 0 : grown.contains(id) || hunted.contains(id) ? HARVEST : Cookbook.natural(id));
            Order.Plan out = planner.plan(target, n, have);
            // A table, an oven and its coal belong to it too; making them can need more of them.
            for (int i = 0; i < 3; i++) {
                List<Order.Input> extra = tools(out, have, smelter, there);
                if (extra.isEmpty()) break;
                extra.add(new Order.Input(List.of(target), n));
                whole.clear();
                whole.add(new Order.Recipe(ALL, 1, Cookbook.INSIDE, extra));
                Order.Plan more = planner.plan(ALL, 1, have);
                List<Order.Step> steps = more.steps().stream().filter(s -> !s.result().equals(ALL)).toList();
                boolean same = steps.equals(out.steps());
                out = new Order.Plan(more.taken(), steps, more.missing(), more.machines());
                if (same) break;
            }
            out = new Order.Plan(out.taken(), Order.toolsFirst(out.steps(), List.of(Craft.TABLE, Craft.FURNACE)), out.missing(), out.machines());
            out = new Order.Plan(out.taken(), Order.infuse(out.steps(), INFUSE, Cookbook.INSIDE), out.missing(), out.machines());
            Kyrox.LOG.info("Plan for {} {}: {} steps, missing {}, machines {}, {} ms", n, target, out.steps().size(), out.missing(), out.machines(), (System.nanoTime() - start) / 1_000_000);
            return out;
        }, WORKER).whenCompleteAsync((out, e) -> {
            if (number != run || !target.equals(wanted)) return;
            if (e != null) {
                Kyrox.LOG.error("No plan for {}", target, e);
                missing.value = new ArrayList<>(List.of("The plan failed, see log"));
            } else {
                stands = there;
                show(out);
            }
        }, MC);
    }

    /** What the steps need besides their material. */
    private static List<Order.Input> tools(Order.Plan p, Map<String, Integer> have, boolean smelter, Set<Home.Station> there) {
        List<Order.Input> out = new ArrayList<>();
        if (p.steps().stream().anyMatch(s -> s.machine().equals(Cookbook.HAND)) && !there.contains(Home.Station.BENCH)) out.add(new Order.Input(List.of(have.containsKey(STICK) ? STICK : Craft.TABLE), 1));
        // One piece of coal smelts eight items.
        int coal = smelter ? 0 : p.steps().stream().filter(s -> s.machine().equals(SMELT)).mapToInt(s -> (int) ((s.made() + 7) / 8)).sum();
        if (coal > 0) {
            if (!there.contains(Home.Station.OVEN)) out.add(new Order.Input(List.of(Craft.FURNACE), 1));
            out.add(new Order.Input(have.getOrDefault(CHARCOAL, 0) >= coal ? List.of(COAL, CHARCOAL) : List.of(COAL), coal));
        }
        return out;
    }

    private void show(Order.Plan p) {
        plan = p;
        if (!running()) make.value = START;
        List<String> lacking = new ArrayList<>();
        p.machines().forEach(m -> lacking.add("Machine: " + machine(m)));
        p.missing().forEach((id, n) -> lacking.add(n + " " + name(id) + (grows(id) ? " · is harvested" : hunts(id) ? " · is hunted" : ores(id).isEmpty() ? "" : " · is mined")));
        missing.value = shortened(lacking);
        List<String> from = new ArrayList<>();
        p.taken().forEach((id, n) -> from.add(n + " " + name(id)));
        taken.value = shortened(from);
        List<String> how = new ArrayList<>();
        for (Order.Step s : p.steps()) how.add((how.size() + 1) + ". " + s.made() + " " + name(s.result()) + " · " + machine(s.machine()));
        steps.value = shortened(how);
    }

    private static List<String> shortened(List<String> all) {
        if (all.size() <= LINES) return all;
        List<String> out = new ArrayList<>(all.subList(0, LINES));
        out.add("and " + (all.size() - LINES) + " more");
        return out;
    }

    // ---- For the page of the menu

    /** One sentence of what will be done. @param at the phases it belongs to @param step number of the step to make, -1 for the others */
    public record Line(String text, Set<?> at, int step) {}

    /** The sentences of the running work; those of the menu may be for another item by then. */
    private List<Line> doing = List.of();

    public String wanted() {
        return wanted;
    }

    public Setting.Num amount() {
        return amount;
    }

    public Setting.Text query() {
        return query;
    }

    /** Ids of the items that fit the search. */
    public List<String> hits() {
        return hits.value.stream().map(l -> l.substring(l.lastIndexOf(" · ") + 3)).toList();
    }

    public List<String> favourites() {
        return favourites.value.stream().map(l -> l.substring(l.lastIndexOf(" · ") + 3)).toList();
    }

    public void favoured() {
        favour();
    }

    /** Starts at once what the page shows, or stops it. */
    public void toggle() {
        // What is still being made there asks once more.
        if (!running() && ordered() == null) make.value = SURE;
        press();
    }

    /** @return a hint that this was ordered before and may still come, or null */
    public String twice() {
        String open = running() ? null : ordered();
        return open == null ? null : already(open);
    }

    public boolean again() {
        return make.value.equals(AGAIN);
    }

    /** @return what keeps the shown plan from starting, null when nothing does or there is no plan yet */
    public String trouble() {
        return MC.player == null || running() || plan == null ? null : obstacle(MC.player);
    }

    /** What is missing and has to be mined, hunted or harvested, or cannot be had at all. */
    public List<String> lacking() {
        return plan == null ? List.of() : plan.missing().entrySet().stream().map(e -> e.getValue() + " " + name(e.getKey())).toList();
    }

    public boolean planning() {
        return wanted != null && plan == null;
    }

    public String working() {
        return running() ? jobName : null;
    }

    public List<Line> lines() {
        return running() ? doing : plan == null || MC.player == null ? List.of() : lines(MC.player, plan);
    }

    /** Whether this sentence is done right now. */
    public boolean now(Line l) {
        if (!running() || !l.at.contains(phase)) return false;
        return l.step < 0 || job != null && l.step == job.steps().size() - todo.size() - Math.max(1, phase == Phase.MAKE ? Modules.RESTOCK.open() : phase == Phase.MACHINE ? Modules.HOME.steps() : batch.size());
    }

    private static String list(Map<String, Integer> items) {
        List<String> all = items.entrySet().stream().map(e -> e.getValue() + " " + name(e.getKey())).toList();
        return all.size() < 2 ? String.join("", all) : String.join(", ", all.subList(0, all.size() - 1)) + " and " + all.get(all.size() - 1);
    }

    private List<Line> lines(LocalPlayer p, Order.Plan plan) {
        List<Line> out = new ArrayList<>();
        Set<Phase> chests = Set.of(Phase.PEEK, Phase.THINK), ground = Set.of(Phase.WALK, Phase.GATHER), fields = Set.of(Phase.HARVEST), taking = Set.of(Phase.TAKE, Phase.FETCH), making = Set.of(Phase.STATION, Phase.MAKE, Phase.MACHINE);
        boolean peeks = peeks();
        if (peeks) {
            int n = Modules.HOME.unopened().size();
            out.add(new Line(n == 0 ? "Look into Refined Storage first" : "Look into " + n + (n == 1 ? " chest" : " chests") + " never opened before", chests, -1));
        }
        Map<String, Integer> mine = new TreeMap<>(), hunt = new TreeMap<>(), reap = new TreeMap<>();
        plan.missing().forEach((id, n) -> {
            if (grows(id)) reap.put(id, n.intValue());
            else if (hunts(id)) hunt.put(id, n.intValue());
            else if (!ores(id).isEmpty()) mine.put(id, n.intValue());
        });
        if (!reap.isEmpty()) out.add(new Line((peeks ? "If still missing: harvest " : "Harvest ") + list(reap) + " in your field and replant", fields, -1));
        if (!hunt.isEmpty()) out.add(new Line((peeks ? "If still missing: hunt for " : "Hunt for ") + list(hunt) + " in the hunting area", ground, -1));
        if (!mine.isEmpty()) out.add(new Line((peeks ? "If still missing: mine " : "Mine ") + list(mine) + " outside your base", ground, -1));
        Map<String, Integer> ordered = new TreeMap<>();
        for (Order.Step s : plan.steps()) if (s.machine().equals(NETWORK)) ordered.merge(s.result(), (int) s.made(), Integer::sum);
        if (!ordered.isEmpty()) out.add(new Line("Order " + list(ordered) + " in Refined Storage", Set.of(Phase.ORDER, Phase.FETCH), -1));
        Map<Stores, Map<String, Integer>> from = new EnumMap<>(Stores.class);
        Map<String, Integer> rest = sources(p, plan, from), network = new TreeMap<>(), boxes = new TreeMap<>();
        from.forEach((s, items) -> {
            if (s == Stores.REFINED) network.putAll(items);
            else out.add(new Line("Take " + list(items) + " out of " + s.label, taking, -1));
        });
        rest.forEach((id, n) -> {
            int there = Math.min(n, Order.usable(seen.at(Stores.REFINED.label).getOrDefault(id, 0), this.rest.asInt()));
            if (there > 0) network.merge(id, there, Integer::sum);
            if (n > there) boxes.put(id, n - there);
        });
        if (!network.isEmpty()) out.add(new Line("Take " + list(network) + " from Refined Storage", taking, -1));
        if (!boxes.isEmpty()) out.add(new Line("Take " + list(boxes) + " from your chests", taking, -1));
        int i = 0;
        for (Order.Step s : plan.steps()) {
            if (s.machine().equals(NETWORK)) continue;
            out.add(new Line(sentence(p, s), making, i++));
        }
        return out;
    }

    private String sentence(LocalPlayer p, Order.Step s) {
        String what = s.made() + " " + name(s.result());
        if (s.machine().equals(Cookbook.POCKET)) return "Craft " + what + " in your inventory";
        if (s.machine().equals(Cookbook.HAND)) {
            if (own(p).containsKey(STICK)) return "Craft " + what + " with your Crafting on a Stick";
            if (!stands.contains(Home.Station.BENCH)) return "Craft " + what + " at a Crafting Table put down outside";
            return "Craft " + what + (Modules.HOME.survey.of(Survey.Kind.NETWORK).stream().anyMatch(f -> Home.grid(f.block().defaultBlockState())) ? " in the Crafting Grid" : " at the Crafting Table");
        }
        if (s.machine().equals(SMELT) && !operated(s)) return "Smelt " + what + (stands.contains(Home.Station.OVEN) ? " in the Furnace" : " in a Furnace put down outside");
        return "Make " + what + " in the " + Modules.HOME.survey.of(Survey.Kind.MACHINES).stream().filter(f -> operates(s.machine(), BuiltInRegistries.BLOCK.getKey(f.block()).toString())).map(f -> f.block().getName().getString()).findFirst().orElse(machine(s.machine()));
    }

    /** The last plan, null while there is none. */
    public Order.Plan last() {
        return plan;
    }
}
