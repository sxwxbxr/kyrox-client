package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Notes;
import com.sxwxbxr.kyrox.core.Saved;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.modules.AfkMining;
import com.sxwxbxr.kyrox.modules.Anti;
import com.sxwxbxr.kyrox.modules.AntiFall;
import com.sxwxbxr.kyrox.modules.AutoFight;
import com.sxwxbxr.kyrox.modules.Combat;
import com.sxwxbxr.kyrox.modules.Criticals;
import com.sxwxbxr.kyrox.modules.DeathPoint;
import com.sxwxbxr.kyrox.modules.Home;
import com.sxwxbxr.kyrox.modules.Items;
import com.sxwxbxr.kyrox.modules.Jobs;
import com.sxwxbxr.kyrox.modules.Message;
import com.sxwxbxr.kyrox.modules.Movement;
import com.sxwxbxr.kyrox.modules.Procure;
import com.sxwxbxr.kyrox.modules.Profiles;
import com.sxwxbxr.kyrox.modules.Render;
import com.sxwxbxr.kyrox.modules.Restock;
import com.sxwxbxr.kyrox.modules.Shelter;
import com.sxwxbxr.kyrox.modules.Warnings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.loading.FMLPaths;

/** All modules, their tick and the settings file. */
public final class Modules {
    static final String KEYS = "key.category.kyrox.main";
    static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("kyrox.properties");

    public static final Render.Xray XRAY = new Render.Xray();
    public static final Render.Esp ESP = new Render.Esp();
    public static final Render.Fullbright FULLBRIGHT = new Render.Fullbright();
    public static final Module ANTI_CACTUS = new Anti.Flag(Module.Category.ANTI, "anticactus", "AntiCactus");
    public static final Module ANTI_ENTITY_PUSH = new Anti.Flag(Module.Category.ANTI, "antientitypush", "AntiEntityPush");
    public static final Module ANTI_HUNGER = new Anti.Hunger();
    public static final Module ANTI_KNOCKBACK = new Anti.Flag(Module.Category.ANTI, "antiknockback", "AntiKnockback");
    public static final Anti.Loading LOADING = new Anti.Loading();
    public static final Module ANTI_SPAM = new Anti.Flag(Module.Category.ANTI, "antispam", "AntiSpam");
    public static final Module ANTI_WATER_PUSH = new Anti.Flag(Module.Category.ANTI, "antiwaterpush", "AntiWaterPush");
    public static final Module NO_FALL = new Anti.Flag(Module.Category.BEWEGEN, "nofall", "NoFall");
    public static final Movement.Jesus JESUS = new Movement.Jesus();
    public static final Movement.Flight FLIGHT = new Movement.Flight();
    public static final AntiFall ANTI_FALL = new AntiFall();

    public static final Shelter SHELTER = new Shelter();
    public static final AutoFight AUTO_FIGHT = new AutoFight();
    public static final Criticals CRITICALS = new Criticals();
    public static final Combat.Killaura KILLAURA = new Combat.Killaura();
    public static final Combat.Timing TIMING = new Combat.Timing();
    public static final Jobs.Mine MINE = new Jobs.Mine();
    public static final Items.AutoTool AUTO_TOOL = new Items.AutoTool();
    public static final Restock RESTOCK = new Restock();
    public static final Message MESSAGE = new Message();
    public static final DeathPoint DEATH_POINT = new DeathPoint();
    public static final Home HOME = new Home();
    public static final Procure PROCURE = new Procure();
    public static final AfkMining AFK_MINING = new AfkMining();

    public static final List<Module> ALL = List.of(
            XRAY, ESP, FULLBRIGHT,
            new Anti.Afk(), new Anti.Blind(), ANTI_CACTUS, ANTI_ENTITY_PUSH, ANTI_HUNGER, ANTI_KNOCKBACK, ANTI_SPAM, ANTI_WATER_PUSH, new Anti.Wobble(), LOADING,
            new Items.AutoTotem(), AUTO_FIGHT, SHELTER, KILLAURA, new Combat.Multiaura(), new Combat.TpAura(), CRITICALS, TIMING, new Combat.AutoSteal(),
            new Items.AutoEat(), AUTO_TOOL, new Items.Sort(), new Items.Trash(), new Items.Refill(), RESTOCK, PROCURE, new Items.AutoFarm(), new Items.FastBreak(), new Items.FastPlace(), DEATH_POINT, new Warnings(), new Profiles(),
            JESUS, FLIGHT, Movement.Boost.speed(), Movement.Boost.step(), NO_FALL,
            HOME, AFK_MINING, MESSAGE, new Jobs.Go(), MINE, new Jobs.Follow(), new Jobs.Stop(),
            // Last: its steering in the air has to win over everything else.
            ANTI_FALL
    );

