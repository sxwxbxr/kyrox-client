package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.Use;
import com.sxwxbxr.kyrox.core.Afk;
import com.sxwxbxr.kyrox.core.Craft;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerFurnace;
import net.minecraft.inventory.ContainerWorkbench;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntityFurnace;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.oredict.OreDictionary;

/** Crafts a chosen tool again before the old one breaks. Plans anew after every step, so an interruption loses nothing. */
public final class Restock extends Module {
    private enum Phase { IDLE, PLAN, PLACE, OPEN, FILL, RESULT, BURN, EMPTY, PACK, COLLECT }

    /** Ticks: the server has answered, a refused block is gone again, a window has its content, quiet after a fight, walking back. */
    private static final int ANSWER = 60, CONFIRMED = 10, CONTENT = 10, CALM = 40, WALK = 200;
    /** Ticks until the next try when only the place is wrong. */
    private static final int SOON = 60;
    /** Ticks until the next try when material is missing, and until it gives up during a long fight. */
    private static final int RETRY = 1200, TOO_LONG = 2400;
    private static final int LARGEST_BATCH = 16;

    private final Setting.Ids tools = ids("werkzeuge", "Diese Werkzeuge nachcraften", false);
    private final Setting.Num threshold = num("schwelle", "Neu craften ab so vielen Nutzungen übrig", 30, 11, 200, 1);
    private final Setting.Num steps = num("stufen", "Zwischenschritte zurück (0: nur fertiges Material)", 2, 0, 5, 1);
    private final Setting.Bool smelt = bool("schmelzen", "Rohmaterial schmelzen", true);
    private final Setting.Bool makeOven = bool("ofen", "Fehlenden Ofen craften", true);
    private final Setting.Num reserve = num("reserve", "So viel von jedem Material übrig lassen", 0, 0, 64, 1);

    private final Setting.Bool search = bool("suchen", "Im AFK-Mining fehlende Kohle und Erze suchen", true);
    private final Setting.Num early = num("suchstart", "Suche beginnen ab so vielen Nutzungen übrig", 100, 40, 500, 10);

