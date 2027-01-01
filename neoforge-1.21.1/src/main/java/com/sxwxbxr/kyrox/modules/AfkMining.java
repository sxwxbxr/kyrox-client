package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Targets;
import net.minecraft.world.inventory.ClickType;
import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.CuriosLink;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Stores;
import com.sxwxbxr.kyrox.Use;
import com.sxwxbxr.kyrox.Weapons;
import com.sxwxbxr.kyrox.core.Afk;
import com.sxwxbxr.kyrox.core.Damage;
import com.sxwxbxr.kyrox.core.Phone;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.Zone;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Mines unattended with the other functions and leaves the world before it gets deadly. The choice of blocks is the one of Mine. */
public final class AfkMining extends Module {
    private static final List<String> HELPERS = List.of("autofight", "autoeat", "autototem", "nofall");
    /** Baritone stops using a tool here, so it never breaks and Mending can still repair it. */
    private static final int TOOL_RESERVE = 10;
    /** Counts down from 100 after tidying up; from here on its result is known. */
    private static final int TRASHED = 90;
    /** Ticks with too little charge and nothing coming in before the work ends. */
    private static final int DRAINED = 600;

    private static final String TIME_UP = "Die eingestellte Zeit ist um", GATHERED = "Das Material ist abgebaut", FRUITLESS = "Das gesuchte Material kam 10 Minuten lang nicht dazu";
    private final Setting.Num minutes = num("minuten", "Dauer in Minuten (0 = unbegrenzt)", 0, 0, 720, 5);
    private final Setting.Num threshold = num("trennen", "Trennen ab so vielen Lebenspunkten", 4, 1, 16, 1);
    private final Setting.Bool leave = bool("verlassen", "Welt bei Gefahr verlassen (aus: Figur kann sterben)", true);
    private final Setting.Bool chests = bool("kisten", "Volles Inventar in Rucksack oder Kisten legen", true);
    private final Setting.Places places = places("kistenorte", "Kisten mit Erzen", this::go);

    private final Depot depot = new Depot(this::remember);

    private final Map<Module, Boolean> before = new HashMap<>();
    /** The same for an order that goes outside, from its start to its end; empty without one. */
    private final Map<Module, Boolean> lent = new HashMap<>();
    /** Ticks since the last blow during an order, and how many of them make it calm. */
    private int calm;
    private static final int CALM = 100;
    private boolean hadTotem, running;
    /** Restarts count together until the player is this far away or this many ticks went well; walking to and fro is no progress. */
    private static final int AWAY = 24, WELL = 2400;
    private int idle, full, restarts, trashWait, well, drained, toolless, soaked, drying;
    /** From the same place Baritone would plan the same way again, so it goes some blocks away first. */
    private static final int DETOUR = 200;
    /** Ticks in water after which it only wants to get out, and the time for that. */
    private static final int SOAKED = 40, DRY = 200;
    private int detour;
    private Vec3 place, trouble;
    private String leaving;
    /** Left the world, and is in it again. */
    private boolean fled, back;
    private int since;
    /** Share of the health that is worth a message, once until it has doubled. */
    private static final float LOW = 0.3F;
    private boolean low;
    private long started;
    /** Ticks after the world is gone in which the screen tells whether the connection broke. */
    private int gone;
    /** Why the work has ended and since when, while the player waits in the shelter; else null. */
    private String parked;
    private static final String NO_EXIT = "Kein Weg aus der Basis hinaus, ohne zu graben. Öffne eine Tür oder einen Durchgang, oder starte weiter weg";
    /** Ticks for the way out of the margin. */
    private static final int LONGEST_WAY = 2400;
    /** On the way out of the margin around the base, for so many ticks, and for so many of them without a way. */
    private boolean outward;
    private int onWay, lost;
    /** Ticks on the way to a place for the last shelter, -1 once that is over. */
    private int aside;
    private String cause;
    /** Why it goes home. */
    private String errand = "";
    /** Ticks after coming back in which the same trouble means that home did not help. */
    private static final int HELPED = 1200;
    private int visited;
    /** Waits without a shelter, which would stand in the base. */
    private boolean standing;
    private int tries;
    /** The phone hears of the end only once it is clear how the player waits; ticks left for a shelter that takes several tries. */
    private static final int UNSURE = 300;
    private int untold;
    private final Surface surface = new Surface();
    private List<String> mined = java.util.Collections.emptyList();
    private boolean built;
    private LocalPlayer self;

