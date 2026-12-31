package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Cookbook;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.MenuScreen;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.Stores;
import com.sxwxbxr.kyrox.core.Order;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.Stock;
import com.sxwxbxr.kyrox.core.Zone;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Shows how to get an item: what is there, what is missing, which steps. Only a plan, nothing is taken or made. */
public final class Procure extends Module {
    private static final int SHOWN = 8, LINES = 40;
    /** Without a marked base machines count this far away. */
    private static final int NEAR = 24;
    private static final String MACHINES = "Maschinen";

    private final Setting.Text query = text("suche", "Item suchen", "");
    private final Setting.Places hits = places("treffer", "Treffer", this::choose);
    private final Setting.Press wish = press("wunsch", "Gewählt (Klick entfernt es)", "NOCH NICHTS", () -> choose(null));
    private final Setting.Num amount = num("menge", "Menge", 1, 1, 256, 1);
    private final Setting.Press favourite = press("favorit", "Favorit", "MERKEN", this::favour);
    private final Setting.Places missing = places("fehlt", "Fehlt", l -> {});
    private final Setting.Places taken = places("nimmt", "Aus dem Bestand", l -> {});
    private final Setting.Places steps = places("schritte", "Schritte", l -> {});
    private final Setting.Num rest = num("rest", "Im Lager übrig lassen (%)", 20, 0, 50, 5);
    private final Setting.Places favourites = places("favoriten", "Favoriten", this::choose);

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

    private String wanted, asked, planned;
    private int run;
    private Order.Plan plan;

    public Procure() {
        super(Category.ALLTAG, "beschaffen", "Item Beschaffen", true);
        hits.none = "Nichts gefunden";
        missing.none = taken.none = steps.none = "–";
        favourites.none = "Noch keine";
        hits.act = favourites.act = "WÄHLEN";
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
        seen.load(Modules.kept("bestand"));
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
        wish.value = wanted == null ? "NOCH NICHTS" : cut(name(wanted).toUpperCase(Locale.GERMAN), 24);
        missing.value = new ArrayList<>();
        taken.value = new ArrayList<>();
        steps.value = new ArrayList<>();
        plan = null;
        mark();
    }

    private void favour() {
        if (wanted == null) return;
        String line = line(wanted);
        if (!favourites.value.remove(line)) favourites.add(line);
        mark();
        Modules.save();
    }

    private void mark() {
        favourite.value = wanted != null && favourites.value.contains(line(wanted)) ? "ENTFERNEN" : "MERKEN";
    }

    private static String line(String id) {
        return name(id) + " · " + id;
    }

    private static String cut(String s, int most) {
        return s.length() > most ? s.substring(0, most - 1) + "…" : s;
    }

    /** Lists are stored with commas between the entries. */
    private static String name(String id) {
        if (id.startsWith(Cookbook.CHEMICAL)) return words(id) + " (Chemikalie)";
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDescription().getString().replace(',', ' ');
    }

    private static String words(String id) {
        StringBuilder out = new StringBuilder();
        for (String w : id.substring(id.lastIndexOf(':') + 1).split("[_/]")) if (!w.isEmpty()) out.append(out.isEmpty() ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        return out.toString();
    }

    /** Every tick, whether it is switched on or not. */
    public void step(LocalPlayer p) {
        if (p.containerMenu != p.inventoryMenu && p.tickCount % 10 == 0) look(p);
        if (!(MC.screen instanceof MenuScreen) || p.tickCount % 5 != 0) return;
        if (!query.value.equals(asked)) search();
        if (wanted == null) return;
        if (p.tickCount % 40 == 0 || planned == null) machines(p);
        Map<String, Integer> have = have(p);
        String now = wanted + " " + amount.asInt() + " " + have.hashCode() + " " + seen.at(MACHINES).keySet();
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
            if (items.equals(seen.at(s.label))) return;
            seen.put(s.label, items);
            Modules.keep("bestand", seen.save());
            return;
        }
        if (MC.hitResult instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) Modules.HOME.look(p, h.getBlockPos());
    }