    private static final Map<String, List<Module>> NEEDS = Map.ofEntries(Map.entry("CactusMixin", List.of(ANTI_CACTUS)), Map.entry("ChatMixin", List.of(ANTI_SPAM)), Map.entry("EntityMixin", List.of(ANTI_ENTITY_PUSH)),
            Map.entry("LightTextureMixin", List.of(FULLBRIGHT)), Map.entry("LiquidBlockMixin", List.of(JESUS)), Map.entry("LivingEntityMixin", List.of(JESUS)), Map.entry("LocalPlayerMixin", List.of(ANTI_HUNGER, NO_FALL)),
            Map.entry("GameModeMixin", List.of(HOME)), Map.entry("MinecraftMixin", List.of(SHELTER, RESTOCK)), Map.entry("PacketListenerMixin", List.of(ANTI_KNOCKBACK, LOADING)), Map.entry("PlayerMixin", List.of(ANTI_WATER_PUSH, ANTI_FALL)));
    private static boolean checked;

    private Modules() {}

    private static void check() {
        checked = true;
        NEEDS.forEach((mixin, modules) -> {
            if (!MixinCheck.works(mixin)) for (Module m : modules) {
                m.broken = "Does not work in this modpack, another mod changes the same place.";
                Kyrox.LOG.error("{} is not available: {} did not take hold", m.id, mixin);
            }
        });
    }

    private static void failed(Module m, Throwable e) {
        Kyrox.LOG.error("{} switched off after an error", m.id, e);
        m.enabled.value = false;
        m.failed = true;
        message(m.name + " turned off after an error, see log");
        if (m == AFK_MINING) AFK_MINING.abort();
        if (m == PROCURE) try {
            PROCURE.abort(Module.MC.player, "Error, see log");
        } catch (RuntimeException | LinkageError again) {
            Kyrox.LOG.error("{} could not tidy up", m.id, again);
        }
    }

    static void tick(LocalPlayer p) {
        Module.MC = Minecraft.getInstance();
        Hands.tick(p);
        boolean ok = p != null;
        if (ok && Module.MC.level != level) {
            level = Module.MC.level;
            enter(Worlds.id(Module.MC));
        }
        if (ok && !checked) check();
        try {
            if (ok) SHELTER.step(p);
            else SHELTER.reset();
        } catch (RuntimeException | LinkageError e) {
            SHELTER.reset();
            failed(SHELTER, e);
        }
        try {
            if (!ok) PROCURE.abort(null, "the world was left");
            else if (!PROCURE.failed) PROCURE.step(p);
        } catch (RuntimeException | LinkageError e) {
            failed(PROCURE, e);
        }
        try {
            if (ok && HOME.broken == null) HOME.survey(p);
        } catch (RuntimeException | LinkageError e) {
            failed(HOME, e);
        }
        boolean ours = AFK_MINING.enabled.value || HOME.running() || PROCURE.running() || BaritoneLink.ours();
        // Commands the player types into Baritone only keep off the base itself.
        BaseGuard.set(HOME.walls(), ours ? HOME.margin() : null, HOME.field(), ok && (ours || BaritoneLink.working()), PROCURE.running());
        try {
            if (ok && !MESSAGE.failed) MESSAGE.count(p);
        } catch (RuntimeException | LinkageError e) {
            failed(MESSAGE, e);
        }
        for (Module m : ALL) {
            while (m.key.consumeClick()) if (ok) pressed(m, p);
            try {
                boolean on = ok && m.enabled.value && !m.action && m.broken == null;
                if (on) m.failed = false;
                if (on != m.active) {
                    m.active = on;
                    if (on) m.onEnable(p);
                    else m.onDisable(p);
                }
                if (on) m.tick(p);
            } catch (RuntimeException | LinkageError e) {
                failed(m, e);
            }
        }
        BaritoneLink.setPause(Hands.using() || fighting() || AUTO_FIGHT.holdsJob() || SHELTER.running() || AFK_MINING.storing() || ANTI_FALL.rescuing() || RESTOCK.running());
        BaritoneLink.ownTools(ok && AUTO_TOOL.assigned());
        if (ok) BaritoneLink.resume(p.getX(), p.getY(), p.getZ());
        AFK_MINING.watch(p);
        AFK_MINING.leaveIfWanted(p);
    }

    public static void run(String action, LocalPlayer p) {
        byId(action).run(p);
    }

    public static Module byId(String id) {
        return ALL.stream().filter(m -> m.id.equals(id)).findFirst().orElseThrow();
    }

    private static void pressed(Module m, LocalPlayer p) {
        if (m.action) {
            m.run(p);
        } else {
            toggle(m);
            message(m.broken != null ? m.name + ": " + m.broken : m.name + (m.enabled.value ? " on" : " off"));
            save();
        }
    }

    /** By the player, with the key or in the menu. */
    static void toggle(Module m) {
        m.enabled.value = !m.enabled.value && m.broken == null;
        AFK_MINING.chosen(m);
    }

    public static void message(String text) {
        Hud.notice(text);
    }

    public static void hold(String text) {
        Hud.hold(text);
    }

    /** Version whose menu was open last. */
    private static String seen = "";

    /** The menu points at the notes until it was open once after an update. */
    static boolean newVersion() {
        return !seen.equals(Notes.all().get(0).id());
    }

    static void versionSeen() {
        seen = Notes.all().get(0).id();
    }