    public AfkMining() {
        super(Category.BARITONE, "afkmining", "AFK-Mining");
        places.perWorld = true;
    }

    /** For Procure: items wanted in the inventory and the blocks they come from; null for the usual work. */
    private Map<String, Integer> quarry;
    private Map<String, List<String>> sources;
    /** The place when they come from monsters instead, else null. */
    private Prey prey;
    /** Why the work for Procure has ended. */
    private String outcome;
    /** Ticks without one more of them, for example because the pickaxe takes the ores as blocks. */
    private static final int NO_GAIN = 12000;
    private int gained, dry;

    /** Mines until these items are in the inventory, goes to the start point and switches itself off. */
    void gather(Map<String, Integer> items, Map<String, List<String>> from) {
        quarry = items;
        sources = from;
        prey = null;
        outcome = null;
        gained = dry = 0;
        enabled.value = true;
    }

    /** The same by hunting. */
    void hunt(Map<String, Integer> items, Prey place) {
        gather(items, Map.of());
        prey = place;
    }

    /** Instead of mining; not while ore for a new tool is fetched. */
    private boolean hunting() {
        return prey != null && !Modules.RESTOCK.fetching();
    }

    private void work() {
        if (hunting()) prey.again();
        else if (inside(MC.player)) {
            if (!outward) lost = onWay = 0;
            outward = true;
            BaritoneLink.gentle(true);
            BaritoneLink.outside(Modules.HOME.margin());
        } else {
            if (prey != null || outward) BaritoneLink.gentle(false);
            outward = false;
            BaritoneLink.mine(blocks());
        }
    }

    /** So close to the base that nothing may be dug. */
    private static boolean inside(LocalPlayer p) {
        var z = Modules.HOME.margin();
        return z != null && z.dimension().equals(p.level().dimension().location().getPath()) && z.contains(p.getBlockX(), p.getBlockY(), p.getBlockZ());
    }

    /** Walks out of the margin before it mines. @return whether it goes on */
    private boolean outward(LocalPlayer p) {
        if (!inside(p)) {
            BaritoneLink.stop();
            work();
            return true;
        }
        onWay++;
        if (BaritoneLink.working()) return onWay < LONGEST_WAY;
        // One search that finds nothing can be a door that just closed or a chunk that is not there yet.
        if (++lost % 40 == 20) work();
        return lost < 140;
    }

    /** @return why gathering is over, null while it goes on */
    String gathered() {
        return parked != null ? cause : enabled.value ? null : outcome == null ? "abgebrochen" : outcome;
    }

    private List<String> open() {
        Map<String, Integer> own = Procure.own(MC.player);
        return quarry.keySet().stream().filter(id -> own.getOrDefault(id, 0) < quarry.get(id)).toList();
    }

    private List<String> lacking() {
        if (prey != null) return List.of();
        List<String> open = open();
        return (open.isEmpty() ? quarry.keySet() : open).stream().flatMap(id -> sources.get(id).stream()).distinct().toList();
    }

    private boolean complete(LocalPlayer p) {
        Map<String, Integer> own = Procure.own(p);
        return quarry.entrySet().stream().allMatch(e -> own.getOrDefault(e.getKey(), 0) >= e.getValue());
    }

    private static List<String> blocks() {
        return Modules.RESTOCK.fetching() ? Modules.RESTOCK.ores() : Modules.AFK_MINING.quarry != null ? Modules.AFK_MINING.lacking() : Modules.MINE.plain();
    }

    private static boolean usable(ItemStack s) {
        return !s.isDamageableItem() || s.getMaxDamage() - s.getDamageValue() > TOOL_RESERVE;
    }

    private static boolean tools(LocalPlayer p) {
        return blocks().stream().map(b -> BuiltInRegistries.BLOCK.get(ResourceLocation.parse(b)).defaultBlockState())
                .allMatch(b -> !b.requiresCorrectToolForDrops() || Use.find(p, s -> usable(s) && s.isCorrectToolForDrops(b) ? 1 : 0) >= 0);
    }

    private static int free(LocalPlayer p) {
        int n = 0;
        for (int i = 0; i < 36; i++) if (p.getInventory().getItem(i).isEmpty()) n++;
        return n;
    }

