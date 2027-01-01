package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.HaulCard;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.Stores;
import com.sxwxbxr.kyrox.core.Haul;
import com.sxwxbxr.kyrox.core.Notes;
import com.sxwxbxr.kyrox.core.Phone;
import com.sxwxbxr.kyrox.core.Setting;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.neoforged.neoforge.common.Tags;

/** Tells the phone what happens during AFK mining. */
public final class Message extends Module {
    private final Setting.Text address = text("adresse", "Address (Discord webhook or ntfy)", "");
    private final Setting.Text user = text("nutzer", "Discord user ID to mention", "");
    private final Setting.Press test = press("test", "Test message", "SEND", this::test);
    private final Map<Phone.Event, Setting.Bool> wanted = new EnumMap<>(Phone.Event.class);
    private final Setting.Bool where, server;
    private final Setting.Num every;

    private final Phone phone = new Phone();
    /** Known until after the connection is gone. */
    private String place = "", host = "", health = "", used = "", pickaxe = "";
    private long since;
    /** In ticks: between two questions for the backpacks, and how long an answer may take. */
    private static final int ASK = 40, ANSWER = 100;

    private final Haul haul = new Haul();
    /** Backpacks that have not answered yet. */
    private final Set<String> asked = new HashSet<>();
    /** Ticks until the next question, and whether a window was open before this or the last one. */
    private int ask;
    private boolean moved, before, blind;
    private int kills;
    private long reported;
    /** Hit by the mod and still alive. */
    private final Set<LivingEntity> hit = new HashSet<>();
    private LocalPlayer me;

    public Message() {
        super(Category.BARITONE, "handy", "Phone Message");
        address.secret = true;
        wanted.put(Phone.Event.STOPPED, bool("stopp", "AFK Mining stopped or in the shelter", true));
        wanted.put(Phone.Event.DISCONNECTED, bool("getrennt", "Disconnected from the server or left the world", true));
        wanted.put(Phone.Event.DEATH, bool("tod", "Died", true));
        wanted.put(Phone.Event.LOW, bool("leben", "Low health", true));
        wanted.put(Phone.Event.FULL, bool("voll", "Inventory full", true));
        wanted.put(Phone.Event.DONE, bool("fertig", "Nothing left to mine", true));
        where = bool("ort", "Send coordinates along", false);
        server = bool("server", "Send the server name along", false);
        where.byHand = server.byHand = true;
        every = num("abstand", "Also every so many minutes, 0 is never", 0, 0, 120, 5);
    }

    /** A new run: everything that is counted starts again. */
    void begin() {
        since = reported = System.currentTimeMillis();
        kills = 0;
        haul.clear();
        asked.clear();
        ask = 0;
        blind = false;
        hit.clear();
    }

    /** The server says so. */
    public void picked(ItemStack what, int n) {
        // Table and furnaces were only put down for a moment.
        if (!(Modules.RESTOCK.running() && what.getItem() instanceof BlockItem b && (b.getBlock() instanceof CraftingTableBlock || b.getBlock() instanceof AbstractFurnaceBlock))) haul.picked(Recipes.id(what), n);
    }

