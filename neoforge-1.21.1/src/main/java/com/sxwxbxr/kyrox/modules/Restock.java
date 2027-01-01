package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.Stores;
import com.sxwxbxr.kyrox.Use;
import com.sxwxbxr.kyrox.core.Afk;
import com.sxwxbxr.kyrox.core.Craft;
import com.sxwxbxr.kyrox.core.Order;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Crafts a chosen tool again before the old one breaks. Plans anew after every step, so an interruption loses nothing. */
public final class Restock extends Module {
    private enum Phase { IDLE, READ, TAKE, PLAN, PLACE, OPEN, FILL, RESULT, BURN, EMPTY, PACK, COLLECT }

    private static final String STICK = "crafting_on_a_stick:crafting_table", BLAST = "minecraft:blast_furnace";
    /** Ticks: the server has answered, a refused block is gone again, a window has its content, quiet after a fight, walking back. */
    private static final int ANSWER = 60, CONFIRMED = 10, CONTENT = 10, CALM = 40, WALK = 200;
    /** Ticks until the next try when only the place is wrong. */
    private static final int SOON = 60;
    /** Ticks until the next try when material is missing, and until it gives up during a long fight. */
    static final int RETRY = 1200, TOO_LONG = 2400;
    private static final int LARGEST_BATCH = 16;

    private final Setting.Ids tools = ids("werkzeuge", "Diese Werkzeuge nachcraften", false, "minecraft:iron_pickaxe", "minecraft:iron_sword");
    private final Setting.Num threshold = num("schwelle", "Neu craften ab so vielen Nutzungen übrig", 30, 11, 200, 1);
    private final Setting.Num steps = num("stufen", "Zwischenschritte zurück (0: nur fertiges Material)", 2, 0, 5, 1);
    private final Setting.Bool smelt = bool("schmelzen", "Rohmaterial schmelzen", true);
    private final Setting.Bool makeOven = bool("ofen", "Fehlenden Ofen craften", true);
    private final Setting.Num reserve = num("reserve", "So viel von jedem Material übrig lassen", 0, 0, 64, 1);
    private final Map<Stores, Setting.Bool> stores = new EnumMap<>(Stores.class);

    private final Setting.Bool search = bool("suchen", "Im AFK-Mining fehlende Kohle und Erze suchen", true);
    private final Setting.Num early = num("suchstart", "Suche beginnen ab so vielen Nutzungen übrig", 100, 40, 500, 10);

    /** What can be looked for, and the blocks it comes from. */
    private static final Map<String, List<String>> ORES = new LinkedHashMap<>();
    static {
        ORES.put("minecraft:coal", List.of("minecraft:coal_ore", "minecraft:deepslate_coal_ore"));
        ORES.put("minecraft:raw_iron", List.of("minecraft:iron_ore", "minecraft:deepslate_iron_ore"));
        ORES.put("minecraft:diamond", List.of("minecraft:diamond_ore", "minecraft:deepslate_diamond_ore"));
        ORES.put("minecraft:raw_gold", List.of("minecraft:gold_ore", "minecraft:deepslate_gold_ore"));
        ORES.put("minecraft:raw_copper", List.of("minecraft:copper_ore", "minecraft:deepslate_copper_ore"));
    }
    /** Uses that stay for the way back into a shelter, and for the way to an ore. */
    private static final int LAST_USES = 15, WAY = 10;
    /** Ticks and blocks for one search, and ticks until the next after one without success. */
    private static final int SEARCH = 4800, FAR = 96, REST = 6000;
    /** Wood that is kept for handles as long as coal can be looked for. */
    private static final int WOOD = 4;
    /** Items in the inventory at which the search ends, or null. */
    private Map<String, Integer> goal;
    private int searched, rest, wait;
    /** Only a look whether the material will do, the tool is still good. */
    private boolean ahead;
    private net.minecraft.world.phys.Vec3 from;

    private Phase phase = Phase.IDLE;
    private int age, calm, halted, walked;
    private String target;
    private Craft.Step step;
    private Craft.Plan plan;
    private int batch, place, before, burn;
    /** The oven holds material of ours. */
    private boolean loaded;
    private BlockPos table, oven;
    /** They belong to the base: nothing is packed up. */
    private boolean lent;
    /** Results already taken out of a Crafting Grid. */
    private int taken;
    private String ovenItem;

    /** What stays in the inventory of each item, fixed at the start: later the same items are own products. */
    private final Map<String, Integer> floor = new HashMap<>();
    private final Set<String> worn = new HashSet<>(), refused = new HashSet<>(), packed = new HashSet<>();
    private final Map<String, Integer> retry = new HashMap<>();
    private Map<String, Integer> needed = Map.of();
    private final ArrayDeque<Stores> queue = new ArrayDeque<>();
    private final Map<Stores, Map<String, Integer>> content = new EnumMap<>(Stores.class);
    private final Map<Stores, Map<String, Integer>> takes = new EnumMap<>(Stores.class);
    private String taking;
    private int opened;

    /** Steps of the order that are not done, the current one too. */
    int open() {
        return order == null ? 0 : order.size() + (now == null ? 0 : 1);
    }

    /** The steps still to do for Procure, null while this makes tools. */
    private ArrayDeque<Order.Step> order;
    private Order.Step now;
    /** Of the current step's item in the inventory once it is done. */
    private int enough;
    /** Why the order came to nothing, null when it is done. */
    private String trouble;
    private static final String USED = "the furnace or Crafting Grid is in use", REFUSED = "the block was refused", NO_PLACE = "no place for a block";
    /** What of ours still stands in the world, and whether material is in it. */
    private String left = "";
    private boolean elsewhere;
    private static final String HALTED = "unterbrochen", CANCELLED = "abgebrochen";