    private static boolean totem(LocalPlayer p) {
        return Items.AutoTotem.totem(p.getOffhandItem()) || CuriosLink.wears(p, Items.AutoTotem::totem) || Use.find(p, s -> Items.AutoTotem.totem(s) ? 1 : 0) >= 0;
    }

    private static void help(Map<Module, Boolean> old) {
        for (String id : HELPERS) {
            Module m = Modules.byId(id);
            old.putIfAbsent(m, m.enabled.value);
            m.enabled.value = true;
            m.failed = false;
        }
    }

    private static void restore(Map<Module, Boolean> old) {
        old.forEach((m, on) -> m.enabled.value = on);
        old.clear();
    }

    /** What watches over mining does so for a whole order: whoever follows the player home would find it defenceless. */
    void protect(LocalPlayer p) {
        hadTotem = totem(p);
        calm = CALM;
        Modules.MESSAGE.begin();
        help(lent);
    }

    /** What the player has chosen for it, whatever an order has made of it. */
    public boolean own(Module m) {
        return lent.getOrDefault(m, m.enabled.value);
    }

    /** Switched by the player during an order: that is what stays afterwards. */
    public void chosen(Module m) {
        if (lent.replace(m, m.enabled.value) != null) before.replace(m, m.enabled.value);
    }

    /** @return why nobody is sent outside now, or null */
    String weak(LocalPlayer p) {
        return leave.value && Weapons.health(p) <= threshold.value ? "Too little health to go outside: it has to be more than " + threshold.asInt() : null;
    }

    /** Nobody is at the keyboard, in mining or in an order that goes outside. */
    boolean unattended() {
        return active() || !lent.isEmpty();
    }

    /** Each tick after all functions. Mining itself gives back what it found, so this comes after it. */
    public void watch(LocalPlayer p) {
        if (p != null) calm = p.getLastDamageSource() != null ? 0 : calm + 1;
        if (lent.isEmpty() || active()) return;
        if (!Modules.PROCURE.running()) {
            restore(lent);
            return;
        }
        if (p == null || !leave.value) return;
        // An archer hits from further away than anybody is looked for here.
        boolean safe = Modules.HOME.home(p) && calm > CALM && overTime(p) == 0
                && Modules.AUTO_FIGHT.worstHit() == 0 && Modules.AUTO_FIGHT.losing() == 0 && Targets.near(p, 16, false, false, true).isEmpty();
        // Put away, not used up.
        if (safe) hadTotem = totem(p);
        if (Modules.SHELTER.failed || lent.keySet().stream().anyMatch(m -> m.failed)) leaving = "Eine Schutzfunktion ist ausgefallen";
        var d = Afk.decide(state(p, true, Afk.FREE_SLOTS, 0, 0, 0), true);
        if (d.action() == Afk.Action.LEAVE && !(safe && d.reason().equals(Afk.WEAK))) leaving = d.reason();
    }

    @Override protected void onEnable(LocalPlayer p) {
        leaving = parked = null;
        if (!BaritoneLink.loaded()) {
            refuse("Baritone ist nicht installiert");
            return;
        }
        for (String id : HELPERS) if (Modules.byId(id).broken != null) {
            refuse("Ohne " + Modules.byId(id).name + " ist es zu gefährlich, das geht in diesem Modpack nicht");
            return;
        }
        if (!Modules.SHELTER.usable()) {
            refuse("Ohne Notbunker ist es zu gefährlich, der geht in diesem Modpack nicht");
            return;
        }
        boolean weapon = false;
        for (int i = 0; i < 9; i++) weapon |= Weapons.melee(p, p.getInventory().getItem(i)).damage() >= 4;
        hadTotem = totem(p);
        var missing = Afk.missing(new Afk.Kit(prey != null || !blocks().isEmpty(), tools(p), weapon, Use.meals(p), Modules.SHELTER.stock(p), free(p), hadTotem));
        Modules.AUTO_FIGHT.readPower(p);
        if (Modules.AUTO_FIGHT.uncharged()) missing.add("Ladung der Rüstung (" + Modules.AUTO_FIGHT.charged() + " %)");
        if (!missing.isEmpty()) {
            refuse("Es fehlt: " + String.join(", ", missing));
            return;
        }
        help(before);
        running = true;
        Modules.MESSAGE.begin();
        started = System.currentTimeMillis();
        low = standing = outward = false;
        visited = 0;
        mined = blocks();
        self = p;
        idle = full = restarts = trashWait = detour = drained = soaked = drying = 0;
        depot.begin(p);
        place = p.position();
        BaritoneLink.careful(TOOL_RESERVE, BuiltInRegistries.ITEM.stream().filter(i -> i instanceof BlockItem b && Modules.SHELTER.allowed(b.getBlock())).toList());
        work();
        int brought = chests.value ? Depot.chests(p) : 0, bags = chests.value ? Stores.backpacks(p) : 0;
        Modules.message((hadTotem ? "AFK-Mining läuft" : "AFK-Mining läuft ohne Totem") + (bags > 0 ? ", Rucksäcke: " + bags : "") + (brought > 0 ? ", Kisten dabei: " + brought : ", ohne Kisten"));
    }

