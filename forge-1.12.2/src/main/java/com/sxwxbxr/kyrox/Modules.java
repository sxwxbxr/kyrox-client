package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Notes;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.modules.AfkMining;
import com.sxwxbxr.kyrox.modules.Anti;
import com.sxwxbxr.kyrox.modules.AntiFall;
import com.sxwxbxr.kyrox.modules.AutoFight;
import com.sxwxbxr.kyrox.modules.Combat;
import com.sxwxbxr.kyrox.modules.Criticals;
import com.sxwxbxr.kyrox.modules.Items;
import com.sxwxbxr.kyrox.modules.Jobs;
import com.sxwxbxr.kyrox.modules.Movement;
import com.sxwxbxr.kyrox.modules.Render;
import com.sxwxbxr.kyrox.modules.Restock;
import com.sxwxbxr.kyrox.modules.Shelter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraftforge.fml.common.Loader;

/** All modules, their tick and the settings file. */
public final class Modules {
    static final String KEYS = "key.category.kyrox.main";
    static final Path FILE = Loader.instance().getConfigDir().toPath().resolve("kyrox.properties");

    public static final Render.Xray XRAY = new Render.Xray();
    public static final Render.Esp ESP = new Render.Esp();
    public static final Render.Fullbright FULLBRIGHT = new Render.Fullbright();
    public static final Module ANTI_CACTUS = new Anti.Flag(Module.Category.ANTI, "anticactus", "AntiCactus");
    public static final Module ANTI_ENTITY_PUSH = new Anti.EntityPush();
    public static final Module ANTI_HUNGER = new Anti.Hunger();
    public static final Module ANTI_KNOCKBACK = new Anti.Flag(Module.Category.ANTI, "antiknockback", "AntiKnockback");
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
    public static final Items.AutoTool AUTO_TOOL = new Items.AutoTool();
    public static final Jobs.Mine MINE = new Jobs.Mine();
    public static final AfkMining AFK_MINING = new AfkMining();
    public static final Restock RESTOCK = new Restock();

    public static final List<Module> ALL = List.of(
            XRAY, ESP, FULLBRIGHT,
            new Anti.Afk(), new Anti.Blind(), ANTI_CACTUS, ANTI_ENTITY_PUSH, ANTI_HUNGER, ANTI_KNOCKBACK, ANTI_SPAM, ANTI_WATER_PUSH, new Anti.Wobble(),
            new Items.AutoTotem(), AUTO_FIGHT, SHELTER, KILLAURA, new Combat.Multiaura(), new Combat.TpAura(), CRITICALS, TIMING, new Combat.AutoSteal(),
            new Items.AutoEat(), AUTO_TOOL, new Items.Sort(), new Items.Trash(), new Items.Refill(), RESTOCK, new Items.AutoFarm(), new Items.FastBreak(), new Items.FastPlace(),
            JESUS, FLIGHT, new Movement.Speed(), new Movement.Step(), NO_FALL,
            AFK_MINING, new Jobs.Go(), MINE, new Jobs.Follow(), new Jobs.Stop(),
            // Last: its steering in the air has to win over everything else.
            ANTI_FALL
    );

    private Modules() {}

    private static void failed(Module m, Throwable e) {
        Kyrox.LOG.error("{} switched off after an error", m.id, e);
        m.enabled.value = false;
        m.failed = true;
        message(m.name + " nach einem Fehler ausgeschaltet, siehe Log");
        if (m == AFK_MINING) AFK_MINING.abort();
    }

    static void tick(EntityPlayerSP p) {
        Module.MC = Minecraft.getMinecraft();
        Hands.tick(p);
        boolean ok = p != null;
        try {
            if (ok) SHELTER.step(p);
            else SHELTER.reset();
        } catch (RuntimeException | LinkageError e) {
            SHELTER.reset();
            failed(SHELTER, e);
        }
        for (Module m : ALL) {
            while (m.key.isPressed()) if (ok) pressed(m, p);
            try {
                boolean on = ok && m.enabled.value && !m.action;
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
        if (BaritoneLink.loaded()) RlLink.stillBlocks();
        BaritoneLink.setPause(Hands.using() || fighting() || AUTO_FIGHT.holdsJob() || SHELTER.running() || AFK_MINING.storing() || ANTI_FALL.rescuing() || RESTOCK.running());
        BaritoneLink.ownTools(ok && AUTO_TOOL.assigned());
        if (ok) RlLink.sneakingEyes(p);
        if (ok) BaritoneLink.resume(p.posX, p.posY, p.posZ);
        AFK_MINING.leaveIfWanted(p);
    }

    public static void run(String action, EntityPlayerSP p) {
        byId(action).run(p);
    }

    public static Module byId(String id) {
        return ALL.stream().filter(m -> m.id.equals(id)).findFirst().orElseThrow();
    }

    private static void pressed(Module m, EntityPlayerSP p) {
        if (m.action) {
            m.run(p);
        } else {
            m.enabled.value = !m.enabled.value;
            message(m.name + (m.enabled.value ? " an" : " aus"));
            save();
        }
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
            for (Setting<?> s : m.settings) s.load(stored.getProperty(m.id + "." + s.key));
        }
        // A crash must not leave the brightness of the game raised.
        var options = Minecraft.getMinecraft().gameSettings;
        if (options.gammaSetting > 1 && !FULLBRIGHT.enabled.value) options.gammaSetting = 1;
        // Never starts by itself after a crash.
        AFK_MINING.enabled.value = false;
    }

    public static void save() {
        Properties out = new Properties();
        out.setProperty("menue.ruhig", String.valueOf(Ui.calm));
        out.setProperty("menue.version", seen);
        for (Module m : ALL) {
            out.setProperty(m.id + ".an", m.enabled.save());
            for (Setting<?> s : m.settings) out.setProperty(m.id + "." + s.key, s.save());
        }
        write(FILE, out);
    }

    public static Properties read(Path file) {
        Properties out = new Properties();
        if (Files.exists(file)) {
            try (var in = Files.newBufferedReader(file)) {
                out.load(in);
            } catch (IOException | IllegalArgumentException e) {
                Kyrox.LOG.warn("Cannot read {}", file, e);
            }
        }
        return out;
    }

    public static void write(Path file, Properties values) {
        try (var out = Files.newBufferedWriter(file)) {
            values.store(out, "Kyrox Client");
        } catch (IOException e) {
            Kyrox.LOG.warn("Cannot write {}", file, e);
        }
    }

    /** Baritone and the own digging have to wait: every swing at a block takes the charge of the next hit away. */
    public static boolean fighting() {
        return AUTO_FIGHT.defending() || ALL.stream().anyMatch(m -> m instanceof Combat.Aura && ((Combat.Aura) m).fighting());
    }
}