    private static Map<String, Integer> carried(LocalPlayer p) {
        Map<String, Integer> out = new HashMap<>();
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) add(out, p.getInventory().getItem(i));
        add(out, p.inventoryMenu.getCarried());
        return out;
    }

    private static void add(Map<String, Integer> to, ItemStack s) {
        if (!s.isEmpty()) to.merge(Recipes.id(s), s.getCount(), Integer::sum);
    }

    private void backpacks(LocalPlayer p) {
        if (!asked.isEmpty() && ask > -ANSWER) return;
        // Without an answer nobody knows what happened since.
        before = moved || !asked.isEmpty();
        moved = false;
        asked.clear();
        asked.addAll(Stores.ask(p));
        blind = asked.remove(null);
        ask = ASK;
    }

    /** The server says what a backpack holds. */
    public void contents(String bag, CompoundTag tag) {
        if (!asked.remove(bag)) return;
        Map<String, Integer> out = new HashMap<>();
        for (Tag t : tag.getCompound("inventory").getList("Items", Tag.TAG_COMPOUND)) out.merge(((CompoundTag) t).getString("id"), ((CompoundTag) t).getInt("count"), Integer::sum);
        haul.bag(bag, out, before);
    }

    private List<Haul.Line> haul() {
        return haul.lines(id -> is(id, Tags.Items.RAW_MATERIALS, Tags.Items.GEMS, Tags.Items.ORES, Tags.Items.DUSTS, Tags.Items.NUGGETS, ItemTags.COALS),
                id -> is(id, Tags.Items.COBBLESTONES, Tags.Items.STONES, Tags.Items.GRAVELS, Tags.Items.SANDS, Tags.Items.NETHERRACKS, Tags.Items.END_STONES, ItemTags.DIRT));
    }

    @SafeVarargs private static boolean is(String id, TagKey<Item>... tags) {
        ItemStack s = BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)).getDefaultInstance();
        for (TagKey<Item> t : tags) if (s.is(t)) return true;
        return false;
    }

    /** The first ones in words, or an empty text. */
    String gathered() {
        List<Haul.Line> all = haul();
        String out = all.stream().limit(5).map(l -> String.format(java.util.Locale.ENGLISH, "%,d ", l.count) + (l.id.isEmpty() ? "stone and dirt" : Procure.name(l.id))).collect(java.util.stream.Collectors.joining(", "));
        return all.size() > 5 ? out + " and " + (all.size() - 5) + " more kinds" : out;
    }

    public void hit(LivingEntity target) {
        if (Modules.AFK_MINING.enabled.value) hit.add(target);
    }

    /** Also without messages to the phone, the chat lists it too. */
    public void count(LocalPlayer p) {
        if (!Modules.AFK_MINING.enabled.value || !p.isAlive()) return;
        boolean busy = p.containerMenu != p.inventoryMenu || MC.screen instanceof AbstractContainerScreen || Modules.RESTOCK.running();
        haul.look(carried(p), busy);
        moved |= busy;
        if (!busy && --ask <= 0 || ask < -ANSWER) backpacks(p);
    }

    @Override protected void tick(LocalPlayer p) {
        look(p);
        if (every.value > 0 && p.isAlive() && Modules.AFK_MINING.mining() && System.currentTimeMillis() - reported >= every.value * 60_000) {
            reported = System.currentTimeMillis();
            tell(Phone.Event.REPORT, "Still mining after #", "AFK Mining is running", "Everything is fine.");
        }
        hit.removeIf(e -> {
            if (e.isDeadOrDying()) kills++;
            return e.isDeadOrDying() || e.isRemoved();
        });
    }

    private void look(LocalPlayer p) {
        me = p;
        place = p.blockPosition().toShortString();
        host = MC.getCurrentServer() == null ? "" : MC.getCurrentServer().name;
        health = Math.round(p.getHealth()) + " of " + Math.round(p.getMaxHealth());
        used = p.getInventory().items.stream().filter(s -> !s.isEmpty()).count() + " of 36 slots";
        pickaxe = p.getInventory().items.stream().filter(s -> s.is(ItemTags.PICKAXES) && s.isDamageableItem()).mapToInt(s -> 100 * (s.getMaxDamage() - s.getDamageValue()) / s.getMaxDamage()).max().stream().mapToObj(n -> n + " %").findFirst().orElse("");
    }

    private void test() {
        test.value = "SENDING";
        Phone.send(address.value, user.value, new Phone.Note("Test message", "Kyrox is connected", "This is what your messages look like.", Phone.BLUE, Map.of(), version(), Instant.now(), null), r -> test.value = r);
    }

    private static String version() {
        return Notes.all().get(0).title();
    }

    /** How long this run has lasted, in words for a sentence. */
    private String time() {
        long minutes = (System.currentTimeMillis() - since) / 60000;
        return minutes + (minutes == 1 ? " minute" : " minutes");
    }

    /** Who hit last, or null. */
    String attacker() {
        var last = me == null ? null : me.getLastDamageSource();
        return last == null || last.getEntity() == null || last.getEntity() == me ? null : last.getEntity().getDisplayName().getString();
    }

    byte[] picture(String title, int color) {
        Map<String, String> state = new LinkedHashMap<>();
        if (!health.isEmpty()) state.put("Health", health);
        if (!pickaxe.isEmpty()) state.put("Best pickaxe", pickaxe);
        if (!used.isEmpty()) state.put("Inventory", used);
        return HaulCard.draw(title, color, time(), haul(), state, blind ? "Items picked up straight into a backpack are not counted" : "");
    }

    /** Also from outside a world. @param brief for the notification, with # for the time */
    void tell(Phone.Event event, String brief, String title, String text) {
        if (!enabled.value || wanted.containsKey(event) && !wanted.get(event).value || !phone.due(event, System.currentTimeMillis())) return;
        // The last look is a tick old, and the hit came since.
        if (MC.player != null) look(MC.player);
        Map<String, String> facts = new LinkedHashMap<>();
        boolean dead = event == Phone.Event.DEATH, done = event == Phone.Event.DONE;
        if (!dead && !done && !health.isEmpty()) facts.put("Health", health);
        facts.put("Running time", time());
        String gathered = gathered();
        facts.put("Collected", gathered.isEmpty() ? "nothing yet" : gathered);
        if (dead) facts.put("Enemies defeated", String.valueOf(kills));
        if (done && !used.isEmpty()) facts.put("Inventory", used);
        String more = (where.value && !place.isEmpty() ? " At " + place + "." : "") + (server.value && !host.isEmpty() ? " Server: " + host + "." : "");
        String line = brief.replace("#", time());
        Kyrox.LOG.info("Phone message {}: {} | {} {}", event, line, text, facts);
        Phone.send(address.value, user.value, new Phone.Note(line, title, text + more, event.color, facts, version(), Instant.now(), gathered.isEmpty() ? null : picture(title, event.color)), r -> Kyrox.LOG.info("Phone message {}: {}", event, r));
    }
}