    /** At work, not waiting in the shelter. */
    boolean mining() {
        return running && parked == null;
    }

    public boolean storing() {
        return depot.running() || surface.running();
    }

    boolean surfacing() {
        return surface.running();
    }

    public boolean digging() {
        return surface.digging();
    }

    private void remember(BlockPos chest) {
        String at = chest.getX() + " " + chest.getY() + " " + chest.getZ() + " " + MC.level.dimension().location().getPath();
        places.add(at);
        Modules.save();
        Modules.message("Erze in der Kiste bei " + at);
    }

    boolean spare(LocalPlayer p, ItemStack s) {
        return depot.spare(p, s);
    }

    private static boolean fits(ItemStack s) {
        return usable(s) && blocks().stream().map(b -> BuiltInRegistries.BLOCK.get(ResourceLocation.parse(b)).defaultBlockState()).anyMatch(b -> b.requiresCorrectToolForDrops() && s.isCorrectToolForDrops(b));
    }

    /** The way home instead of the end. */
    private void end(LocalPlayer p, String why) {
        boolean again = visited > 0 && !why.equals(TIME_UP) && !why.equals(GATHERED) && !why.equals(FRUITLESS);
        if (!Modules.HOME.ready(p) || again) {
            park(p, again ? why + " (auch nach dem Heimweg)" : why);
            return;
        }
        errand = why;
        depot.stop(p);
        surface.stop();
        Modules.HOME.go(p, AfkMining::tools, AfkMining::fits);
        Modules.message("AFK-Mining geht heim: " + why);
    }

    private void home(LocalPlayer p) {
        var d = Afk.decide(state(p, true, Afk.FREE_SLOTS, 0, 0, 0), leave.value);
        if (d.action() == Afk.Action.LEAVE) {
            leaving = d.reason();
            return;
        }
        switch (Modules.HOME.step(p, Modules.AUTO_FIGHT.defending() || Modules.SHELTER.running() || Hands.using())) {
            case GOING -> {}
            case FAILED -> {
                boolean inside = Modules.HOME.base() != null && Modules.HOME.base().contains(new com.sxwxbxr.kyrox.core.Zone.Spot(p.getBlockX(), p.getBlockY(), p.getBlockZ(), p.level().dimension().location().getPath()));
                Modules.HOME.stop(p);
                park(p, Modules.HOME.problem());
                standing = inside;
                if (inside) parked = parked.replace("Bewegen öffnet den Bunker.", "Die Figur wartet in der Basis, Bewegen beendet das.");
            }
            case DONE -> {
                if (quarry != null && (errand.equals(GATHERED) || errand.equals(FRUITLESS) || errand.equals(TIME_UP) || errand.equals(Afk.NO_WAY) || errand.equals(Prey.NO_WAY))) {
                    outcome = errand;
                    enabled.value = false;
                    return;
                }
                if (Modules.HOME.only() || errand.equals(TIME_UP) || errand.equals(Afk.NO_WAY)) {
                    park(p, errand + (Modules.HOME.only() ? ", die Figur ist am Heimziel" : ", alles eingelagert"));
                    return;
                }
                visited = HELPED;
                idle = full = restarts = trashWait = detour = drained = toolless = 0;
                place = p.position();
                work();
                Modules.message("AFK-Mining geht weiter");
            }
        }
    }