    public Restock() {
        super(Category.ALLTAG, "nachschub", "Tool Supply");
        for (Stores s : Stores.values()) stores.put(s, bool(s.name().toLowerCase(java.util.Locale.ROOT), "Take material from " + s.label, true));
    }

    public boolean running() {
        return phase != Phase.IDLE;
    }

    // ---- Work for Procure, also while this function is switched off

    /** @param from what to take out of carried storages first @param planned what the steps may use up */
    void order(LocalPlayer p, Map<Stores, Map<String, Integer>> from, List<Order.Step> steps, Map<String, Long> planned) {
        order(p, from, steps, planned, null, null);
    }

    /** @param what what stands at that place of the base to work at; it stays there */
    void order(LocalPlayer p, Map<Stores, Map<String, Integer>> from, List<Order.Step> steps, Map<String, Long> planned, Home.Station what, BlockPos at) {
        lent = what != null;
        table = what == Home.Station.BENCH ? at : null;
        oven = what == Home.Station.OVEN ? at : null;
        ovenItem = Craft.FURNACE;
        order = new ArrayDeque<>(steps);
        now = null;
        target = null;
        trouble = HALTED;
        walked = opened = calm = halted = 0;
        taking = null;
        floor.clear();
        // Of coal only what was planned.
        if (!steps.isEmpty()) count(p).forEach((id, n) -> {
            if (coal(id)) floor.put(id, (int) Math.max(0, n - planned.getOrDefault(id, 0L)));
        });
        packed.clear();
        refused.clear();
        takes.clear();
        takes.putAll(from);
        queue.clear();
        queue.addAll(from.keySet());
        Recipes.refresh(p);
        go(Phase.TAKE);
    }

    void work(LocalPlayer p) {
        step(p);
    }

    String trouble() {
        return trouble;
    }

    /** What still stands around after the last order, empty when nothing does. */
    String left() {
        return left;
    }

    /** Material of the last order is not in the inventory. */
    boolean elsewhere() {
        return elsewhere;
    }

    /** Before new work, so that nothing of the last one is told again. */
    void fresh() {
        left = "";
        elsewhere = false;
    }

    /** Drops the order at once; the player may be gone. */
    void quit(LocalPlayer p) {
        if (order == null) return;
        boolean busy = running();
        report();
        done();
        if (busy && p != null) close(p);
    }

    /** Stops the order; what stands around is still packed up. */
    void cancel(LocalPlayer p) {
        if (order == null || !running() || phase == Phase.PACK || phase == Phase.COLLECT) return;
        order.clear();
        now = null;
        trouble = CANCELLED;
        close(p);
        // An oven at work is emptied first.
        if (loaded) go(Phase.OPEN);
        else finish();
    }

    void done() {
        order = null;
        now = null;
        trouble = null;
        forget();
    }

    /** @return whether this can carry out a step with what the step names */
    boolean can(LocalPlayer p, Order.Step s) {
        Map<String, Integer> have = new HashMap<>();
        s.uses().forEach((id, n) -> have.put(id, (int) Math.min(n, 64 * 36)));
        List.of(Craft.TABLE, Craft.FURNACE, "minecraft:coal").forEach(id -> have.merge(id, 1, Integer::sum));
        have.remove(s.result());
        Recipes.refresh(p);
        return byHand(p).plan(s.result(), have) != null;
    }

    /** Asked by mixin.MinecraftMixin like the shelter. */
    public boolean digging() {
        return phase == Phase.PACK && halted == 0;
    }

    /** Begins at once instead of within the next second. @return whether it is at work */
    boolean now(LocalPlayer p) {
        if (active() && !running()) start(p);
        return running();
    }

    boolean fetching() {
        return goal != null && active();
    }

    List<String> ores() {
        return goal.keySet().stream().flatMap(i -> ORES.get(i).stream()).collect(java.util.stream.Collectors.toList());
    }

    /** Back to the usual work; what is there has to do. */
    void giveUp() {
        Kyrox.LOG.info("Search for {} without success", goal);
        Modules.message("Suche erfolglos: " + names());
        goal = null;
        rest = REST;
        retry.clear();
    }

    private String names() {
        return goal.keySet().stream().map(Restock::label).collect(java.util.stream.Collectors.joining(", "));
    }

    private boolean searchable() {
        return search.value && rest <= 0 && Modules.AFK_MINING.active() && Modules.AFK_MINING.mining();
    }

    /** Uses left on the best tool of this kind. */
    private int best(LocalPlayer p, String id) {
        int out = 0;
        for (int i = 0; i < 36; i++) if (Recipes.id(p.getInventory().getItem(i)).equals(id)) out = Math.max(out, left(p.getInventory().getItem(i)));
        return out;
    }