    /** What can be looked for, and the blocks it comes from. */
    private static final Map<String, List<String>> ORES = new LinkedHashMap<>();
    static {
        ORES.put("minecraft:coal", java.util.Collections.singletonList("minecraft:coal_ore"));
        ORES.put("minecraft:iron_ore", java.util.Collections.singletonList("minecraft:iron_ore"));
        ORES.put("minecraft:diamond", java.util.Collections.singletonList("minecraft:diamond_ore"));
        ORES.put("minecraft:gold_ore", java.util.Collections.singletonList("minecraft:gold_ore"));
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
    private net.minecraft.util.math.Vec3d from;

    private Phase phase = Phase.IDLE;
    private int age, calm, halted, walked;
    private String target;
    private Craft.Step step;
    private Craft.Plan plan;
    private int batch, place, before, burn, opened;
    /** The oven holds material of ours. */
    private boolean loaded;
    private BlockPos table, oven;

    /** What stays in the inventory of each item, fixed at the start: later the same items are own products. */
    private final Map<String, Integer> floor = new HashMap<>();
    private final Set<String> worn = new HashSet<>(), refused = new HashSet<>(), packed = new HashSet<>();
    private final Map<String, Integer> retry = new HashMap<>();
    private Map<String, Integer> needed = new HashMap<>();

    public Restock() {
        super(Category.ALLTAG, "nachschub", "Werkzeug-Nachschub");
    }

    public boolean running() {
        return phase != Phase.IDLE;
    }

    /** Begins at once instead of within the next second. @return whether it is at work */
    boolean now(EntityPlayerSP p) {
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
    private int best(EntityPlayerSP p, String id) {
        int out = 0;
        for (int i = 0; i < 36; i++) if (Recipes.id(p.inventory.getStackInSlot(i)).equals(id)) out = Math.max(out, p.inventory.getStackInSlot(i).getMaxDamage() - p.inventory.getStackInSlot(i).getItemDamage());
        return out;
    }

    /** @param have all material there is, also in backpacks */
    private boolean seek(EntityPlayerSP p, Map<String, Integer> have) {
        if (!searchable()) return false;
        Map<String, Integer> all = planner().missing(target, have, new java.util.ArrayList<>(ORES.keySet())), own = count(p);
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
        from = p.getPositionVector();
        Kyrox.LOG.info("Searching for {} with {} uses left", goal, best(p, target));
        Modules.message("Suche für " + label(target) + ": " + names());
        finish();
        return true;
    }

    private void fetch(EntityPlayerSP p) {
        Map<String, Integer> have = count(p);
        if (!Modules.AFK_MINING.active() || !Modules.AFK_MINING.mining()) goal = null;
        else if (goal.entrySet().stream().allMatch(e -> have.getOrDefault(e.getKey(), 0) >= e.getValue())) {
            Kyrox.LOG.info("Found {}", goal);
            goal = null;
            retry.clear();
            look(p);
        } else if (++searched > SEARCH || p.getPositionVector().distanceTo(from) > FAR || best(p, target) <= LAST_USES) giveUp();
    }

    /** How many of this item one replacement of every chosen tool takes; neither stored nor thrown away. */
    int needed(ItemStack s) {
        if (!active() || s.isEmpty()) return 0;
        String id = Recipes.id(s);
        return tools.value.contains(id) ? 64 * 36 : Math.max(needed.getOrDefault(id, 0), goal == null ? 0 : goal.getOrDefault(id, 0));
    }

    @Override protected void onEnable(EntityPlayerSP p) {
        worn.clear();
        retry.clear();
        refused.clear();
        needed.clear();
        forget();
    }

    @Override protected void onDisable(EntityPlayerSP p) {
        if (p != null && running()) close(p);
        if (p != null) report();
        forget();
    }

    private void forget() {
        goal = null;
        rest = wait = 0;
        phase = Phase.IDLE;
        table = oven = null;
        loaded = false;
        halted = 0;
        packed.clear();
        Modules.SHELTER.digging = null;
    }

    private static String at(BlockPos b) {
        return b.getX() + " " + b.getY() + " " + b.getZ();
    }

    private void report() {
        if (table != null) Modules.message("Die Werkbank steht noch bei " + at(table));
        if (oven != null) Modules.message((loaded ? "Der Ofen mit Material steht noch bei " : "Der Ofen steht noch bei ") + at(oven));
    }

    private void go(Phase to) {
        phase = to;
        age = 0;
    }

    // ---- When

    private boolean usable(ItemStack s) {
        // A quarter at most, or a tool that lasts only for a few blocks would never count as good.
        return !s.isItemStackDamageable() || s.getMaxDamage() - s.getItemDamage() > Math.min(threshold.asInt(), s.getMaxDamage() / 4);
    }

    private static int slot(EntityPlayerSP p, String id, Predicate<ItemStack> also) {
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.inventory.getStackInSlot(i);
            if (!s.isEmpty() && Recipes.id(s).equals(id) && also.test(s)) return i;
        }
        return -1;
    }

    private static boolean plain(ItemStack s) {
        return !s.isEmpty() && Recipes.plain(s);
    }

    private static int free(EntityPlayerSP p) {
        return (int) p.inventory.mainInventory.stream().filter(ItemStack::isEmpty).count();
    }

    private static boolean quiet(EntityPlayerSP p) {
        return !Modules.AUTO_FIGHT.defending() && !Modules.SHELTER.running() && !Hands.using() && p.hurtTime == 0 && !Depot.enemies(p);
    }

    @Override protected void tick(EntityPlayerSP p) {
        if (!p.isEntityAlive()) {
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
            if (p.ticksExisted % 200 == 0) look(p);
            if (p.ticksExisted % 20 == 0) start(p);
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
            case PLAN: next(p); break;
            case PLACE: place(p); break;
            case OPEN: open(p); break;
            case FILL: fill(p); break;
            case RESULT: result(p); break;
            // The window is closed meanwhile, so eating and looking around still work.
            case BURN: if (age > burn) go(Phase.OPEN); break;
            case EMPTY: empty(p); break;
            case PACK: pack(p); break;
            case COLLECT: collect(p); break;
            default:
        }
    }

    /** What has to stay in the inventory. */
    private void look(EntityPlayerSP p) {
        Map<String, Integer> out = new HashMap<>();
        for (String id : tools.value) {
            Recipes.refresh();
            Map<String, Integer> have = count(p);
            have.remove(id);
            Craft.Plan made = planner().plan(id, have);
            if (made != null) made.required(id).forEach((k, v) -> out.merge(k, v, Integer::sum));
        }
        needed = out;
    }

    private void start(EntityPlayerSP p) {
        String id = tools.value.stream().filter(t -> worn.contains(t) && !retry.containsKey(t)).findFirst().orElse(null);
        boolean look = id == null && wait <= 0 && searchable();
        if (look) id = tools.value.stream().filter(t -> !retry.containsKey(t) && best(p, t) > 0 && best(p, t) <= early.value).findFirst().orElse(null);
        if (id == null || MC.currentScreen != null || !Hands.inventoryFree(p) || !p.onGround || p.isInWater() || p.isInLava() || Modules.AFK_MINING.storing() || !quiet(p)) return;
        if (free(p) < 2) {
            retry.put(id, RETRY / 4);
            Modules.message("Kein Platz zum Nachcraften, zwei Plätze müssen frei sein");
            return;
        }
        target = id;
        ahead = look;
        if (ahead) wait = RETRY;
        walked = 0;
        floor.clear();
        packed.clear();
        Recipes.refresh();
        count(p).forEach((item, n) -> floor.put(item, n - spendable(p, item, n)));
        if (planner().plan(id, stock(p)) == null) {
            missing(p, stock(p));
            return;
        }
        if (ahead) return;
        Kyrox.LOG.info("Making a new {} from the inventory", id);
        go(Phase.PLAN);
    }

    private void missing(EntityPlayerSP p, Map<String, Integer> have) {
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

    private void fail(EntityPlayerSP p, String why) {
        Kyrox.LOG.info("Making {} failed: {}", target, why);
        Modules.message(label(target) + " konnte nicht gecraftet werden");
        retry.put(target, RETRY);
        close(p);
        finish();
    }

    private void finish() {
        walked = 0;
        go(table != null || oven != null ? Phase.PACK : Phase.IDLE);
    }

    private static String label(String id) {
        return Recipes.stack(id).getDisplayName();
    }

    // ---- What

    /** Plain items in the inventory. */
    private static Map<String, Integer> count(EntityPlayerSP p) {
        Map<String, Integer> out = new HashMap<>();
        for (ItemStack s : p.inventory.mainInventory) if (plain(s)) out.merge(Recipes.id(s), s.getCount(), Integer::sum);
        return out;
    }

    private static boolean device(String id) {
        return id.equals(Craft.TABLE) || id.equals(Craft.FURNACE);
    }

    /** How many of n may be used up. */
    private int spendable(EntityPlayerSP p, String id, int n) {
        if (device(id)) return n;
        int out = Math.max(0, n - reserve.asInt());
        ItemStack s = Recipes.stack(id);
        // shortcut: each kind of block may use all that is above the shelter's need, matters only for a furnace of mixed stones.
        if ((Modules.AFK_MINING.active() || Modules.AUTO_FIGHT.active()) && s.getItem() instanceof ItemBlock && Modules.SHELTER.allowed(((ItemBlock) s.getItem()).getBlock()))
            out = Math.min(out, Math.max(0, Modules.SHELTER.stock(p) - Afk.BUNKER_BLOCKS - 3));
        return out;
    }

    /** What the next step may use, with the table and oven already standing. */
    private Map<String, Integer> stock(EntityPlayerSP p) {
        Map<String, Integer> have = count(p);
        have.replaceAll((id, n) -> Math.max(0, n - floor.getOrDefault(id, 0)));
        // Only counted as good when it is not the worn one, which is never plain.
        if (table != null) have.merge(Craft.TABLE, 1, Integer::sum);
        if (oven != null) have.merge(Craft.FURNACE, 1, Integer::sum);
        return have;
    }

    private Craft planner() {
        Map<String, Craft.Kind> ovens = new LinkedHashMap<>();
        ovens.put(Craft.FURNACE, Craft.Kind.SMELT);
        Map<String, Integer> fuels = new LinkedHashMap<>();
        // No chests, tools or buckets into the fire.
        fuel(fuels, new ItemStack(Items.COAL));
        fuel(fuels, new ItemStack(Items.COAL, 1, 1));
        for (String ore : new String[] {"logWood", "plankWood"})
            for (ItemStack any : OreDictionary.getOres(ore)) for (ItemStack s : Recipes.expand(any)) fuel(fuels, s);
        return new Craft(id -> Recipes.of(id).stream().filter(r -> !refused.contains(r.id())).collect(Collectors.toList()),
                new Craft.Rules(steps.asInt(), smelt.value, makeOven.value, java.util.Collections.singletonList(Craft.TABLE), ovens, fuels, searchable() ? WOOD : 0));
    }

    private static void fuel(Map<String, Integer> fuels, ItemStack s) {
        int time = TileEntityFurnace.getItemBurnTime(s);
        if (time > 0) fuels.put(Recipes.id(s), time);
    }

    private void next(EntityPlayerSP p) {
        if (!Hands.claim(this) || !Hands.inventoryFree(p)) {
            if (age > ANSWER) fail(p, "hands or inventory are not free");
            return;
        }
        int made = slot(p, target, this::usable);
        if (made >= 0) {
            equip(p, made);
            Kyrox.LOG.info("New {} is ready", target);
            Modules.message(label(target) + " nachgecraftet");
            worn.remove(target);
            finish();
            return;
        }
        plan = planner().plan(target, stock(p));
        if (plan == null || plan.steps().isEmpty()) {
            fail(p, "the material is not enough any more");
            return;
        }
        step = plan.steps().get(0);
        batch = Math.min(step.times(), LARGEST_BATCH);
        Kyrox.LOG.info("Step: {} times {} from {}", batch, step.recipe().result(), step.items());
        place = 0;
        before = Recipes.count(p, step.recipe().result());
        if (smelting()) go(oven == null ? Phase.PLACE : Phase.OPEN);
        else if (step.recipe().small()) go(Phase.FILL);
        else go(table == null ? Phase.PLACE : Phase.OPEN);
    }

    private void equip(EntityPlayerSP p, int made) {
        int old = slot(p, target, s -> !usable(s));
        if (made < 9) return;
        if (old >= 0 && old < 9) Hands.click(p, made, old, ClickType.SWAP);
        else Hands.select(p, made);
    }

    // ---- Table and oven

    private boolean smelting() {
        return step.recipe().kind() != Craft.Kind.GRID;
    }

    private void place(EntityPlayerSP p) {
        BlockPos at = smelting() ? oven : table;
        if (at != null) {
            // Judged only after the server's answer: in RLCraft a furnace is gone for a moment after placing.
            if (age <= CONFIRMED) return;
            if (there(p, at, smelting() ? Craft.FURNACE : Craft.TABLE)) go(Phase.OPEN);
            else {
                if (smelting()) oven = null;
                else table = null;
                fail(p, "the block was refused");
            }
            return;
        }
        if (age > ANSWER) {
            // In a narrow shaft: a few steps further on there is one, long before the tool breaks.
            Kyrox.LOG.info("No place for a block here, trying again soon");
            retry.put(target, SOON);
            finish();
            return;
        }
        int slot = slot(p, smelting() ? Craft.FURNACE : Craft.TABLE, s -> true);
        at = slot < 0 ? null : Depot.spot(p);
        if (at == null || !Hands.claim(this)) return;
        Control.look(p, center(at));
        if (!Shelter.put(p, at, java.util.Collections.singletonList(slot))) return;
        if (smelting()) oven = at;
        else table = at;
        age = 0;
    }

    private static Vec3d center(BlockPos at) {
        return new Vec3d(at).add(0.5, 0.5, 0.5);
    }

    private static boolean there(EntityPlayerSP p, BlockPos at, String what) {
        Block b = p.world.getBlockState(at).getBlock();
        // A burning furnace is a block of its own.
        return what.equals(Craft.FURNACE) ? b == Blocks.FURNACE || b == Blocks.LIT_FURNACE : b == Blocks.CRAFTING_TABLE;
    }

    /** In reach, or walks there. */
    private boolean near(EntityPlayerSP p, BlockPos at) {
        if (p.getPositionEyes(1).distanceTo(center(at)) < MC.playerController.getBlockReachDistance()) return true;
        double x = at.getX() + 0.5, z = at.getZ() + 0.5;
        if (++walked < WALK) Control.move(x - p.posX, z - p.posZ, p.collidedHorizontally, false);
        age = 0;
        return false;
    }

    private void open(EntityPlayerSP p) {
        BlockPos at = smelting() ? oven : table;
        Container m = p.openContainer;
        if (smelting() ? m instanceof ContainerFurnace : m instanceof ContainerWorkbench) {
            if (++opened > CONTENT / 2) {
                opened = 0;
                go(loaded ? Phase.EMPTY : Phase.FILL);
            }
            return;
        }
        opened = 0;
        if (at == null || walked >= WALK || !there(p, at, smelting() ? Craft.FURNACE : Craft.TABLE)) {
            if (walked >= WALK) report();
            if (smelting()) {
                oven = null;
                loaded = false;
            } else table = null;
            fail(p, "table or oven is out of reach");
            return;
        }
        if (!near(p, at)) return;
        if (age > ANSWER) {
            fail(p, "no window");
            return;
        }
        if (age % 20 != 1 || !Hands.claim(this)) return;
        Control.look(p, center(at));
        MC.playerController.processRightClickBlock(p, MC.world, at, EnumFacing.UP, center(at).add(0, 0.4, 0), EnumHand.MAIN_HAND);
    }

    // ---- Windows

    private void click(EntityPlayerSP p, int slot, int button, ClickType type) {
        MC.playerController.windowClick(p.openContainer.windowId, slot, button, type, p);
    }

    private static boolean own(EntityPlayerSP p, Slot s) {
        return s.inventory == p.inventory && s.getSlotIndex() < 36;
    }

    /** Puts n of an item into a slot of the open window. */
    private boolean put(EntityPlayerSP p, String what, int slot, int n) {
        for (Slot from : p.openContainer.inventorySlots) {
            if (n <= 0) break;
            if (!own(p, from) || !plain(from.getStack()) || !Recipes.id(from.getStack()).equals(what)) continue;
            click(p, from.slotNumber, 0, ClickType.PICKUP);
            int part = Math.min(n, p.inventory.getItemStack().getCount());
            for (int i = 0; i < part; i++) click(p, slot, 1, ClickType.PICKUP);
            if (!p.inventory.getItemStack().isEmpty()) click(p, from.slotNumber, 0, ClickType.PICKUP);
            n -= part;
        }
        return n <= 0 && p.inventory.getItemStack().isEmpty();
    }

    /** One place per tick. */
    private void fill(EntityPlayerSP p) {
        if (!Hands.claim(this)) return;
        if (smelting()) {
            if (!put(p, step.items().get(0), 0, batch) | !put(p, plan.fuel(), 1, plan.fuelCount())) {
                loaded = true;
                fail(p, "the oven does not take the material");
                return;
            }
            loaded = true;
            burn = batch * 200 + 20;
            p.closeScreen();
            go(Phase.BURN);
            return;
        }
        int grid = p.openContainer instanceof ContainerWorkbench ? 3 : p.openContainer == p.inventoryContainer && step.recipe().small() ? 2 : 0;
        if (grid == 0) {
            fail(p, "the window was closed");
            return;
        }
        List<String> items = step.items();
        while (place < items.size() && items.get(place) == null) place++;
        if (place >= items.size()) {
            go(Phase.RESULT);
            return;
        }
        int width = step.recipe().width() == 0 ? grid : step.recipe().width();
        if (put(p, items.get(place), 1 + place / width * grid + place % width, batch)) place++;
        else fail(p, "cannot put " + items.get(place));
    }

    private void result(EntityPlayerSP p) {
        if (!Hands.claim(this)) return;
        String wanted = step.recipe().result();
        ItemStack out = p.openContainer.getSlot(0).getStack();
        if (Recipes.count(p, wanted) >= before + batch * step.recipe().count()) {
            close(p);
            go(Phase.PLAN);
        } else if (!out.isEmpty() && Recipes.id(out).equals(wanted)) {
            if (age % 10 == 1) click(p, 0, 0, ClickType.QUICK_MOVE);
        } else if (age > ANSWER) {
            // The server knows this recipe differently, so another way is looked for.
            Kyrox.LOG.info("The server refused {}: {} there, {} before, result {}", step.recipe().id(), Recipes.count(p, wanted), before, out);
            refused.add(step.recipe().id());
            close(p);
            go(Phase.PLAN);
        }
    }

    private void empty(EntityPlayerSP p) {
        Container m = p.openContainer;
        if (!Hands.claim(this) || !(m instanceof ContainerFurnace)) {
            if (age > ANSWER) fail(p, "the oven was closed");
            return;
        }
        // Field 0 is the remaining burning time.
        if (m.getSlot(0).getHasStack() && ((IInventory) m.getSlot(0).inventory).getField(0) > 0) {
            burn = 40;
            p.closeScreen();
            go(Phase.BURN);
            return;
        }
        for (int i = 2; i >= 0; i--) if (m.getSlot(i).getHasStack()) {
            if (age % 10 == 1) click(p, i, 0, ClickType.QUICK_MOVE);
            if (age > ANSWER) fail(p, "the oven cannot be emptied");
            return;
        }
        loaded = false;
        p.closeScreen();
        go(Phase.PLAN);
    }

    /**
     * Nothing stays at the cursor or in the grid: the server throws the cursor on the ground when a window closes, and
     * with RealBench a table keeps what lies on it.
     */
    private void close(EntityPlayerSP p) {
        opened = 0;
        Container m = p.openContainer;
        if (!p.inventory.getItemStack().isEmpty()) for (Slot s : m.inventorySlots) if (own(p, s) && !s.getHasStack()) {
            click(p, s.slotNumber, 0, ClickType.PICKUP);
            break;
        }
        int grid = m instanceof ContainerWorkbench ? 9 : m == p.inventoryContainer ? 4 : 0;
        for (int i = 1; i <= grid; i++) if (m.getSlot(i).getHasStack()) click(p, i, 0, ClickType.QUICK_MOVE);
        if (m != p.inventoryContainer) p.closeScreen();
    }

    /** A fight comes first. */
    private void halt(EntityPlayerSP p) {
        Modules.SHELTER.digging = null;
        if (p.openContainer != p.inventoryContainer || phase == Phase.FILL || phase == Phase.RESULT) close(p);
        Kyrox.LOG.info("Interrupted at {}", phase);
        walked = 0;
        switch (phase) {
            case OPEN:
            case EMPTY:
                if (loaded) {
                    burn = 0;
                    go(Phase.BURN);
                } else go(Phase.PLAN);
                break;
            case PLACE:
            case FILL:
            case RESULT: go(Phase.PLAN); break;
            default:
        }
    }

    // ---- Tidying up

    private void pack(EntityPlayerSP p) {
        BlockPos at = table != null ? table : oven;
        if (at == null) {
            go(Phase.COLLECT);
            return;
        }
        String what = at == table ? Craft.TABLE : Craft.FURNACE;
        if (!there(p, at, what)) {
            packed.add(what);
            drop(at);
            return;
        }
        if (walked >= WALK || age > 400) {
            report();
            drop(at);
            return;
        }
        if (!near(p, at) || !Hands.claim(this)) return;
        IBlockState state = p.world.getBlockState(at);
        if (!state.getMaterial().isToolNotRequired() && !p.inventory.getStackInSlot(com.sxwxbxr.kyrox.modules.Items.AutoTool.best(p, state)).canHarvestBlock(state)) {
            // Without a pickaxe the oven would be lost.
            report();
            drop(at);
            return;
        }
        Modules.SHELTER.dig(p, at);
    }

    private void drop(BlockPos at) {
        Modules.SHELTER.digging = null;
        if (at.equals(table)) table = null;
        else {
            oven = null;
            loaded = false;
        }
        age = walked = 0;
    }

    private void collect(EntityPlayerSP p) {
        EntityItem next = null;
        for (EntityItem e : p.world.getEntitiesWithinAABB(EntityItem.class, p.getEntityBoundingBox().grow(6, 3, 6)))
            if (packed.contains(Recipes.id(e.getItem())) && (next == null || p.getDistanceSq(e) < p.getDistanceSq(next))) next = e;
        if (next == null && age > 20 || age > 100) go(Phase.IDLE);
        else if (next != null) {
            // RLCraft's ItemPhysic only lets sneaking players pick up.
            if (Loader.isModLoaded("itemphysic") && Math.hypot(next.posX - p.posX, next.posZ - p.posZ) < 0.7) Control.stand(false);
            else Control.move(next.posX - p.posX, next.posZ - p.posZ, p.collidedHorizontally, false);
        }
    }
}