    private void go(String place) {
        String[] at = place.split(" ");
        if (!BaritoneLink.loaded()) Modules.message("Baritone ist nicht installiert");
        else if (running) Modules.message("Zuerst AFK-Mining ausschalten");
        else if (at.length < 4 || !at[3].equals(MC.level.dimension().location().getPath())) Modules.message("Diese Kiste steht in einer anderen Dimension");
        else {
            BaritoneLink.go(Integer.parseInt(at[0]), Integer.parseInt(at[1]) + 1, Integer.parseInt(at[2]));
            Modules.message("Unterwegs zur Kiste bei " + place);
        }
    }

    private void refuse(String why) {
        enabled.value = false;
        Modules.message("AFK-Mining startet nicht. " + why);
        outcome = why;
        quarry = null;
        prey = null;
    }

    /** Also after a lost connection: it never goes on by itself afterwards. */
    @Override protected void onDisable(LocalPlayer p) {
        enabled.value = false;
        if (!running) return;
        running = false;
        quarry = null;
        prey = null;
        if (p == null) gone = 100;
        depot.stop(p);
        if (Modules.HOME.running()) Modules.HOME.stop(p);
        if (parked != null && p != null && Modules.SHELTER.running() && Modules.SHELTER.stays()) Modules.SHELTER.open();
        parked = null;
        surface.stop();
        restore(before);
        BaritoneLink.stop();
        BaritoneLink.gentle(false);
        BaritoneLink.normal();
    }