    /** @param have all material there is, also in backpacks */
    private boolean seek(LocalPlayer p, Map<String, Integer> have) {
        if (!searchable()) return false;
        Map<String, Integer> all = planner(p).missing(target, have, new java.util.ArrayList<>(ORES.keySet())), own = count(p);
        if (all == null || all.isEmpty()) return false;
        int blocks = 0;
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : all.entrySet()) {
            int more = e.getValue() - have.getOrDefault(e.getKey(), 0);
            blocks += more;
            out.put(e.getKey(), own.getOrDefault(e.getKey(), 0) + more);
        }
        if (best(p, target) < LAST_USES + WAY + blocks) return false;
        goal = out;
        searched = 0;
        from = p.position();
        Kyrox.LOG.info("Searching for {} with {} uses left", goal, best(p, target));
        Modules.message("Suche für " + label(target) + ": " + names());
        finish();
        return true;
    }

    private void fetch(LocalPlayer p) {
        Map<String, Integer> have = count(p);
        if (!Modules.AFK_MINING.active() || !Modules.AFK_MINING.mining()) goal = null;
        else if (goal.entrySet().stream().allMatch(e -> have.getOrDefault(e.getKey(), 0) >= e.getValue())) {
            Kyrox.LOG.info("Found {}", goal);
            goal = null;
            retry.clear();
            look(p);
        } else if (++searched > SEARCH || p.position().distanceTo(from) > FAR || best(p, target) <= LAST_USES) giveUp();
    }

    /** How many of this item one replacement of every chosen tool takes; neither stored nor thrown away. */
    int needed(ItemStack s) {
        if (s.isEmpty()) return 0;
        String id = Recipes.id(s);
        int job = Modules.PROCURE.needed(id);
        if (!active() || job > 0) return job;
        return tools.value.contains(id) ? 64 * 36 : Math.max(needed.getOrDefault(id, 0), goal == null ? 0 : goal.getOrDefault(id, 0));
    }

    @Override protected void onEnable(LocalPlayer p) {
        if (order != null) return;
        worn.clear();
        retry.clear();
        refused.clear();
        needed = Map.of();
        forget();
    }

    @Override protected void onDisable(LocalPlayer p) {
        if (order != null) return;
        if (p != null && running()) close(p);
        if (p != null) report();
        forget();
    }

    private void forget() {
        goal = null;
        rest = wait = 0;
        phase = Phase.IDLE;
        table = oven = null;
        loaded = lent = false;
        halted = 0;
        packed.clear();
    }

    private void report() {
        String text = lent ? oven != null && loaded ? " There is still material in the furnace at " + oven.toShortString() + "." : "" : (table == null ? "" : " Die Werkbank steht noch bei " + table.toShortString() + ".")
                + (oven == null ? "" : (loaded ? " Der Ofen mit Material steht noch bei " : " Der Ofen steht noch bei ") + oven.toShortString() + ".");
        if (order == null) {
            if (!text.isEmpty()) Modules.message(text.trim());
            return;
        }
        if (!left.contains(text)) left += text;
        elsewhere |= oven != null && loaded;
    }

    private void go(Phase to) {
        phase = to;
        age = 0;
    }

    // ---- When

    private int left(ItemStack s) {
        return s.getMaxDamage() - s.getDamageValue();
    }

    private boolean usable(ItemStack s) {
        // A quarter at most, or a tool that lasts only for a few blocks would never count as good.
        return !s.isDamageableItem() || left(s) > Math.min(threshold.asInt(), s.getMaxDamage() / 4);
    }

    private static int slot(LocalPlayer p, String id, java.util.function.Predicate<ItemStack> also) {
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!s.isEmpty() && Recipes.id(s).equals(id) && also.test(s)) return i;
        }
        return -1;
    }

    private static boolean plain(ItemStack s) {
        return !s.isEmpty() && s.getComponentsPatch().isEmpty();
    }

    private static int free(LocalPlayer p) {
        int n = 0;
        for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).isEmpty()) n++;
        return n;
    }

    static boolean quiet(LocalPlayer p) {
        return !Modules.AUTO_FIGHT.defending() && !Modules.SHELTER.running() && !Hands.using() && p.hurtTime == 0 && !Modules.AUTO_FIGHT.threatened(p);
    }

    @Override protected void tick(LocalPlayer p) {
        if (order == null) step(p);
    }

    private void step(LocalPlayer p) {
        if (!p.isAlive()) {
            trouble = Procure.DEAD;
            report();
            forget();
            return;
        }
        for (String id : tools.value) {
            if (slot(p, id, this::usable) >= 0) worn.remove(id);
            else if (slot(p, id, s -> true) >= 0) worn.add(id);
        }
        worn.retainAll(tools.value);
        retry.replaceAll((k, v) -> v - 1);
        retry.values().removeIf(v -> v <= 0);
        if (rest > 0) rest--;
        if (wait > 0) wait--;
        if (!running()) {
            if (goal != null) {
                fetch(p);
                return;
            }
            if (p.tickCount % 200 == 0) look(p);
            if (p.tickCount % 20 == 0) start(p);
            return;
        }
        if (!quiet(p)) {
            if (halted++ == 0) halt(p);
            calm = CALM;
            if (halted > TOO_LONG) {
                report();
                retry.put(target, RETRY);
                forget();
            }
            return;
        }
        if (calm > 0 && --calm > 0) return;
        halted = 0;
        age++;
        switch (phase) {
            case READ -> read(p);
            case TAKE -> take(p);
            case PLAN -> next(p);
            case PLACE -> place(p);
            case OPEN -> open(p);
            case FILL -> fill(p);
            case RESULT -> result(p);
            case BURN -> {
                // The window is closed meanwhile, so eating and looking around still work.
                if (age > burn) go(Phase.OPEN);
            }
            case EMPTY -> empty(p);
            case PACK -> pack(p);
            case COLLECT -> collect(p);
            case IDLE -> {}
        }
    }

    /** What has to stay in the inventory. */
    private void look(LocalPlayer p) {
        Map<String, Integer> out = new HashMap<>();
        Recipes.refresh(p);
        for (String id : tools.value) {
            Craft.Plan made = planner(p).plan(id, minus(count(p), id));
            if (made != null) made.required(id).forEach((k, v) -> out.merge(k, v, Integer::sum));
        }
        needed = out;
    }

    private static Map<String, Integer> minus(Map<String, Integer> all, String id) {
        all.remove(id);
        return all;
    }

    private void start(LocalPlayer p) {
        String id = tools.value.stream().filter(t -> worn.contains(t) && !retry.containsKey(t)).findFirst().orElse(null);
        boolean look = id == null && wait <= 0 && searchable();
        if (look) id = tools.value.stream().filter(t -> !retry.containsKey(t) && best(p, t) > 0 && best(p, t) <= early.value).findFirst().orElse(null);
        if (id == null || MC.screen != null || !Hands.inventoryFree(p) || !p.onGround() || p.isInWater() || p.isInLava() || Modules.AFK_MINING.storing() || !quiet(p)) return;
        if (free(p) < 2) {
            retry.put(id, RETRY / 4);
            Modules.message("Kein Platz zum Nachcraften, zwei Plätze müssen frei sein");
            return;
        }
        target = id;
        ahead = look;
        if (ahead) wait = RETRY;
        walked = 0;
        content.clear();
        takes.clear();
        floor.clear();
        packed.clear();
        Recipes.refresh(p);
        Map<String, Integer> have = count(p);
        have.forEach((item, n) -> floor.put(item, n - spendable(p, item, n)));
        if (planner(p).plan(id, stock(p)) != null) {
            if (ahead) return;
            Kyrox.LOG.info("Making a new {} from the inventory", id);
            go(Phase.PLAN);
            return;
        }
        queue.clear();
        for (Stores s : Stores.values()) if (stores.get(s).value && s.carried(p)) queue.add(s);
        if (queue.isEmpty()) missing(p, stock(p));
        else {
            Kyrox.LOG.info("Looking for material for {} in {}", id, queue);
            opened = 0;
            go(Phase.READ);
        }
    }

    private void missing(LocalPlayer p, Map<String, Integer> have) {
        if (seek(p, have)) return;
        if (ahead) {
            finish();
            return;
        }
        Kyrox.LOG.info("No material for {}", target);
        Modules.message("Material für " + label(target) + " reicht nicht");
        retry.put(target, RETRY);
        finish();
    }

    private void fail(LocalPlayer p, String why) {
        Kyrox.LOG.info("Making {} failed: {}", target, why);
        if (order != null) {
            trouble = free(p) == 0 ? "Das Inventar ist voll" : why.equals(USED) ? "the furnace or Crafting Grid in the base is in use" : why.equals(REFUSED) ? "der Server lässt hier keinen Block setzen (fremdes Gebiet?)" : why.equals(NO_PLACE) ? "hier ist kein Platz für Werkbank oder Ofen" : target == null ? "Material war nicht zu bekommen" : label(target) + " konnte nicht hergestellt werden";
            order.clear();
        } else {
            Modules.message(label(target) + " konnte nicht gecraftet werden");
            retry.put(target, RETRY);
        }
        close(p);
        finish();
    }

    private void finish() {
        walked = 0;
        if (lent) {
            if (loaded) report();
            table = oven = null;
            loaded = false;
        }
        go(table != null || oven != null ? Phase.PACK : Phase.IDLE);
    }

    private static String label(String id) {
        return item(id).getDefaultInstance().getHoverName().getString();
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    // ---- What

    /** Plain items in the inventory. */
    private static Map<String, Integer> count(LocalPlayer p) {
        Map<String, Integer> out = new HashMap<>();
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (plain(s)) out.merge(Recipes.id(s), s.getCount(), Integer::sum);
        }
        return out;
    }

    private static boolean device(String id) {
        return id.equals(STICK) || id.equals(Craft.TABLE) || id.equals(Craft.FURNACE) || id.equals(BLAST);
    }

    /** How many of n may be used up. */
    private int spendable(LocalPlayer p, String id, int n) {
        if (device(id)) return n;
        int out = Math.max(0, n - reserve.asInt());
        // shortcut: each kind of block may use all that is above the shelter's need, matters only for a furnace of mixed stones.
        if ((Modules.AFK_MINING.active() || Modules.AUTO_FIGHT.active()) && item(id) instanceof BlockItem b && Modules.SHELTER.allowed(b.getBlock()))
            out = Math.min(out, Math.max(0, Modules.SHELTER.stock(p) - Afk.BUNKER_BLOCKS - 3));
        return out;
    }

    /** What the next step may use, with the table and oven already standing. */
    private Map<String, Integer> stock(LocalPlayer p) {
        Map<String, Integer> have = count(p);
        have.replaceAll((id, n) -> Math.max(0, n - floor.getOrDefault(id, 0)));
        // Only counted as good when it is not the worn one, which is never plain.
        if (table != null) have.merge(Craft.TABLE, 1, Integer::sum);
        if (oven != null) have.merge(ovenItem, 1, Integer::sum);
        return have;
    }

    private static Map<String, Craft.Kind> ovens() {
        Map<String, Craft.Kind> ovens = new LinkedHashMap<>();
        ovens.put(BLAST, Craft.Kind.BLAST);
        ovens.put(Craft.FURNACE, Craft.Kind.SMELT);
        return ovens;
    }

    private static Map<String, Integer> fuels() {
        Map<String, Integer> fuels = new LinkedHashMap<>();
        for (Item i : BuiltInRegistries.ITEM) {
            ItemStack s = i.getDefaultInstance();
            // No chests, tools or buckets into the fire.
            int burns = s.getBurnTime(RecipeType.SMELTING);
            if (burns > 0 && (s.is(ItemTags.COALS) || s.is(ItemTags.LOGS_THAT_BURN) || s.is(ItemTags.PLANKS))) fuels.put(Recipes.id(s), burns);
        }
        return fuels;
    }

    private Craft planner(LocalPlayer p) {
        return new Craft(id -> Recipes.of(p, id).stream().filter(r -> !refused.contains(r.id())).toList(),
                new Craft.Rules(steps.asInt(), smelt.value, makeOven.value, List.of(STICK, Craft.TABLE), ovens(), fuels(), searchable() ? WOOD : 0));
    }

    /** Takes the next step of the order when the last one is done. @return false at the end */
    private boolean advance(LocalPlayer p) {
        while (now == null || p.getInventory().countItem(item(target)) >= enough) {
            now = order.poll();
            if (now == null) return false;
            target = now.result();
            enough = p.getInventory().countItem(item(target)) + (int) now.made();
        }
        return true;
    }

    private static boolean coal(String id) {
        return item(id).getDefaultInstance().is(ItemTags.COALS);
    }

    /** Only what the step names, a table, an oven and the planned coal; everything else stays. */
    private Map<String, Integer> material(LocalPlayer p) {
        Map<String, Integer> have = stock(p);
        have.keySet().removeIf(id -> id.equals(target) || !now.uses().containsKey(id) && !device(id) && !coal(id));
        return have;
    }

    private Craft byHand(LocalPlayer p) {
        return new Craft(id -> Recipes.of(p, id).stream().filter(r -> !refused.contains(r.id())).toList(), new Craft.Rules(0, true, false, List.of(STICK, Craft.TABLE), ovens(), fuels(), 0));
    }

    private void next(LocalPlayer p) {
        if (order != null && !advance(p)) {
            if (HALTED.equals(trouble)) trouble = null;
            finish();
            return;
        }
        if (!Hands.claim(this) || !Hands.inventoryFree(p)) {
            if (age > ANSWER) fail(p, "hands or inventory are not free");
            return;
        }
        int made = order != null ? -1 : slot(p, target, this::usable);
        if (made >= 0) {
            equip(p, made);
            Kyrox.LOG.info("New {} is ready", target);
            Modules.message(label(target) + " nachgecraftet");
            worn.remove(target);
            finish();
            return;
        }
        plan = order != null ? byHand(p).plan(target, Math.min(64, enough - p.getInventory().countItem(item(target))), material(p)) : planner(p).plan(target, stock(p));
        if (plan == null || plan.steps().isEmpty()) {
            fail(p, "the material is not enough any more");
            return;
        }
        step = plan.steps().get(0);
        batch = Math.min(step.times(), LARGEST_BATCH);
        for (String s : step.items()) if (s != null) batch = Math.min(batch, item(s).getDefaultMaxStackSize());
        Kyrox.LOG.info("Step: {} times {} from {}", batch, step.recipe().result(), step.items());
        place = taken = 0;
        before = p.getInventory().countItem(item(step.recipe().result()));
        if (step.recipe().kind() != Craft.Kind.GRID) go(oven == null ? Phase.PLACE : Phase.OPEN);
        else if (step.recipe().small()) {
            // FastWorkbench shows the result of the own grid only while this window is open.
            MC.setScreen(new InventoryScreen(p));
            go(Phase.FILL);
        }
        else go(plan.bench().equals(Craft.TABLE) && table == null ? Phase.PLACE : Phase.OPEN);
    }

    private void equip(LocalPlayer p, int made) {
        int old = slot(p, target, s -> !usable(s));
        if (made < 9) return;
        if (old >= 0 && old < 9) Hands.click(p, made, old, ClickType.SWAP);
        else Hands.select(p, made);
    }

    // ---- Storage

    private void read(LocalPlayer p) {
        if (!Hands.claim(this)) return;
        Stores s = queue.peek();
        if (s == null) {
            share(p);
            return;
        }
        if (!ready(p, s)) {
            if (age > ANSWER && opened == 0) {
                Kyrox.LOG.info("{} does not open", s);
                queue.poll();
                age = 0;
            }
            return;
        }
        content.put(s, s.read(p));
        Kyrox.LOG.info("{} has {} kinds of items", s, content.get(s).size());
        shut(p);
        queue.poll();
    }

    /** Opens the window and waits for its content. */
    private boolean ready(LocalPlayer p, Stores s) {
        if (s.isOpen(p)) return ++opened > CONTENT;
        if (p.containerMenu == p.inventoryMenu && age % 20 == 5) s.open(p);
        return false;
    }

    private void shut(LocalPlayer p) {
        p.closeContainer();
        opened = 0;
        age = 0;
    }

    private void share(LocalPlayer p) {
        Map<String, Integer> own = count(p), usable = stock(p), all = new HashMap<>(usable);
        content.values().forEach(c -> c.forEach((id, n) -> all.merge(id, n, Integer::sum)));
        all.replaceAll((id, n) -> {
            int total = own.getOrDefault(id, 0) + content.values().stream().mapToInt(c -> c.getOrDefault(id, 0)).sum();
            return device(id) ? n : Math.max(0, Math.min(n, total - reserve.asInt()));
        });
        plan = planner(p).plan(target, all);
        if (plan == null) {
            missing(p, all);
            return;
        }
        if (ahead) {
            finish();
            return;
        }
        int kinds = 0;
        for (var e : plan.required(target).entrySet()) {
            int rest = e.getValue() - usable.getOrDefault(e.getKey(), 0);
            if (rest > 0) kinds++;
            for (Stores s : content.keySet()) {
                int n = Math.min(rest, content.get(s).getOrDefault(e.getKey(), 0));
                if (n <= 0) continue;
                takes.computeIfAbsent(s, k -> new LinkedHashMap<>()).put(e.getKey(), n);
                rest -= n;
            }
        }
        if (free(p) < kinds + 1) {
            fail(p, "no room for the material");
            return;
        }
        Kyrox.LOG.info("Taking {}", takes);
        queue.addAll(takes.keySet());
        taking = null;
        go(Phase.TAKE);
    }

    private void take(LocalPlayer p) {
        if (!Hands.claim(this)) return;
        Stores s = queue.peek();
        if (s == null) {
            go(Phase.PLAN);
            return;
        }
        if (!ready(p, s)) {
            if (age > ANSWER && opened == 0) fail(p, s + " does not open");
            return;
        }
        Map<String, Integer> list = takes.get(s);
        if (taking == null) {
            if (list.isEmpty()) {
                shut(p);
                queue.poll();
                return;
            }
            taking = list.keySet().iterator().next();
            if (order != null && s != Stores.BACKPACK) {
                // It may hold less by now than at the last look.
                Map<String, Integer> there = s.read(p);
                Modules.PROCURE.sight(s, there);
                int may = Modules.PROCURE.allow(taking, Math.min(list.get(taking), there.getOrDefault(taking, 0)));
                if (may == 0) {
                    list.remove(taking);
                    taking = null;
                    return;
                }
                list.put(taking, may);
                Modules.PROCURE.took(taking, may, false);
            }
            before = p.getInventory().countItem(item(taking));
            age = 0;
            s.take(p, taking, list.get(taking));
            return;
        }
        ItemStack hand = p.containerMenu.getCarried();
        int n = list.get(taking);
        if (!hand.isEmpty() && hand.getCount() >= n) for (Slot to : p.containerMenu.slots) if (to.container == p.getInventory() && to.getContainerSlot() < 36 && !to.hasItem()) {
            click(p, to.index, 0, ClickType.PICKUP);
            break;
        }
        if (p.containerMenu.getCarried().isEmpty() && p.getInventory().countItem(item(taking)) >= before + n) {
            list.remove(taking);
            taking = null;
        } else if (age > ANSWER) fail(p, "did not get " + taking);
    }

    // ---- Table and oven

    private boolean smelting() {
        return step.recipe().kind() != Craft.Kind.GRID;
    }

    private void place(LocalPlayer p) {
        BlockPos at = smelting() ? oven : table;
        if (at != null) {
            if (!there(p, at, smelting() ? ovenItem : Craft.TABLE)) {
                if (smelting()) oven = null;
                else table = null;
                fail(p, REFUSED);
            } else if (age > CONFIRMED) go(Phase.OPEN);
            return;
        }
        if (age > ANSWER) {
            // In a narrow shaft: a few steps further on there is one, long before the tool breaks.
            Kyrox.LOG.info("No place for a block here, trying again soon");
            if (order != null) {
                fail(p, NO_PLACE);
                return;
            }
            retry.put(target, SOON);
            finish();
            return;
        }
        String what = smelting() ? plan.oven() : Craft.TABLE;
        int slot = slot(p, what, s -> true);
        at = slot < 0 ? null : Depot.spot(p);
        if (at == null || !Hands.claim(this)) return;
        Control.look(p, Vec3.atCenterOf(at));
        if (!Shelter.put(p, at, List.of(slot))) return;
        if (smelting()) {
            oven = at;
            ovenItem = what;
        } else table = at;
        age = 0;
    }

    private static boolean there(LocalPlayer p, BlockPos at, String what) {
        BlockState s = p.level().getBlockState(at);
        return s.is(((BlockItem) item(what)).getBlock()) || what.equals(Craft.TABLE) && (s.getBlock() instanceof net.minecraft.world.level.block.CraftingTableBlock || Home.grid(s));
    }

    /** In reach, or walks there. */
    private boolean near(LocalPlayer p, BlockPos at) {
        if (p.canInteractWithBlock(at, 0)) return true;
        double x = at.getX() + 0.5, z = at.getZ() + 0.5;
        if (++walked < WALK) Control.move(x - p.getX(), z - p.getZ(), p.horizontalCollision, false);
        age = 0;
        return false;
    }

    private void open(LocalPlayer p) {
        BlockPos at = smelting() ? oven : plan.bench().equals(Craft.TABLE) ? table : null;
        AbstractContainerMenu m = p.containerMenu;
        if (smelting() ? m instanceof AbstractFurnaceMenu : (m instanceof CraftingMenu || !Stores.crafting(m).isEmpty()) && m != p.inventoryMenu) {
            if (++opened > CONTENT / 2) {
                opened = 0;
                if (lent && smelting() && !loaded && (m.getSlot(0).hasItem() || m.getSlot(1).hasItem() || m.getSlot(2).hasItem())) {
                    fail(p, USED);
                    return;
                }
                go(loaded ? Phase.EMPTY : Phase.FILL);
            }
            return;
        }
        opened = 0;
        if (at != null) {
            if (walked >= WALK || !there(p, at, smelting() ? ovenItem : Craft.TABLE)) {
                if (walked >= WALK) report();
                if (smelting()) {
                    elsewhere |= loaded;
                    oven = null;
                    loaded = false;
                } else table = null;
                fail(p, "table or oven is out of reach");
                return;
            }
            if (!near(p, at)) return;
        }
        if (age > ANSWER) {
            fail(p, "no window");
            return;
        }
        if (age % 20 != 1 || !Hands.claim(this)) return;
        if (at != null) {
            // With a dye in the hand the click would colour a grid.
            if (lent && Home.calm(p)) return;
            Control.look(p, Vec3.atCenterOf(at));
            MC.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at).add(0, 0.4, 0), Direction.UP, at, false));
        } else {
            int slot = slot(p, plan.bench(), s -> true);
            if (slot >= 0 && Hands.select(p, slot)) MC.gameMode.useItem(p, InteractionHand.MAIN_HAND);
        }
    }

    // ---- Windows

    private void click(LocalPlayer p, int slot, int button, ClickType input) {
        MC.gameMode.handleInventoryMouseClick(p.containerMenu.containerId, slot, button, input, p);
    }

    /** Puts n of an item into a slot of the open window. */
    private boolean put(LocalPlayer p, String what, int slot, int n) {
        AbstractContainerMenu m = p.containerMenu;
        for (Slot from : m.slots) {
            if (n <= 0) break;
            if (from.container != p.getInventory() || from.getContainerSlot() >= 36 || !plain(from.getItem()) || !Recipes.id(from.getItem()).equals(what)) continue;
            click(p, from.index, 0, ClickType.PICKUP);
            int part = Math.min(n, m.getCarried().getCount());
            for (int i = 0; i < part; i++) click(p, slot, 1, ClickType.PICKUP);
            if (!m.getCarried().isEmpty()) click(p, from.index, 0, ClickType.PICKUP);
            n -= part;
        }
        return n <= 0 && m.getCarried().isEmpty();
    }

    /** One place per tick. */
    private void fill(LocalPlayer p) {
        if (!Hands.claim(this)) return;
        if (smelting()) {
            if (!put(p, step.items().get(0), AbstractFurnaceMenu.INGREDIENT_SLOT, batch) | !put(p, plan.fuel(), AbstractFurnaceMenu.FUEL_SLOT, plan.fuelCount())) {
                loaded = true;
                fail(p, "the oven does not take the material");
                return;
            }
            loaded = true;
            burn = batch * (step.recipe().kind() == Craft.Kind.BLAST ? 100 : 200) + 20;
            p.closeContainer();
            go(Phase.BURN);
            return;
        }
        List<Slot> grid = Stores.crafting(p.containerMenu);
        if (grid.isEmpty() && !(p.containerMenu instanceof CraftingMenu || p.containerMenu instanceof InventoryMenu)) {
            fail(p, "the window was closed");
            return;
        }
        // What somebody has left in the Crafting Grid goes into the network, as with its own button.
        if (place == 0 && grid.stream().limit(9).anyMatch(Slot::hasItem)) {
            if (age > ANSWER) fail(p, USED);
            else if (age % 20 == 1) Stores.sweep(false);
            return;
        }
        List<String> items = step.items();
        while (place < items.size() && items.get(place) == null) place++;
        if (place >= items.size()) {
            go(Phase.RESULT);
            return;
        }
        int wide = p.containerMenu instanceof RecipeBookMenu<?, ?> m ? m.getGridWidth() : 3, width = step.recipe().width() == 0 ? wide : step.recipe().width();
        int to = place / width * wide + place % width;
        to = grid.isEmpty() ? 1 + to : grid.get(to).index;
        if (put(p, items.get(place), to, batch)) place++;
        else fail(p, "cannot put " + items.get(place));
    }

    private void result(LocalPlayer p) {
        if (!Hands.claim(this)) return;
        Item wanted = item(step.recipe().result());
        List<Slot> grid = Stores.crafting(p.containerMenu);
        if (!grid.isEmpty()) {
            pick(p, grid.get(9), wanted);
            return;
        }
        ItemStack out = p.containerMenu.getSlot(0).getItem();
        boolean done = p.getInventory().countItem(wanted) >= before + batch * step.recipe().count();
        if (done) {
            close(p);
            go(Phase.PLAN);
        } else if (out.is(wanted)) {
            if (age > 10 * ANSWER) fail(p, "no room for the result");
            else if (age % 10 == 1) click(p, 0, 0, ClickType.QUICK_MOVE);
        } else if (age > ANSWER) {
            // The server knows this recipe differently, so another way is looked for.
            Kyrox.LOG.info("The server refused {}", step.recipe().id());
            refused.add(step.recipe().id());
            close(p);
            go(Phase.PLAN);
        }
    }

    /** One craft per click: all at once would go on with what lies in the network. */
    private void pick(LocalPlayer p, Slot result, Item wanted) {
        ItemStack hand = p.containerMenu.getCarried();
        int each = step.recipe().count();
        if (!hand.isEmpty() && (taken == batch || hand.getCount() + each > hand.getMaxStackSize())) {
            Slot to = room(p, wanted);
            if (to != null) click(p, to.index, 0, ClickType.PICKUP);
            else if (age > ANSWER) fail(p, "no room for the result");
        } else if (taken == batch) {
            if (p.getInventory().countItem(wanted) >= before + batch * each) {
                close(p);
                go(Phase.PLAN);
            } else if (age > ANSWER) fail(p, "did not get the result");
        } else if (result.getItem().is(wanted)) {
            if (room(p, wanted) == null) {
                fail(p, "no room for the result");
                return;
            }
            click(p, result.index, 0, ClickType.PICKUP);
            taken++;
            age = 0;
        } else if (age > ANSWER) {
            Kyrox.LOG.info("The Crafting Grid refused {}", step.recipe().id());
            refused.add(step.recipe().id());
            close(p);
            go(Phase.PLAN);
        }
    }

    private static Slot room(LocalPlayer p, Item what) {
        List<Slot> own = p.containerMenu.slots.stream().filter(s -> s.container == p.getInventory() && s.getContainerSlot() < 36).toList();
        return own.stream().filter(s -> plain(s.getItem()) && s.getItem().is(what) && s.getItem().getCount() < s.getItem().getMaxStackSize()).findFirst().orElse(own.stream().filter(s -> !s.hasItem()).findFirst().orElse(null));
    }

    private void empty(LocalPlayer p) {
        if (!Hands.claim(this) || !(p.containerMenu instanceof AbstractFurnaceMenu m)) {
            if (age > ANSWER) fail(p, "the oven was closed");
            return;
        }
        if (m.getSlot(0).hasItem() && m.isLit() && !CANCELLED.equals(trouble)) {
            burn = 40;
            p.closeContainer();
            go(Phase.BURN);
            return;
        }
        for (int i = 2; i >= 0; i--) if (m.getSlot(i).hasItem()) {
            if (age % 10 == 1) click(p, i, 0, ClickType.QUICK_MOVE);
            if (age > ANSWER) fail(p, "the oven cannot be emptied");
            return;
        }
        loaded = false;
        p.closeContainer();
        go(Phase.PLAN);
    }

    /** Nothing stays at the cursor or in the grid. A real window gives it back when it closes, the own inventory does not. */
    private void close(LocalPlayer p) {
        opened = 0;
        if (p.containerMenu != p.inventoryMenu) {
            // After the last craft only refills from the network lie there, before it the own material. What was there when it opened is none of it.
            if ((phase == Phase.FILL && place > 0 || phase == Phase.RESULT) && !Stores.crafting(p.containerMenu).isEmpty()) Stores.sweep(taken < batch);
            p.closeContainer();
            return;
        }
        if (!p.isAlive()) return;
        AbstractContainerMenu m = p.inventoryMenu;
        if (!m.getCarried().isEmpty()) for (int i = 9; i < 45; i++) if (!m.getSlot(i).hasItem()) {
            click(p, i, 0, ClickType.PICKUP);
            break;
        }
        for (int i = 1; i <= 4; i++) if (m.getSlot(i).hasItem()) click(p, i, 0, ClickType.QUICK_MOVE);
        if (MC.screen instanceof InventoryScreen) MC.setScreen(null);
    }

    /** A fight comes first. */
    private void halt(LocalPlayer p) {
        if (phase == Phase.PACK) MC.gameMode.stopDestroyBlock();
        boolean window = p.containerMenu != p.inventoryMenu;
        if (window || phase == Phase.FILL || phase == Phase.RESULT) close(p);
        Kyrox.LOG.info("Interrupted at {}", phase);
        walked = 0;
        switch (phase) {
            case READ, TAKE -> {
                if (order != null) {
                    // What was asked for still arrives.
                    opened = 0;
                    go(Phase.TAKE);
                    return;
                }
                // Whatever has been taken already counts as inventory now.
                queue.clear();
                phase = Phase.IDLE;
            }
            case OPEN, EMPTY -> {
                if (loaded) {
                    burn = 0;
                    go(Phase.BURN);
                } else go(Phase.PLAN);
            }
            case PLACE, FILL, RESULT -> go(Phase.PLAN);
            default -> {}
        }
    }

    // ---- Tidying up

    private void pack(LocalPlayer p) {
        BlockPos at = table != null ? table : oven;
        if (at == null) {
            go(Phase.COLLECT);
            return;
        }
        String what = at == table ? Craft.TABLE : ovenItem;
        if (!there(p, at, what)) {
            packed.add(what);
            drop(at);
            return;
        }
        // With a full inventory it would all lie on the ground and vanish.
        if (walked >= WALK || age > 400 || free(p) < (at == oven && loaded ? 4 : 1)) {
            report();
            drop(at);
            return;
        }
        if (!near(p, at) || !Hands.claim(this)) return;
        BlockState state = p.level().getBlockState(at);
        int slot = Items.AutoTool.best(p, state);
        if (state.requiresCorrectToolForDrops() && !p.getInventory().getItem(slot).isCorrectToolForDrops(state)) {
            // Without a pickaxe the oven would be lost.
            report();
            drop(at);
            return;
        }
        p.getInventory().selected = slot;
        Control.look(p, Vec3.atCenterOf(at));
        if (MC.gameMode.continueDestroyBlock(at, Direction.UP)) p.swing(InteractionHand.MAIN_HAND);
    }

    private void drop(BlockPos at) {
        MC.gameMode.stopDestroyBlock();
        if (at == table) table = null;
        else {
            elsewhere |= loaded;
            oven = null;
            loaded = false;
        }
        age = walked = 0;
    }

    private void collect(LocalPlayer p) {
        ItemEntity next = null;
        for (ItemEntity e : p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(6, 3, 6)))
            if (packed.contains(Recipes.id(e.getItem())) && (next == null || p.distanceToSqr(e) < p.distanceToSqr(next))) next = e;
        if (next == null && age > 20 || age > 100) go(Phase.IDLE);
        else if (next != null) Control.move(next.getX() - p.getX(), next.getZ() - p.getZ(), p.horizontalCollision, false);
    }
}