    /** The plain things that may be used up. Enchanted, named and filled ones are never counted. */
    private Map<String, Integer> have(LocalPlayer p) {
        Map<String, Integer> out = new TreeMap<>(), storage = Modules.HOME.chests();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            // Worn armour and what is in the other hand stay there.
            if (i < 36 && !s.isEmpty() && s.getComponentsPatch().isEmpty()) out.merge(Recipes.id(s), s.getCount(), Integer::sum);
        }
        if (Stores.BACKPACK.carried(p)) seen.at(Stores.BACKPACK.label).forEach((id, n) -> out.merge(id, n, Integer::sum));
        for (Stores s : List.of(Stores.REFINED, Stores.APPLIED)) seen.at(s.label).forEach((id, n) -> storage.merge(id, n, Integer::sum));
        storage.forEach((id, n) -> {
            int use = Order.usable(n, rest.asInt());
            if (use > 0) out.merge(id, use, Integer::sum);
        });
        return out;
    }

    /** Machines in the base, or around the player when none is marked. */
    private void machines(LocalPlayer p) {
        Zone base = Modules.HOME.base();
        if (base != null && !base.dimension().equals(p.level().dimension().location().getPath())) return;
        BlockPos a = base == null ? p.blockPosition().offset(-NEAR, -NEAR, -NEAR) : new BlockPos(base.x1(), base.y1(), base.z1());
        BlockPos b = base == null ? p.blockPosition().offset(NEAR, NEAR, NEAR) : new BlockPos(base.x2(), base.y2(), base.z2());
        Map<String, Integer> out = new HashMap<>();
        for (int x = a.getX() >> 4; x <= b.getX() >> 4; x++) for (int z = a.getZ() >> 4; z <= b.getZ() >> 4; z++) {
            // Too far away to see all of it: what was noted last still counts.
            if (!p.level().hasChunk(x, z)) return;
            for (BlockEntity e : p.level().getChunk(x, z).getBlockEntities().values()) {
                BlockPos at = e.getBlockPos();
                if (at.getX() < a.getX() || at.getY() < a.getY() || at.getZ() < a.getZ() || at.getX() > b.getX() || at.getY() > b.getY() || at.getZ() > b.getZ()) continue;
                out.merge(BuiltInRegistries.BLOCK.getKey(e.getBlockState().getBlock()).toString(), 1, Integer::sum);
            }
        }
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
    private static final Map<String, String> NAMES = Map.of(Cookbook.HAND, "Werkbank", Cookbook.INSIDE, "in der Maschine", "minecraft:smelting", "Ofen", "minecraft:blasting", "Schmelzofen",
            "minecraft:stonecutting", "Steinsäge", "mekanism:enriching", "Enrichment Chamber", "mekanism:crushing", "Crusher", "mekanism:metallurgic_infusing", "Metallurgic Infuser");

    private static String machine(String kind) {
        return NAMES.getOrDefault(kind, words(kind));
    }

    private void plan(LocalPlayer p, Map<String, Integer> have) {
        int number = ++run, n = amount.asInt();
        String target = wanted;
        var manager = p.level().getRecipeManager();
        var all = manager.getRecipes();
        var access = p.registryAccess();
        Set<String> standing = Set.copyOf(seen.at(MACHINES).keySet());
        Map<String, Boolean> ready = new HashMap<>();
        Map<String, Set<String>> known = catalysts;
        CompletableFuture.supplyAsync(() -> {
            long start = System.nanoTime();
            if (book == null || bookOf != all) {
                book = new Cookbook(all, access);
                bookOf = all;
            }
            Order.Plan out = new Order(book::of, kind -> ready.computeIfAbsent(kind, k -> k.equals(Cookbook.HAND) || k.equals(Cookbook.INSIDE)
                    || standing.stream().anyMatch(b -> KNOWN.containsKey(k) && KNOWN.get(k).matcher(b).matches()) || known.getOrDefault(k, Set.of()).stream().anyMatch(standing::contains)), Cookbook::natural).plan(target, n, have);
            Kyrox.LOG.info("Plan for {} {}: {} steps, missing {}, machines {}, {} ms", n, target, out.steps().size(), out.missing(), out.machines(), (System.nanoTime() - start) / 1_000_000);
            return out;
        }, WORKER).whenCompleteAsync((out, e) -> {
            if (number != run || !target.equals(wanted)) return;
            if (e != null) {
                Kyrox.LOG.error("No plan for {}", target, e);
                missing.value = new ArrayList<>(List.of("Der Plan ist gescheitert · siehe Log"));
            } else show(out);
        }, MC);
    }

    private void show(Order.Plan p) {
        plan = p;
        List<String> lacking = new ArrayList<>();
        p.machines().forEach(m -> lacking.add("Maschine · " + machine(m)));
        p.missing().forEach((id, n) -> lacking.add(n + " " + name(id)));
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
        out.add("und " + (all.size() - LINES) + " weitere");
        return out;
    }

    /** The last plan, null while there is none. */
    public Order.Plan last() {
        return plan;
    }
}