    @Override protected void tick(LocalPlayer p) {
        if (!running) return;
        // Another player object: dead and back already, or in another dimension.
        if (!p.isAlive() || p != self) {
            boolean died = !p.isAlive() || self.getHealth() <= 0 || self.level().dimension() == p.level().dimension();
            Kyrox.LOG.info("AFK mining ended: {}", died ? "died" : "in another dimension");
            String by = Modules.MESSAGE.attacker();
            if (died) Modules.MESSAGE.tell(Phone.Event.DEATH, "Gestorben nach #", "Gestorben", by == null ? "AFK-Mining ist beendet." : "Zuletzt getroffen von: " + by + ".");
            else Modules.MESSAGE.tell(Phone.Event.STOPPED, "AFK-Mining gestoppt nach #", "AFK-Mining gestoppt", "Die Figur ist in einer anderen Dimension.");
            enabled.value = false;
            return;
        }
        float share = p.getHealth() / p.getMaxHealth();
        if (share <= LOW && !low) Modules.MESSAGE.tell(Phone.Event.LOW, "Wenig Leben: " + Math.round(p.getHealth()) + " von " + Math.round(p.getMaxHealth()), "Wenig Leben", "AFK-Mining läuft noch.");
        low = share <= LOW || low && share < 2 * LOW;
        if (leave.value && (Modules.SHELTER.failed || before.keySet().stream().anyMatch(m -> m.failed))) {
            leaving = "Eine Schutzfunktion ist ausgefallen";
            return;
        }
        if (parked != null) {
            guard(p);
            return;
        }
        if (Modules.HOME.running()) {
            home(p);
            return;
        }
        boolean rose = surface.running(), rising = surface.step(p);
        // Again and again at the same place means that there is no way on.
        if (rising && !rose) again(p);
        boolean busy = rising || Modules.AUTO_FIGHT.defending() || Modules.SHELTER.running() || Modules.RESTOCK.running() || Hands.using();
        depot.tick(p, chests.value && (!Modules.HOME.ready(p) || Modules.HOME.only()) && free(p) < Afk.FREE_SLOTS && trashWait > 0 && trashWait < TRASHED, busy);
        busy |= depot.running();
        if (!busy) arm(p);
        if (p.position().distanceTo(place) > 3) {
            place = p.position();
            idle = 0;
        } else if (!busy) {
            // Finished or without a path counts faster than standing at a hard block.
            idle += BaritoneLink.working() ? 1 : 10;
        }
        if (outward && !busy && drying == 0 && detour == 0) {
            idle = 0;
            if (!outward(p)) {
                BaritoneLink.gentle(false);
                outward = false;
                park(p, NO_EXIT);
                Zone walls = Modules.HOME.walls();
                // Elsewhere, as in an old mine or on an island, it needs the usual protection.
                if (walls == null || !walls.contains(p.getBlockX(), p.getBlockY(), p.getBlockZ())) return;
                // Shut in by the house already, and leaving the world would be no help.
                standing = true;
                parked = parked.replace("Bewegen öffnet den Bunker.", "Die Figur bleibt stehen, Bewegen beendet das.");
                return;
            }
        }
        if (Modules.RESTOCK.fetching() && (restarts > 1 || !tools(p))) Modules.RESTOCK.giveUp();
        if (!busy && !blocks().equals(mined)) {
            mined = blocks();
            idle = restarts = detour = 0;
            BaritoneLink.stop();
            work();
        }
        BaritoneLink.avoidWater(!p.isInWater());
        soaked = p.isInWater() ? soaked + 1 : Math.min(soaked, 0);
        if (drying > 0 && !busy) {
            drying--;
            boolean out = !p.isInWater() && p.onGround();
            if (out || drying == 0 || drying < DRY - 20 && !BaritoneLink.working()) {
                // No way out: steps of its own, and some time until the next try.
                if (!out) {
                    surface.climb();
                    soaked = -DRY;
                }
                drying = 0;
                BaritoneLink.stop();
                work();
            }
        } else if (soaked > SOAKED && !busy) {
            Kyrox.LOG.info("Leaving the water at {}", p.blockPosition().toShortString());
            soaked = detour = 0;
            drying = DRY;
            BaritoneLink.stop();
            BaritoneLink.dry();
        }
        if (detour > 0 && !busy && (--detour == 0 || detour < DETOUR - 20 && !BaritoneLink.working())) {
            detour = 0;
            BaritoneLink.stop();
            work();
        }
        // Bridges stop before the blocks for the shelter are used up; a step that has begun still takes one or two.
        BaritoneLink.building(Modules.SHELTER.stock(p) > Afk.BUNKER_BLOCKS + 3);
        if (restarts > 0 && (++well > WELL || p.position().distanceTo(trouble) > AWAY)) restarts = 0;
        if (hunting()) {
            // Waiting is part of it; what does not get on is told by the hunt itself.
            idle = 0;
            if (!busy && detour == 0 && drying == 0 && !prey.step(p, java.util.Set.copyOf(open()))) {
                end(p, Prey.NO_WAY);
                return;
            }
        }
        int free = free(p);
        if (visited > 0) visited--;
        if (free > 0) full = 0;
        // With chests there is more time to find a place for one.
        else if (!depot.running() && (!chests.value || Depot.chests(p) + Stores.backpacks(p) == 0 || p.tickCount % 6 == 0)) full++;
        // A shield begins to charge only a while after the last hit.
        drained = Modules.AUTO_FIGHT.uncharged() && !Modules.AUTO_FIGHT.charging() ? drained + 1 : 0;
        if (drained > DRAINED && !busy) {
            end(p, "Die Rüstung hat kaum noch Strom");
            return;
        }
        if (quarry != null) {
            Map<String, Integer> own = Procure.own(p);
            int now = quarry.keySet().stream().mapToInt(id -> own.getOrDefault(id, 0)).sum();
            dry = now > gained ? 0 : dry + 1;
            gained = Math.max(gained, now);
            if (!busy && (complete(p) || dry > NO_GAIN)) {
                end(p, complete(p) ? GATHERED : FRUITLESS);
                return;
            }
        }
        if (minutes.value > 0 && System.currentTimeMillis() - started >= minutes.value * 60000 && !busy) {
            end(p, TIME_UP);
            return;
        }
        boolean tools = tools(p);
        if (tools) toolless = 0;
        var d = Afk.decide(state(p, tools || Modules.RESTOCK.running(), free, full, idle, restarts), leave.value);
        switch (d.action()) {
            case LEAVE -> leaving = d.reason();
            case END -> {
                // Out of a fight with worn tools: first a chance for a new one.
                if (!busy && (tools || !Modules.RESTOCK.now(p) && (!Modules.RESTOCK.active() || ++toolless > 60))) end(p, d.reason());
            }
            case RESTART -> {
                Kyrox.LOG.info("No progress at {}, on {}, in front {}, digging {}: {}", p.blockPosition().toShortString(), MC.level.getBlockState(p.blockPosition().below()),
                        MC.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit ? MC.level.getBlockState(hit.getBlockPos()) + " " + hit.getBlockPos().toShortString() : MC.hitResult, BaritoneLink.digging(), BaritoneLink.describe());
                again(p);
                idle = 0;
                BaritoneLink.stop();
                if (p.isInWater() && restarts % 2 == 1) {
                    surface.climb();
                    work();
                } else {
                    BaritoneLink.leave(p.blockPosition().getX(), p.blockPosition().getY(), p.blockPosition().getZ());
                    detour = DETOUR;
                }
            }
            case TRASH -> {
                if (trashWait-- <= 0 && !busy) {
                    Modules.run("muell", p);
                    trashWait = 100;
                }
            }
            case GO_ON -> trashWait = 0;
        }
    }