    static void load() {
        Properties stored = read(FILE);
        Ui.calm = Boolean.parseBoolean(stored.getProperty("menue.ruhig"));
        // A new installation has nothing to compare with.
        seen = stored.isEmpty() ? Notes.all().get(0).id() : stored.getProperty("menue.version", "");
        for (Module m : ALL) {
            m.enabled.load(stored.getProperty(m.id + ".an"));
            for (Setting<?> s : m.settings) {
                String key = m.id + "." + s.key, value = stored.getProperty(key);
                if (!s.perWorld) s.load(value);
                else if (value != null) older.put(key, value);
            }
        }
        // Never starts by itself after a crash.
        AFK_MINING.enabled.value = false;
    }

    public static void save() {
        // The world first: what it took over may leave the common file only once it is stored there.
        if (world != null && saveWorld()) older.clear();
        Properties out = new Properties();
        out.setProperty("menue.ruhig", String.valueOf(Ui.calm));
        out.setProperty("menue.version", seen);
        for (Module m : ALL) {
            out.setProperty(m.id + ".an", String.valueOf(AFK_MINING.own(m)));
            for (Setting<?> s : m.settings) if (!s.perWorld) out.setProperty(m.id + "." + s.key, s.save());
        }
        older.forEach(out::setProperty);
        write(FILE, out);
    }

    private static boolean saveWorld() {
        Properties here = new Properties();
        for (Module m : ALL) for (Setting<?> s : m.settings) if (s.perWorld && !s.save().isEmpty()) here.setProperty(m.id + "." + s.key, s.save());
        Path file = file("welt");
        return here.isEmpty() && !Files.exists(file) || write(file, here);
    }

    /** Was one for all worlds before 0.3, now belongs to the first world that is entered. */
    private static final java.util.Map<String, String> older = new java.util.HashMap<>();
    private static Object level;
    /** The world the player is in, null when it cannot be told apart from others. */
    private static String world;

    /** A dimension of the same world changes nothing. */
    static void enter(String id) {
        if (java.util.Objects.equals(id, world)) return;
        // What it has ordered belongs to the world before.
        PROCURE.abort(Module.MC.player, "the world was changed");
        world = id;
        Properties stored = kept("welt");
        for (Module m : ALL) for (Setting<?> s : m.settings) if (s.perWorld) {
            s.reset();
            String key = m.id + "." + s.key;
            s.load(stored.getProperty(key, id == null ? null : older.get(key)));
        }
        HOME.moved();
        PROCURE.moved();
        if (id != null && !older.isEmpty()) save();
    }

    public static boolean known() {
        return world != null;
    }

    private static Path file(String kind) {
        return FILE.resolveSibling("kyrox-" + kind + "-" + world + ".properties");
    }

    /** What was stored for this world, nothing for an unknown one. */
    public static Properties kept(String kind) {
        return world == null ? new Properties() : read(file(kind));
    }

    public static void keep(String kind, Properties values) {
        if (world != null) write(file(kind), values);
    }

    public static Properties read(Path file) {
        Properties out = new Properties();
        try {
            Saved.read(file, out);
        } catch (IOException e) {
            Kyrox.LOG.warn("Cannot read all of {}, it stays as a copy beside it", file, e);
        }
        return out;
    }

    /** @return false when the old file is still there */
    public static boolean write(Path file, Properties values) {
        try {
            Saved.write(file, values, "Kyrox Client");
            return true;
        } catch (IOException e) {
            Kyrox.LOG.warn("Cannot write {}", file, e);
            return false;
        }
    }

    public static Path profile(String name) {
        return FILE.resolveSibling("kyrox-profil-" + name + ".properties");
    }

    /** Not in a profile: places, which belong to a world, and texts, such as the address for the phone. */
    private static boolean apart(Setting<?> s) {
        return s.perWorld || s.byHand || s instanceof Setting.Spot || s instanceof Setting.Text || s instanceof Setting.Press || s instanceof Setting.Places;
    }

    /** Everything that belongs to a profile. AFK mining never starts by itself, so its switch does not. */
    public static Properties store() {
        Properties out = new Properties();
        for (Module m : ALL) {
            if (!m.action && m != AFK_MINING) out.setProperty(m.id + ".an", String.valueOf(AFK_MINING.own(m)));
            for (Setting<?> s : m.settings) if (!apart(s)) out.setProperty(m.id + "." + s.key, s.save());
        }
        return out;
    }

    /** What the profile does not know stays as it is. @return false when it is empty */
    public static boolean apply(Properties stored) {
        if (stored.isEmpty()) return false;
        for (Module m : ALL) {
            String on = stored.getProperty(m.id + ".an");
            if (!m.action && m != AFK_MINING && on != null) {
                m.enabled.load(on);
                AFK_MINING.chosen(m);
            }
            for (Setting<?> s : m.settings) if (!apart(s)) s.load(stored.getProperty(m.id + "." + s.key));
        }
        save();
        return true;
    }

    /** Baritone and the own digging have to wait: every swing at a block takes the charge of the next hit away. */
    public static boolean fighting() {
        return AUTO_FIGHT.defending() || ALL.stream().anyMatch(m -> m instanceof Combat.Aura && ((Combat.Aura) m).fighting());
    }
}