    /** Baritone takes the best pickaxe from the backpack into the first slot, and the sword there goes the other way. */
    private static void arm(LocalPlayer p) {
        int from = -1, to = -1;
        double top = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            // The first and the last slot are the ones Baritone swaps with.
            if (i > 0 && i < 8 && !s.isDamageableItem()) to = i;
            if (s.isEmpty() || s.isDamageableItem() && s.getDamageValue() >= s.getMaxDamage() - 10) continue;
            var w = Weapons.melee(p, s);
            double worth = w.damage() / Math.max(10, w.cooldown());
            // Only a clearly better one is worth the change.
            if (worth <= top * (i < 9 ? 1 : 1.25)) continue;
            top = worth;
            from = i;
        }
        if (from >= 9 && to >= 0 && Hands.inventoryFree(p)) Hands.click(p, from, to, ClickType.SWAP);
    }

    private void again(LocalPlayer p) {
        if (restarts++ == 0) trouble = p.position();
        well = 0;
    }

    private Afk.State state(LocalPlayer p, boolean tools, int free, int full, int idle, int restarts) {
        return new Afk.State(Weapons.health(p), threshold.value, Modules.AUTO_FIGHT.losing(), Modules.AUTO_FIGHT.worstHit(), overTime(p), Modules.SHELTER.closed() || Modules.AUTO_FIGHT.savingItself(), totem(p), hadTotem, p.isInLava(),
                p.getAirSupply(), p.getFoodData().getFoodLevel(), Use.meals(p), tools, free, full, idle, restarts);
    }

    /** The work is over, the player stays in the world behind walls and the helpers go on watching. */
    private void park(LocalPlayer p, String why) {
        parked = "AFK-Mining gestoppt um " + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) + ": " + why + ". Bewegen öffnet den Bunker.";
        cause = why;
        tries = 0;
        built = standing = outward = false;
        aside = 0;
        BaritoneLink.gentle(false);
        Kyrox.LOG.info("AFK mining stopped: {}, at {}", why, p.blockPosition().toShortString());
        depot.stop(p);
        BaritoneLink.stop();
        p.displayClientMessage(Component.literal(parked), false);
        untold = UNSURE;
    }

    private void tellEnd(boolean walled) {
        String waits = standing ? "Die Figur wartet in der Basis." : walled ? "Die Figur wartet im Notbunker." : "Die Figur steht ungeschützt da, der Notbunker gelang bisher nicht.";
        if (cause.startsWith(TIME_UP) || cause.startsWith(Afk.NO_WAY)) Modules.MESSAGE.tell(Phone.Event.DONE, "Fertig nach #", "AFK-Mining fertig", cause + ". " + waits);
        else if (cause.startsWith(Afk.FULL_UP)) Modules.MESSAGE.tell(Phone.Event.FULL, "Inventar voll nach #", "Inventar voll", cause + ". " + waits);
        else Modules.MESSAGE.tell(Phone.Event.STOPPED, walled ? "Eingemauert, wartet auf dich" : standing ? "Gestoppt, wartet in der Basis" : "Gestoppt, steht ungeschützt", "AFK-Mining gestoppt", cause + ". " + waits);
    }

    /** The shelter belongs a few blocks away from the base. @return whether it still walks there */
    private boolean stepsAside(LocalPlayer p) {
        Zone walls = Modules.HOME.walls();
        if (walls == null || aside < 0) return false;
        Zone near = walls.grow(3, 3, 3);
        boolean there = !near.dimension().equals(p.level().dimension().location().getPath()) || !near.contains(p.getBlockX(), p.getBlockY(), p.getBlockZ());
        if (!there && aside == 0) {
            BaritoneLink.gentle(true);
            BaritoneLink.outside(near);
        }
        if (!there && ++aside < 200 && (aside < 40 || BaritoneLink.working())) return true;
        if (aside > 0) {
            BaritoneLink.stop();
            BaritoneLink.gentle(false);
        }
        aside = -1;
        return false;
    }

    private void guard(LocalPlayer p) {
        Modules.hold(parked);
        var d = Afk.decide(state(p, true, Afk.FREE_SLOTS, 0, 0, 0), leave.value);
        if (d.action() == Afk.Action.LEAVE) {
            leaving = d.reason();
            return;
        }
        Shelter shelter = Modules.SHELTER;
        // Back again, or the key of the shelter.
        if (Control.playerSteers() || built && !shelter.stays()) {
            enabled.value = false;
            return;
        }
        if (untold > 0 && (standing || shelter.closed() || --untold == 0)) {
            untold = 0;
            tellEnd(shelter.closed());
        }
        if (standing) return;
        if (built && shelter.holding()) return;
        if (built && leave.value) {
            leaving = cause + ", der Notbunker hält nicht";
            return;
        }
        built = false;
        if (shelter.running() || Modules.AUTO_FIGHT.defending()) return;
        if (tries == 0 && stepsAside(p)) return;
        tries++;
        // A moment to land or to finish a step; when it must not leave, again every five seconds.
        if (tries % 100 < 40 && shelter.canBuild(p, true) && !p.isUnderWater() && !p.isInLava()) {
            shelter.stay(p);
            built = true;
            tries = 40;
        } else if (tries > 40 && leave.value) {
            leaving = cause + ", kein Notbunker möglich";
        }
    }

    /** Until the server has noticed that the world was left. */
    private static double overTime(LocalPlayer p) {
        return Damage.overTime(level(p, MobEffects.POISON), level(p, MobEffects.WITHER), p.isOnFire() && !p.hasEffect(MobEffects.FIRE_RESISTANCE), Weapons.health(p), 20);
    }

    private static int level(LocalPlayer p, Holder<MobEffect> effect) {
        var e = p.getEffect(effect);
        return e == null ? 0 : e.getAmplifier() + 1;
    }

    /** After an error in here nobody would watch over the player any more. */
    public void abort() {
        if (running && leave.value) leaving = "Fehler im AFK-Mining";
    }

    /** Whoever was there when the world was left is still there: cover first. */
    private void comeBack(LocalPlayer p) {
        if (++since > 100 || Modules.SHELTER.running() || Control.playerSteers()) {
            back = false;
            surface.stop();
        } else if (!surface.step(p) && Modules.SHELTER.canBuild(p)) {
            var near = Targets.near(p, 16, false, false, false);
            if (near.isEmpty() && !(Weapons.health(p) < p.getMaxHealth() * 0.9)) return;
            Kyrox.LOG.info("Back in the world, taking cover");
            var to = near.isEmpty() ? p.getLookAngle() : near.get(0).position().subtract(p.position());
            Modules.SHELTER.start(p, to.x, to.z, false);
        }
    }

    /** Called after all functions have run, because nothing may touch the player afterwards. */
    public void leaveIfWanted(LocalPlayer p) {
        if (p == null) {
            if (fled) {
                back = true;
                since = 0;
            }
            fled = false;
            // The player leaving by hand needs no message.
            if (gone > 0 && --gone >= 0 && MC.screen instanceof DisconnectedScreen) {
                gone = 0;
                Modules.MESSAGE.tell(Phone.Event.DISCONNECTED, "Verbindung weg nach #", "Verbindung weg", "AFK-Mining ist beendet.");
            }
            return;
        }
        gone = 0;
        if (back) comeBack(p);
        if (leaving == null) return;
        fled = true;
        String why = leaving + " (" + LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")) + ", Leben " + Math.round(p.getHealth()) + ")";
        leaving = null;
        Kyrox.LOG.info("AFK mining left the world: {}, at {}, {}", why, p.blockPosition().toShortString(), Modules.SHELTER.state(p));
        String what = Modules.PROCURE.running() ? "Beschaffen" : "AFK-Mining";
        onDisable(p);
        Modules.MESSAGE.tell(Phone.Event.DISCONNECTED, "Welt verlassen nach #", "Welt verlassen", why + ".");
        Component reason = Component.literal(why);
        boolean local = MC.isLocalServer();
        MC.level.disconnect();
        // The same way the pause menu leaves: the own server saves the world first.
        if (local) MC.disconnect(new net.minecraft.client.gui.screens.GenericMessageScreen(Component.translatable("menu.savingLevel")));
        else MC.disconnect();
        MC.setScreen(new DisconnectedScreen(new TitleScreen(), Component.literal(what + " beendet"), reason));
    }
}
