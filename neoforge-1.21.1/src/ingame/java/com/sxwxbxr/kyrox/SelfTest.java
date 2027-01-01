package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Zone;
import com.mojang.logging.LogUtils;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/** Drives a real single player game with -Dkyrox.selftest=menu,basic,... and logs SELFTEST lines. Not part of the released jar. */
@Mod(value = "kyrox", dist = Dist.CLIENT)
public final class SelfTest {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Minecraft MC() { return Minecraft.getInstance(); }
    /** Address of the own local test server, null for a single player world. */
    private static final String SERVER = System.getProperty("kyrox.selftest.server");
    private int failed;
    /** Counted at the respawn, because an immediate one hides the death from every later look at the player. */
    private static volatile int deaths;
    /** Folder of the single player world, to open it again after the player has left it. */
    private static String world;

    public SelfTest() {
        String parts = System.getProperty("kyrox.selftest");
        if (parts == null) return;
        count();
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.Clone.class, e -> deaths++);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.ClientTickEvent.Post.class, e -> watchHealth());
        Thread t = new Thread(() -> play(Arrays.asList(parts.split(","))), "kyrox-selftest");
        t.setDaemon(true);
        t.start();
        Thread stop = new Thread(SelfTest::watch, "kyrox-selftest-stop");
        stop.setDaemon(true);
        stop.start();
    }

    /** Closes the game properly once the file selftest.stop appears, and logs which screen is open while starting. */
    private static void watch() {
        try {
            String last = "";
            while (!java.nio.file.Files.exists(java.nio.file.Path.of("selftest.stop"))) {
                Thread.sleep(500);
                Minecraft mc = MC();
                String now = mc == null ? "none" : mc.screen + " / " + mc.getOverlay();
                now = now.replaceAll("@[0-9a-f]+", "");
                if (!now.equals(last) && (mc == null || mc.level == null)) LOG.info("SELFTEST screen {}", last = now);
            }
            LOG.info("SELFTEST asked to stop");
            MC().execute(MC()::stop);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private interface Step { void run() throws Exception; }

    private void play(List<String> parts) {
        try {
            until(() -> MC() != null && MC().screen instanceof TitleScreen && MC().getOverlay() == null, 480);
            on(() -> {
                MC().options.pauseOnLostFocus = false;
                MC().options.hideGui = false;
                size(1600, 900);
                // AFK mining needs caves and ores, everything else the flat floor.
                if (SERVER == null) MC().createWorldOpenFlows().createFreshLevel("kyrox-test-" + System.currentTimeMillis(),
                        new LevelSettings("Kyrox Client-Test", GameType.SURVIVAL, false, Difficulty.NORMAL, true, new net.minecraft.world.level.GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1, false, false), r -> r.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET).getHolderOrThrow(parts.stream().anyMatch(x -> x.startsWith("afk")) ? WorldPresets.NORMAL : WorldPresets.FLAT).value().createWorldDimensions(), MC().screen);
            });
            LOG.info("SELFTEST window visible: {}, focused: {}, master volume: {}", get(() -> org.lwjgl.glfw.GLFW.glfwGetWindowAttrib(MC().getWindow().getWindow(), org.lwjgl.glfw.GLFW.GLFW_VISIBLE)),
                    get(() -> MC().isWindowActive()), get(() -> MC().options.getSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER)));
            if (SERVER != null) rejoin();
            until(() -> MC().player != null && MC().level != null && MC().screen == null, 600);
            sleep(60);
            for (String c : List.of("gamerule doMobSpawning false", "gamerule doDaylightCycle false", "gamerule doWeatherCycle false",
                    "gamerule keepInventory true", "gamerule doImmediateRespawn true", "time set noon", "weather clear")) cmd(c);
            check("every function is available", Modules.ALL.stream().allMatch(m -> m.broken == null), Modules.ALL.stream().filter(m -> m.broken != null).map(m -> m.id).toList() + " " + System.getProperty("kyrox.mixins"));
            part(parts, "replay", () -> replay(5, "creeper", "witch"));
            part(parts, "replaywitch", () -> replay(20, "witch"));
            part(parts, "witchdeath", this::witchdeath);
            part(parts, "menu", this::menu);
            part(parts, "power", this::power);
            part(parts, "network", this::network);
            part(parts, "draconic", this::draconic);
            part(parts, "notes", this::notes);
            part(parts, "basic", this::basic);
            part(parts, "items", this::items);
            part(parts, "farm", this::farm);
            part(parts, "sorts", this::sorts);
            part(parts, "loading", this::loading);
            part(parts, "curios", this::curios);
            part(parts, "losing", this::losing);
            part(parts, "auras", this::auras);
            part(parts, "axe", this::axe);
            part(parts, "tools", this::tools);
            part(parts, "shield", this::shield);
            part(parts, "creepers", this::creepers);
            part(parts, "leaps", this::leaps);
            part(parts, "jobpause", this::jobpause);
            part(parts, "criticals", this::criticals);
            part(parts, "hunger", this::hunger);
            part(parts, "backpack", this::backpack);
            part(parts, "wornbag", this::wornBag);
            part(parts, "haulhome", this::haulHome);
            part(parts, "restock", this::restock);
            part(parts, "timing", this::timing);
            part(parts, "bunker", this::bunker);
            part(parts, "fight", this::fight);
            part(parts, "look", this::look);
            part(parts, "baritone", this::baritone);
            part(parts, "rest", this::rest);
            part(parts, "again", this::again);
            part(parts, "sight", this::sight);
            part(parts, "input", this::input);
            part(parts, "tactics", this::tactics);
            part(parts, "group", this::group);
            part(parts, "flight", this::flight);
            part(parts, "walls", this::walls);
            part(parts, "through", this::through);
            part(parts, "bridge", this::bridge);
            part(parts, "antifall", this::antifall);
            part(parts, "chests", this::chests);
            part(parts, "lake", this::lake);
            part(parts, "siege", this::siege);
            part(parts, "guest", this::guest);
            part(parts, "crowd", this::crowd);
            part(parts, "leak", this::leak);
            part(parts, "crowdfull", () -> crowd(100));
            part(parts, "crowdempty", () -> crowd(0));
            part(parts, "helpers", this::helpers);
            part(parts, "deathmap", this::deathmap);
            part(parts, "worlds", this::worlds);
            part(parts, "upgrade", this::upgrade);
            part(parts, "rim", this::rim);
            part(parts, "procure", this::procure);
            part(parts, "away", this::away);
            part(parts, "sources", this::sources);
            part(parts, "fields", this::fields);
            part(parts, "hunt", () -> hunt(List.of("unmarked", "in the base", "bones", "string and iron", "walled off", "stopped", "moved into the base", "only the right ones", "dead", "left", "followed 1", "night")));
            part(parts, "followed", () -> hunt(List.of("followed 1", "stopped", "dead", "left", "followed 2")));
            part(parts, "strings", () -> hunt(List.of("string and iron", "string and iron", "string and iron", "string and iron")));
            part(parts, "orders", () -> orders(List.of("player", "wall", "own choice", "weak start", "weak", "totem", "danger", "on the way", "shooter")));
            part(parts, "dusk", () -> hunt(List.of("night")));
            part(parts, "den", () -> hunt(List.of("den 1", "den 2", "den 3")));
            part(parts, "disks", this::disks);
            part(parts, "patterns", this::patterns);
            part(parts, "making", this::making);
            part(parts, "indoors", this::indoors);
            part(parts, "survey", this::survey);
            part(parts, "miniature", this::miniature);
            part(parts, "cables", this::cables);
            part(parts, "machines", this::machines);
            part(parts, "largehouse", this::largeHouse);
            part(parts, "home", () -> home(parts.contains("long") ? 30 : 10));
            part(parts, "park", this::park);
            part(parts, "haul", this::haul);
            part(parts, "phone", this::phone);
            part(parts, "dive", this::dive);
            part(parts, "flooded", this::flooded);
            part(parts, "fire", this::fire);
            part(parts, "arm", this::arm);
            part(parts, "ledge", this::ledge);
            part(parts, "snipe", () -> snipe(false));
            part(parts, "weak", () -> snipe(true));
            part(parts, "below", () -> snipe(false, 5));
            part(parts, "witch", this::witch);
            part(parts, "flee", this::flee);
            part(parts, "pair", this::pair);
            part(parts, "arrows", this::arrows);
            part(parts, "back", this::back);
            part(parts, "fetch", this::fetch);
            part(parts, "blast", this::blast);
            part(parts, "parklong", () -> besieged(Integer.getInteger("kyrox.selftest.parkminutes", 10)));
            part(parts, "afkbase", this::practice);
            part(parts, "afkforeign", this::foreign);
            part(parts, "afktrample", this::trample);
            part(parts, "afkshort", () -> afk(1, 2, 0));
            part(parts, "afkchests", () -> { crowded = true; afk(2, 12, 0); });
            part(parts, "afkcheck", () -> afk(4, 3, 0));
            part(parts, "afkone", () -> afk(1, 4, 8));
            part(parts, "afkstress", () -> afk(4, 3, 20));
            part(parts, "afkalone", () -> alone(Integer.getInteger("kyrox.selftest.minutes", 65), false));
            part(parts, "wet", this::wet);
            part(parts, "afkhard", () -> alone(Integer.getInteger("kyrox.selftest.minutes", 65), true));
            part(parts, "afk", () -> afk(4, 30, 0));
            if (SERVER != null && parts.contains("stopserver")) cmd("stop");
        } catch (Throwable e) {
            LOG.error("SELFTEST aborted", e);
            failed++;
        }
        LOG.info("SELFTEST done, {} failed", failed);
        if (Boolean.getBoolean("kyrox.selftest.stay")) return;
        MC().execute(MC()::stop);
    }

    private void part(List<String> parts, String name, Step s) {
        if (!parts.contains(name)) return;
        // A time limit left by another part would end the orders of this one.
        set("afkmining", "minuten", 0.0);
        LOG.info("SELFTEST part {}", name);
        try {
            int before = deaths;
            if (!name.startsWith("afk")) reset();
            s.run();
            LOG.info("SELFTEST deaths in {}: {}", name, deaths - before);
        } catch (Throwable e) {
            LOG.error("SELFTEST FAIL part {}", name, e);
            failed++;
        }
        back(name);
    }

    // ---- Tools ----

    /** Leaving a world drops every waiting task, so a lost one is asked again. */
    private static <T> T get(Supplier<T> s) {
        while (true) {
            var begun = new java.util.concurrent.atomic.AtomicBoolean();
            var f = MC().submit(() -> { begun.set(true); return s.get(); });
            try {
                // A disconnect drops waiting tasks, so one that never began is sent again.
                while (true) try {
                    return f.get(5, java.util.concurrent.TimeUnit.SECONDS);
                } catch (java.util.concurrent.TimeoutException e) {
                    if (!begun.get() && f.cancel(false)) break;
                }
            } catch (InterruptedException | java.util.concurrent.ExecutionException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private static void on(Runnable r) { get(() -> { r.run(); return true; }); }

    private static float seen = 20;
    private static final Map<String, Integer> TIME = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.ArrayDeque<String> SLOTS = new java.util.ArrayDeque<>();

    /** Every loss of health with its cause while mining unattended. */
    private static void watchHealth() {
        LocalPlayer p = p();
        if (p == null || !m("afkmining").active() && !m("autofight").active()) return;
        TIME.merge(Modules.SHELTER.running() ? "bunker" : Modules.AUTO_FIGHT.defending() ? Modules.AUTO_FIGHT.status().replaceAll("  S .*", "")
                : Hands.using() ? "eating" : baritone.api.BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing() ? "mining" : "thinking", 1, Integer::sum);
        float now = p.getHealth();
        if (now < seen) {
            var by = p.getLastDamageSource();
            LOG.info("SELFTEST hurt {} -> {} by {}{}, bunker {} closed {}, fight: {}, near {}, at {}, charge {}, hand {}, ground {}, baritone pathing {} breaking {}, slots last second {}", seen, now, by == null ? "?" : by.getMsgId(), by == null || by.getEntity() == null ? "" : " of " + by.getEntity().getType().toShortString(),
                    Modules.SHELTER.running(), Modules.SHELTER.closed(), Modules.AUTO_FIGHT.status(),
                    Targets.near(p, 10, false, false, false).stream().map(e -> e.getType().toShortString() + String.format(" %.1f", Targets.distance(p, e))).toList(), p.blockPosition().toShortString(),
                    p.getAttackStrengthScale(0), p.getMainHandItem().getItem(), p.onGround(), baritone.api.BaritoneAPI.getProvider().getPrimaryBaritone().getPathingBehavior().isPathing(),
                    baritone.api.BaritoneAPI.getProvider().getPrimaryBaritone().getInputOverrideHandler().isInputForcedDown(baritone.api.utils.input.Input.CLICK_LEFT), SLOTS);
        }
        SLOTS.add(p.getInventory().selected + "/" + p.getAttackStrengthScale(0));
        if (SLOTS.size() > 20) SLOTS.removeFirst();
        seen = now;
    }
    private static void sleep(int ticks) throws InterruptedException { Thread.sleep(ticks * 50L); }
    private static void size(int w, int h) { org.lwjgl.glfw.GLFW.glfwSetWindowSize(MC().getWindow().getWindow(), w, h); }
    private static LocalPlayer p() { return MC().player; }

    private static boolean until(BooleanSupplier done, int seconds) throws InterruptedException {
        long end = System.currentTimeMillis() + seconds * 1000L;
        while (System.currentTimeMillis() < end) {
            if (MC() != null && get(done::getAsBoolean)) return true;
            Thread.sleep(50);
        }
        return false;
    }

    private void check(String name, boolean ok, Object detail) {
        if (!ok) failed++;
        LOG.info("SELFTEST {} {}: {}", ok ? "ok  " : "FAIL", name, detail);
    }

    private static void join() {
        if (SERVER == null) {
            on(() -> MC().createWorldOpenFlows().openWorld(world, () -> {}));
            return;
        }
        on(() -> net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new TitleScreen(), MC(), net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(SERVER),
                new net.minecraft.client.multiplayer.ServerData("Testserver", SERVER, net.minecraft.client.multiplayer.ServerData.Type.OTHER), false, null));
    }

    /** After a kick the next part starts with a new connection. */
    private void back(String after) {
        try {
            if (get(() -> MC().player != null)) return;
            check("still connected after " + after, false, get(() -> String.valueOf(MC().screen)));
            on(() -> Modules.ALL.forEach(m -> { if (!m.action) m.enabled.value = false; }));
            if (SERVER == null) return;
            sleep(40);
            join();
            until(() -> MC().player != null && MC().level != null && MC().screen == null, 60);
            sleep(40);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void cmd(String c) {
        if (SERVER != null) {
            on(() -> p().connection.sendCommand(c));
            try { sleep(2); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return;
        }
        var server = MC().getSingleplayerServer();
        server.submit(() -> server.getCommands().performPrefixedCommand(server.getPlayerList().getPlayers().get(0).createCommandSourceStack()
                .withPermission(4).withSuppressedOutput(), c)).join();
    }

    private static Module m(String id) { return Modules.ALL.stream().filter(m -> m.id.equals(id)).findFirst().orElseThrow(); }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void set(String id, String key, Object v) {
        on(() -> ((Setting) m(id).settings.stream().filter(s -> s.key.equals(key)).findFirst().orElseThrow()).value = v);
    }

    private static void turn(String id, boolean on) throws InterruptedException {
        on(() -> m(id).enabled.value = on);
        sleep(4);
    }

    /** Empty flat place, healthy player with nothing on, everything off. */
    private void reset() throws InterruptedException {
        on(() -> {
            Modules.ALL.forEach(m -> { if (!m.action) m.enabled.value = false; });
            MC().setScreen(null);
        });
        sleep(4);
        cmd("kill @e[type=!player]");
        cmd("gamemode survival @p");
        // Some packs put the first spawn high in the air.
        cmd("spawnpoint @p 0 -60 0");
        cmd("clear @p");
        cmd("effect clear @p");
        cmd("fill -24 -61 -24 24 -61 24 grass_block");
        cmd("fill -24 -60 -24 24 -52 24 air");
        cmd("tp @p 0.5 -60 0.5 0 0");
        cmd("effect give @p instant_health 1 10 true");
        cmd("effect give @p saturation 1 10 true");
        sleep(20);
        cmd("kill @e[type=item]");
        cmd("effect clear @p");
        sleep(5);
    }

    private static void equip(boolean shield) throws InterruptedException {
        cmd("item replace entity @p armor.head with iron_helmet");
        cmd("item replace entity @p armor.chest with iron_chestplate");
        cmd("item replace entity @p armor.legs with iron_leggings");
        cmd("item replace entity @p armor.feet with iron_boots");
        cmd("item replace entity @p hotbar.0 with diamond_sword");
        cmd("item replace entity @p hotbar.1 with diamond_pickaxe");
        cmd("item replace entity @p hotbar.2 with cooked_beef 16");
        cmd("item replace entity @p hotbar.3 with cobblestone 64");
        cmd("item replace entity @p hotbar.4 with golden_apple 4");
        if (shield) cmd("item replace entity @p weapon.offhand with shield");
        sleep(10);
    }

    private static int count(String item) {
        Item i = BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(item));
        return get(() -> p().getInventory().countItem(i));
    }

    private static long alive(String type) {
        return get(() -> {
            long n = 0;
            for (Entity e : MC().level.entitiesForRendering())
                if (e instanceof LivingEntity l && l.isAlive() && BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals(type)) n++;
            return n;
        });
    }

    private static void shot(String name) throws InterruptedException {
        sleep(12);
        on(() -> Screenshot.grab(MC().gameDirectory, "hc-" + name + ".png", MC().getMainRenderTarget(), c -> {}));
        sleep(4);
    }

    // ---- Parts ----

    /** Only the pictures of the notes, and that a saved setting survives while the hint goes away. */
    private void notes() throws Exception {
        MenuScreen[] screen = new MenuScreen[1];
        java.nio.file.Path file = Modules.FILE;
        set("autofight", "schildvorlauf", 0.5);
        on(() -> {
            Modules.save();
            if (!java.nio.file.Files.exists(file)) throw new IllegalStateException(file + " is missing");
            var old = Modules.read(file);
            old.remove("menue.version");
            Modules.write(file, old);
            Modules.load();
        });
        check("hint after an update", get(Modules::newVersion), "");
        on(() -> MC().setScreen(screen[0] = new MenuScreen()));
        sleep(10);
        click("notes");
        sleep(10);
        check("a click opens the notes", get(() -> screen[0].notesAt()).startsWith("0 "), get(() -> screen[0].notesAt()));
        shot("notes-clicked");
        // The newest notes can be too short to scroll.
        click("version.2");
        sleep(3);
        int[] row = zone("version.1");
        on(() -> { mouse(row[0] + row[2] * 3.0, row[1] + row[3] / 2.0); });
        sleep(3);
        on(() -> { for (int i = 0; i < 5; i++) screen[0].mouseScrolled(0, 0, 0, -1); });
        check("the wheel scrolls the text", !get(() -> screen[0].notesAt()).endsWith(" 0"), get(() -> screen[0].notesAt()));
        click("version.2");
        check("a click changes the version and starts at its top", get(() -> screen[0].notesAt()).equals("2 0"), get(() -> screen[0].notesAt()));
        key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        check("escape closes only the notes", get(() -> MC().screen == screen[0] && screen[0].notesAt().startsWith("-1 ")), "");
        on(() -> MC().setScreen(screen[0] = new MenuScreen()));
        shot("notes-hint");
        on(() -> screen[0].showNotes(0, 0));
        shot("notes-newest");
        on(() -> screen[0].showNotes(0, 1e4));
        shot("notes-values");
        on(() -> screen[0].showNotes(2, 0));
        shot("notes-older");
        on(() -> {
            size(854, 480);
            screen[0].showNotes(0, 0);
        });
        shot("notes-small");
        on(() -> {
            size(1600, 900);
            MC().setScreen(null);
            Modules.load();
        });
        check("hint gone after the menu", !get(Modules::newVersion), "");
        check("saved shield lead stays", get(() -> Modules.AUTO_FIGHT.settings.stream().anyMatch(x -> x.key.equals("schildvorlauf") && x.save().startsWith("0.5"))), "");
    }

    private void menu() throws Exception {
        MenuScreen[] screen = new MenuScreen[1];
        on(() -> {
            m("fullbright").enabled.value = true;
            m("autofight").enabled.value = true;
            m("autototem").enabled.value = true;
            MC().setScreen(screen[0] = new MenuScreen());
        });
        for (var c : Module.Category.values()) {
            on(() -> screen[0].show(c, null));
            shot("menu-" + c.name().toLowerCase());
        }
        for (var page : MenuScreen.Page.values()) {
            on(() -> screen[0].show(page));
            shot("page-" + page.name().toLowerCase());
        }
        on(() -> screen[0].show(Module.Category.KAMPF, m("autofight")));
        shot("panel-autofight");
        sleep(6);
        check("rare settings are folded away", !shown("set.schildvorlauf") && shown("set.schild"), "");
        click("panel.advanced");
        sleep(6);
        check("a click unfolds them", shown("set.schildvorlauf"), "");
        shot("panel-advanced");
        click("panel.advanced");
        sleep(6);
        check("another click folds them", !shown("set.schildvorlauf"), "");
        on(() -> screen[0].show(Module.Category.BARITONE, m("heimkehr")));
        sleep(6);
        check("only what is still needed is left of the base", shown("set.start") && shown("set.oben") && shown("set.unten") && !shown("set.koordinaten") && !shown("set.wegpunkte") && !shown("set.lager1") && !shown("set.feld1"), "");
        shot("panel-base-advanced");
        set("heimkehr", "koordinaten", "3 -57 0");
        sleep(6);
        check("coordinates of an earlier version can still be taken out", shown("set.koordinaten"), "");
        set("heimkehr", "koordinaten", "");
        for (String word : List.of("chest room", "waypoint", "corner")) check("the search leads to nothing that is gone: " + word, get(() -> {
            try {
                var hit = MenuScreen.class.getDeclaredMethod("hit", Module.class);
                var field = MenuScreen.class.getDeclaredField("search");
                hit.setAccessible(true);
                field.setAccessible(true);
                field.set(screen[0], word);
                Object found = hit.invoke(screen[0], m("heimkehr"));
                field.set(screen[0], "");
                return found == null;
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }), "");
        on(() -> screen[0].show(Module.Category.SEHEN, m("xray")));
        shot("panel-xray");
        on(() -> screen[0].show(Module.Category.BARITONE, m("abbauen")));
        shot("panel-abbauen");
        set("afkmining", "kistenorte", new java.util.ArrayList<>(List.of("-1 -60 4 overworld", "-2 -60 7 overworld")));
        on(() -> screen[0].show(Module.Category.BARITONE, m("afkmining")));
        shot("panel-afkmining");
        int before = get(() -> MC().options.guiScale().get());
        int[][] windows = {{854, 480}, {1280, 720}, {1920, 1080}};
        for (int scale = 1; scale <= 4; scale++) for (int[] w : windows) {
            int s = scale;
            on(() -> {
                MC().options.guiScale().set(s);
                size(w[0], w[1]);
                screen[0].show(Module.Category.ALLTAG, null);
            });
            sleep(6);
            shot("scale" + s + "-" + w[0]);
        }
        on(() -> {
            size(854, 480);
            screen[0].show(Module.Category.KAMPF, m("autofight"));
        });
        shot("small-panel");
        on(() -> {
            MC().options.guiScale().set(before);
            size(1600, 900);
        });
    }

    private void basic() throws Exception {
        turn("fullbright", true);
        cmd("setblock 3 -63 5 diamond_ore");
        cmd("setblock 2 -63 6 iron_ore");
        cmd("setblock -3 -60 5 chest");
        cmd("summon zombie -1 -60 8 {NoAI:1b,Silent:1b,ArmorItems:[{},{},{},{id:\"minecraft:stone_button\"}]}");
        cmd("tp @p 0.5 -60 0.5 0 25");
        turn("xray", true);
        turn("esp", true);
        sleep(60);
        shot("xray-esp");
        turn("xray", false);
        turn("esp", false);
        cmd("kill @e[type=zombie]");

        turn("nofall", true);
        cmd("tp @p 0.5 -40 0.5");
        sleep(60);
        check("nofall 20 blocks", get(() -> p().getHealth()) >= 20, get(() -> p().getHealth()));
        turn("nofall", false);

        turn("antiknockback", true);
        cmd("summon zombie 2 -60 0.5 {NoAI:1b,Tags:[\"k\"],ArmorItems:[{},{},{},{id:\"minecraft:stone_button\"}]}");
        sleep(5);
        double x = get(() -> p().getX());
        cmd("damage @p 1 minecraft:mob_attack by @e[tag=k,limit=1]");
        sleep(15);
        check("antiknockback", Math.abs(get(() -> p().getX()) - x) < 0.05, get(() -> p().getX()) - x);
        turn("antiknockback", false);
        cmd("kill @e[type=zombie]");

        turn("antiblind", true);
        turn("antiwobble", true);
        cmd("effect give @p blindness 20");
        cmd("effect give @p nausea 20");
        sleep(20);
        shot("antiblind");
        cmd("effect clear @p");

        turn("anticactus", true);
        cmd("setblock 1 -61 0 sand");
        for (int h = -60; h < -57; h++) cmd("setblock 1 " + h + " 0 cactus");
        cmd("effect give @p instant_health 1 5 true");
        sleep(10);
        // Walked into, because the game itself pushes out whoever is set down inside.
        cmd("tp @p 0.5 -60 0.5 -90 0");
        on(() -> MC().options.keyUp.setDown(true));
        sleep(40);
        on(() -> MC().options.keyUp.setDown(false));
        check("anticactus", get(() -> p().getHealth() >= 20 && p().getX() > 0.6 && p().getX() < 1), get(() -> p().getHealth() + " at " + p().position()));
        turn("anticactus", false);
        cmd("fill 1 -60 0 1 -58 0 air");

        cmd("fill -4 -61 3 4 -61 12 water");
        cmd("tp @p 0.5 -60 1.5 0 0");
        turn("jesus", true);
        on(() -> MC().options.keyUp.setDown(true));
        sleep(30);
        double y = get(() -> p().getY());
        check("jesus walks on water", y > -60.3 && get(() -> p().getZ()) > 4, get(() -> p().position().toString()));
        on(() -> MC().options.keyUp.setDown(false));
        turn("jesus", false);

        reset();
        cmd("fill -4 -60 6 4 -60 9 stone");
        turn("step", true);
        turn("speed", true);
        on(() -> MC().options.keyUp.setDown(true));
        double z = get(() -> p().getZ());
        sleep(20);
        double way = get(() -> p().getZ()) - z;
        check("step climbs a block", until(() -> p().getY() > -59.1, 3), get(() -> p().position().toString()));
        check("speed is faster than walking (4.3 blocks/s)", way > 5, way);
        on(() -> MC().options.keyUp.setDown(false));
        turn("step", false);
        turn("speed", false);

        cmd("tp @p 0.5 -50 0.5");
        turn("flight", true);
        sleep(60);
        check("flight stays up", get(() -> p().getY()) > -52, get(() -> p().getY()));
        turn("flight", false);
        sleep(60);
    }

    private void items() throws Exception {
        cmd("give @p totem_of_undying");
        turn("autototem", true);
        check("autototem fills the offhand", until(() -> p().getOffhandItem().is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING), 5), "");
        turn("autototem", false);
        cmd("clear @p");

        cmd("give @p cooked_beef 5");
        cmd("effect give @p hunger 6 200 true");
        sleep(130);
        int food = get(() -> p().getFoodData().getFoodLevel());
        turn("autoeat", true);
        check("autoeat", until(() -> p().getFoodData().getFoodLevel() > food, 10), "from " + food + " to " + get(() -> p().getFoodData().getFoodLevel()));
        turn("autoeat", false);

        reset();
        cmd("setblock 0 -60 2 chest{Items:[{Slot:0b,id:\"minecraft:diamond\",count:5},{Slot:13b,id:\"minecraft:gold_ingot\",count:7}]}");
        turn("autosteal", true);
        sleep(5);
        on(() -> MC().gameMode.useItemOn(p(), InteractionHand.MAIN_HAND, new BlockHitResult(new Vec3(0.5, -59.5, 2), Direction.NORTH, new BlockPos(0, -60, 2), false)));
        sleep(40);
        check("autosteal", count("diamond") == 5 && count("gold_ingot") == 7, count("diamond") + " diamonds, " + count("gold_ingot") + " gold");
        turn("autosteal", false);
        on(() -> p().closeContainer());

        reset();
        cmd("item replace entity @p inventory.3 with dirt 10");
        cmd("item replace entity @p inventory.20 with dirt 10");
        cmd("item replace entity @p inventory.9 with stone 5");
        sleep(10);
        on(() -> m("sortieren").run(p()));
        sleep(60);
        check("sort merges stacks", get(() -> p().getInventory().items.stream().filter(s -> !s.isEmpty()).count()) == 2, "");

        farm();
    }

    private void farm() throws Exception {
        reset();
        cmd("fill -2 -61 -2 2 -61 2 farmland[moisture=7]");
        cmd("fill -2 -60 -2 2 -60 2 wheat[age=7]");
        cmd("setblock 0 -60 0 air");
        cmd("give @p wheat_seeds 4");
        turn("autofarm", true);
        sleep(120);
        boolean planted = until(() -> crops0(false) >= 20, 15);
        check("autofarm harvests and plants", crops(true) == 0 && (planted || count("wheat_seeds") == 0), count("wheat_seeds") + " seeds left, " + crops(true) + " ripe left, " + crops(false) + " planted, " + count("wheat") + " wheat collected, on the ground " + get(() -> MC().level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p().getBoundingBox().inflate(12)).stream().map(e -> e.getItem().getCount() + " " + e.getItem().getItem()).sorted().toList()));
        turn("autofarm", false);
    }

    /** Two sorts side by side: each place gets back what grew there, although the other seed lies first. */
    private void sorts() throws Exception {
        reset();
        cmd("fill -2 -61 -2 2 -61 2 farmland[moisture=7]");
        cmd("fill -2 -60 -2 -1 -60 2 wheat[age=7]");
        cmd("fill 1 -60 -2 2 -60 2 carrots[age=7]");
        cmd("give @p carrot 64");
        cmd("give @p wheat_seeds 64");
        turn("autofarm", true);
        until(() -> crops0(false) >= 25, 20);
        turn("autofarm", false);
        long wrong = get(() -> BlockPos.betweenClosedStream(-2, -60, -2, 2, -60, 2).filter(b -> b.getX() != 0)
                .filter(b -> !MC().level.getBlockState(b).is(b.getX() < 0 ? net.minecraft.world.level.block.Blocks.WHEAT : net.minecraft.world.level.block.Blocks.CARROTS)).count());
        check("autofarm keeps the sorts apart", wrong == 0 && crops(false) >= 20, wrong + " wrong, " + crops(false) + " planted");

        // A plant without an item, as some mods have it.
        reset();
        cmd("fill -2 -61 -2 2 -61 2 farmland[moisture=7]");
        cmd("fill -2 -60 -2 2 -60 2 wheat[age=7]");
        cmd("give @p wheat_seeds 64");
        var item = net.minecraft.world.level.block.Block.class.getDeclaredField("item");
        item.setAccessible(true);
        item.set(net.minecraft.world.level.block.Blocks.WHEAT, net.minecraft.world.item.Items.AIR);
        try {
            turn("autofarm", true);
            until(() -> crops0(false) >= 25, 20);
            turn("autofarm", false);
        } finally { item.set(net.minecraft.world.level.block.Blocks.WHEAT, null); }
        check("autofarm plants again without a known seed", crops(false) >= 20, crops(false) + " planted");
    }

    /** The game hangs after joining as in a big pack while the player withers. */
    private void loading() throws Exception {
        var ticks = MC().getSingleplayerServer() == null ? null : MC().getSingleplayerServer().tickRateManager();
        if (ticks != null) {
            turn("ladeschutz", true);
            on(() -> Modules.LOADING.login(p().getId()));
            check("own world stands still", until(ticks::isFrozen, 1), "");
            check("own world goes on", until(() -> !ticks.isFrozen(), 5), "");
            // Left over from a world that was closed while it stood still.
            var stopped = Modules.LOADING.getClass().getDeclaredField("stopped");
            stopped.setAccessible(true);
            for (boolean on : new boolean[] {true, false}) {
                turn("ladeschutz", on);
                stopped.setBoolean(Modules.LOADING, true);
                cmd("tick freeze");
                on(() -> Modules.LOADING.login(p().getId()));
                sleep(50);
                turn("ladeschutz", !on);
                turn("ladeschutz", false);
                sleep(10);
                check("own /tick freeze stays, protection " + on, ticks.isFrozen(), "");
                cmd("tick unfreeze");
            }
            return;
        }
        long[] hang = {0};
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.LoggingIn.class, e -> {
            try { Thread.sleep(hang[0]); } catch (InterruptedException x) { Thread.currentThread().interrupt(); }
        });
        for (String round : new String[] {"off", "hurt", "hearts"}) {
            boolean leaves = round.equals("hurt");
            reset();
            turn("ladeschutz", !round.equals("off"));
            cmd("gamerule naturalRegeneration false");
            if (round.equals("hearts")) {
                // 40 health that fall to 20 without a blow while the game hangs.
                cmd("effect give @p health_boost 7 4");
                cmd("effect give @p instant_health 1 10");
                check("40 health before", until(() -> p().getHealth() == 40, 2), get(() -> p().getHealth()));
            // 2 damage a second except for the first 3 seconds, so nobody dies in the control round.
            } else cmd("effect give @p wither 9 2");
            on(() -> p().connection.getConnection().disconnect(net.minecraft.network.chat.Component.literal("loading test")));
            until(() -> MC().player == null, 10);
            hang[0] = 12000;
            join();
            sleep(20);
            until(() -> MC().player != null || MC().screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen, 120);
            sleep(60);
            String screen = leftBecause();
            check(round + (leaves ? ": leaves while the game hangs" : ": stays"), leaves == screen.contains("Loading Protection"), screen + ", player " + get(() -> p() != null));
            hang[0] = 0;
            if (get(() -> p() == null)) rejoin();
            float left = get(() -> p().getHealth());
            cmd("gamerule naturalRegeneration true");
            check(round + ": health afterwards", switch (round) { case "off" -> left > 0 && left <= 10; case "hurt" -> left > 0; default -> left == 20; }, left);
        }
    }

    private static long crops(boolean ripe) { return get(() -> crops0(ripe)); }

    private static long crops0(boolean ripe) {
        long n = 0;
        for (BlockPos b : BlockPos.betweenClosed(-2, -60, -2, 2, -60, 2)) {
            var s = MC().level.getBlockState(b);
            if (s.getBlock() instanceof net.minecraft.world.level.block.CropBlock c && c.isMaxAge(s) == ripe) n++;
        }
        return n;
    }

    private void curios() throws Exception {
        reset();
        set("warnungen", "nutzungen", 30.0);
        Hud.notice("-");
        turn("warnungen", true);
        // The back slot takes only tagged items, which the one of vanilla is not.
        cmd("curios replace curio 0 @p with elytra[damage=402]");
        sleep(20);
        check("warns about an Elytra in a Curios slot", notice().endsWith(": 29 uses"), notice());
        turn("warnungen", false);
        for (String totem : List.of("avaritia:infinity_totem", "artifacts:chorus_totem")) {
            reset();
            cmd("curios clear @p");
            cmd("give @p " + totem);
            cmd("give @p totem_of_undying");
            sleep(20);
            Item item = BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(totem));
            check("got " + totem, count(totem) == 1, "");
            turn("autototem", true);
            sleep(60);
            boolean worn = get(() -> CuriosLink.wears(p(), i -> i.is(item)));
            check("autototem wears or holds " + totem, worn || get(() -> !p().getOffhandItem().isEmpty()), "worn " + worn + ", offhand " + get(() -> p().getOffhandItem().toString()));
            cmd("item replace entity @p inventory.3 with dirt 10");
            sleep(10);
            on(() -> m("sortieren").run(p()));
            sleep(40);
            check("sorting leaves Curios alone", get(() -> CuriosLink.wears(p(), i -> i.is(item))) == worn, "");
            cmd("curios clear @p");
            check("offhand is filled once nothing is worn", until(() -> !p().getOffhandItem().isEmpty(), 5), get(() -> p().getOffhandItem().toString()));
        }
    }

    /** Three zombies against somebody almost dead without armour. */
    private void losing() throws Exception {
        for (boolean blocks : new boolean[] {true, false}) {
            reset();
            cmd("item replace entity @p hotbar.0 with wooden_sword");
            cmd("item replace entity @p hotbar.2 with cooked_beef 16");
            if (blocks) cmd("item replace entity @p hotbar.3 with cobblestone 64");
            cmd("time set midnight");
            for (int i = 0; i < 3; i++) cmd("summon zombie " + (i * 2 - 2) + " -60 " + (blocks ? 3 : 7) + " {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
            cmd("damage @p " + (blocks ? 17 : 14) + " minecraft:magic");
            sleep(5);
            turn("autofight", true);
            boolean[] built = new boolean[1];
            int before = deaths;
            java.util.Set<String> seen = new java.util.LinkedHashSet<>();
            until(() -> {
                built[0] |= Modules.SHELTER.running();
                seen.add(Modules.AUTO_FIGHT.status().replaceAll("  .*", ""));
                return deaths > before;
            }, 25);
            check(blocks ? "losing with blocks builds a shelter" : "losing without blocks survives 25 s", deaths == before && (built[0] || !blocks),
                    "health " + get(() -> p().getHealth()) + ", zombies left " + alive("zombie") + ", reasons " + seen);
            if (get(() -> !p().isAlive())) { on(() -> p().respawn()); sleep(40); }
            turn("autofight", false);
            on(Modules.SHELTER::reset);
            cmd("time set noon");
        }
    }

    private void auras() throws Exception {
        for (String aura : List.of("killaura", "multiaura", "tpaura")) {
            reset();
            equip(false);
            boolean far = aura.equals("tpaura");
            for (int i = 0; i < 3; i++) cmd("summon zombie " + (i - 1) * 1.5 + " -60 " + (far ? 7 : 2.5) + " {NoAI:1b,ArmorItems:[{},{},{},{id:\"minecraft:stone_button\"}]}");
            cmd("summon villager -1.5 -60 -1.5 {NoAI:1b}");
            cmd("summon cow 1.5 -60 -1.5 {NoAI:1b}");
            cmd("summon wolf 0 -60 -2 {NoAI:1b,Owner:[I;0,0,0,1]}");
            sleep(10);
            long start = System.currentTimeMillis();
            turn(aura, true);
            boolean dead = until(() -> alive0("zombie") == 0, 25);
            check(aura, dead && alive("villager") == 1 && alive("cow") == 1 && alive("wolf") == 1,
                    String.format("%.1f s, zombies %d, villager %d, cow %d, wolf %d", (System.currentTimeMillis() - start) / 1000.0, alive("zombie"), alive("villager"), alive("cow"), alive("wolf")));
            turn(aura, false);
        }
    }

    /** Which hotbar item lands the hits, with a tool beside the weapon that is quicker but weaker. */
    /** Blows of mobs at the player as the server counts them: kept off by the shield, landed, and the health they took. */
    private static final java.util.concurrent.atomic.AtomicInteger BLOCKED = new java.util.concurrent.atomic.AtomicInteger(), LANDED = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile double damage;

    /** Blocks the server saw broken, as "block tool". */
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> BROKEN = new java.util.concurrent.ConcurrentHashMap<>();

    private static void count() {
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.event.level.BlockEvent.BreakEvent.class, e -> {
            if (e.getPlayer() instanceof net.minecraft.server.level.ServerPlayer p) BROKEN.merge(BuiltInRegistries.BLOCK.getKey(e.getState().getBlock()).getPath() + " " + BuiltInRegistries.ITEM.getKey(p.getMainHandItem().getItem()).getPath(), 1, Integer::sum);
        });
        var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        bus.addListener(net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent.class, e -> {
            if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer && e.getDamageSource().getDirectEntity() instanceof LivingEntity && e.getBlocked() && e.getBlockedDamage() > 0) BLOCKED.incrementAndGet();
        });
        bus.addListener(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post.class, e -> {
            if (!(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer) || e.getNewDamage() <= 0) return;
            damage += e.getNewDamage();
            if (!(e.getSource().getDirectEntity() instanceof LivingEntity by)) return;
            LANDED.incrementAndGet();
            var to = by.position().subtract(e.getEntity().position());
            double angle = Math.abs(net.minecraft.util.Mth.wrapDegrees(Math.toDegrees(Math.atan2(-to.x, to.z)) - e.getEntity().getYHeadRot()));
            LOG.info("SELFTEST blow landed: {} ticks of blocking, {} degrees off, {} blocks away", e.getEntity().getTicksUsingItem(), Math.round(angle), String.format("%.2f", to.horizontalDistance()));
        });
    }

    /** Two walkers at a time until fifty blows were struck. */
    private void shield() throws Exception {
        equip(true);
        cmd("item replace entity @p hotbar.0 with wooden_sword");
        set("autofight", "mutauto", false);
        set("autofight", "mut", 1.0);
        cmd("time set midnight");
        BLOCKED.set(0);
        LANDED.set(0);
        turn("autofight", true);
        long start = System.currentTimeMillis();
        int before = deaths, ticks = 0, up = 0, killed = -2;
        while (BLOCKED.get() + LANDED.get() < 50 && System.currentTimeMillis() - start < 300000) {
            long here = alive("zombie");
            for (long i = here; i < 2; i++) {
                cmd("summon zombie " + (i * 6 - 3) + " -60 7 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
                killed++;
            }
            cmd("effect give @p instant_health 1 2 true");
            for (int i = 0; i < 20; i++) {
                if (get(() -> Modules.AUTO_FIGHT.defending())) {
                    ticks++;
                    if (get(() -> Hands.isShield(p().getUseItem()))) up++;
                }
                sleep(1);
            }
        }
        int kept = BLOCKED.get(), hit = LANDED.get();
        double seconds = (System.currentTimeMillis() - start) / 1000.0;
        check("shield against walkers", kept + hit >= 50 && kept >= 0.6 * (kept + hit), String.format("%d of %d blows blocked = %.0f %%, shield up %.0f %% of the fight, %d killed in %.0f s, deaths %d",
                kept, kept + hit, 100.0 * kept / Math.max(1, kept + hit), 100.0 * up / Math.max(1, ticks), killed, seconds, deaths - before));
        turn("autofight", false);
        set("autofight", "mutauto", true);
        cmd("time set noon");
    }

    /** Lit creepers in a small room, where running does not help. */
    private void creepers() throws Exception {
        for (String side : new String[] {"front", "side", "behind"}) {
            double sum = 0, worst = 0;
            int died = 0;
            for (int run = 0; run < 10; run++) {
                reset();
                equip(true);
                cmd("fill -4 -61 -4 5 -56 5 obsidian");
                cmd("fill -3 -60 -3 4 -56 4 air");
                sleep(5);
                turn("autofight", true);
                damage = 0;
                int before = deaths;
                cmd("summon creeper " + (side.equals("side") ? "3.3 -60 0.5" : side.equals("front") ? "0.5 -60 3.3" : "0.5 -60 -2.3") + " {ignited:1b}");
                until(() -> alive0("creeper") > 0, 3);
                until(() -> alive0("creeper") == 0, 6);
                sleep(10);
                double lost = deaths > before ? Math.max(20, damage) : damage;
                died += deaths - before;
                sum += lost;
                worst = Math.max(worst, lost);
                turn("autofight", false);
            }
            check("creeper from " + side, worst < 1, String.format("%.1f damage on average, worst %.1f, deaths %d of 10", sum / 10, worst, died));
        }
        cmd("fill -4 -61 -4 5 -56 5 air");
        reset();
    }

    /** With Criticals on nobody has to jump. */
    private void leaps() throws Exception {
        for (boolean on : new boolean[] {true, false}) {
            reset();
            equip(false);
            cmd("item replace entity @p hotbar.0 with wooden_sword");
            set("autofight", "mutauto", false);
            set("autofight", "mut", 1.0);
            cmd("time set midnight");
            turn("criticals", on);
            turn("autofight", true);
            int jumps = 0, killed = 0;
            boolean ground = true;
            for (int i = 0; i < 6; i++) {
                cmd("summon zombie 0 -60 7 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
                sleep(5);
                long end = System.currentTimeMillis() + 15000;
                while (alive("zombie") > 0 && System.currentTimeMillis() < end) {
                    boolean now = get(() -> p().onGround());
                    if (ground && !now && get(() -> p().getDeltaMovement().y > 0.2)) jumps++;
                    ground = now;
                    sleep(1);
                }
                if (alive("zombie") == 0) killed++;
                cmd("effect give @p instant_health 1 2 true");
            }
            double share = get(() -> Modules.CRITICALS.share());
            check("jumps with Criticals " + (on ? "on" : "off"), killed == 6 && (on ? jumps == 0 : jumps > 0), jumps + " jumps, " + killed + " killed, critical share " + share);
        }
        set("autofight", "mutauto", true);
        cmd("time set noon");
    }

    /** Baritone's keys and the way walked while somebody attacks, and the wait afterwards. */
    private void jobpause() throws Exception {
        if (!BaritoneLink.loaded()) { check("baritone is installed", false, ""); return; }
        equip(true);
        for (int i = 0; i < 28; i++) cmd("setblock " + (i % 7 * 3 - 9) + " -60 " + (8 + i / 7 * 3) + " diamond_ore");
        set("abbauen", "bloecke", new java.util.ArrayList<>(java.util.Arrays.asList("minecraft:diamond_ore")));
        cmd("time set midnight");
        turn("autofight", true);
        on(() -> m("abbauen").run(p()));
        check("job begins", until(() -> drives(), 20), "");
        for (int run = 1; run <= 3; run++) {
            until(() -> drives(), 20);
            cmd("execute at @p run summon zombie ~3 ~ ~4 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
            until(() -> alive0("zombie") > 0, 3);
            boolean again = run == 3;
            int driving = 0, seen = 0;
            long near = 0, gone = 0, end = System.currentTimeMillis() + 40000;
            while (System.currentTimeMillis() < end) {
                boolean drives = get(() -> drives());
                boolean enemy = get(() -> alive0("zombie") > 0 && nearest() < 7);
                long now = System.currentTimeMillis();
                if (enemy) {
                    if (near == 0) near = now;
                    gone = 0;
                    // Half a second to bring a step to its end.
                    if (now - near > 500) {
                        seen++;
                        if (drives) driving++;
                    }
                } else if (near > 0 && alive("zombie") == 0) {
                    if (gone == 0) gone = now;
                    if (again && now - gone > 1500) {
                        again = false;
                        cmd("execute at @p run summon zombie ~3 ~ ~4 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
                        near = gone = 0;
                        sleep(5);
                    }
                    if (drives) break;
                }
                sleep(1);
            }
            double wait = gone == 0 ? -1 : (System.currentTimeMillis() - gone) / 1000.0;
            check("baritone stands still in a fight, run " + run, seen > 0 && driving == 0 && wait >= 2.5 && wait < 6, String.format("%d of %d ticks driven with an enemy near, on again %.1f s after the last one", driving, seen, wait));
        }
        turn("autofight", false);
        on(BaritoneLink::stop);
        cmd("time set noon");
    }

    private static double nearest() {
        double d = 99;
        for (Entity e : MC().level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.monster.Zombie) d = Math.min(d, p().distanceTo(e));
        return d;
    }

    /** Baritone presses one of its keys. */
    private static boolean drives() {
        var b = baritone.api.BaritoneAPI.getProvider().getPrimaryBaritone().getInputOverrideHandler();
        for (var i : baritone.api.utils.input.Input.values()) if (b.isInputForcedDown(i)) return true;
        return false;
    }

    private static int broken(String block, String tool) {
        return BROKEN.entrySet().stream().filter(e -> e.getKey().startsWith(block + " ") && (tool == null || e.getKey().equals(block + " " + tool))).mapToInt(java.util.Map.Entry::getValue).sum();
    }

    /** @return worn uses of the first tool of this kind, -1 without one */
    private static int worn(String item) {
        return get(() -> {
            for (int i = 0; i < 36; i++) {
                var s = p().getInventory().getItem(i);
                if (BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().equals(item)) return s.getDamageValue();
            }
            return -1;
        });
    }

    private void toolSet(String iron) throws Exception {
        reset();
        cmd("item replace entity @p hotbar.0 with diamond_sword");
        cmd("item replace entity @p hotbar.1 with diamond_pickaxe");
        cmd("item replace entity @p hotbar.2 with iron_axe");
        cmd("item replace entity @p hotbar.3 with diamond_axe");
        cmd("item replace entity @p hotbar.4 with iron_shovel");
        cmd("item replace entity @p hotbar.5 with diamond_shovel");
        if (iron != null) cmd("item replace entity @p inventory.4 with " + iron);
        cmd("item replace entity @p weapon.offhand with shield");
        cmd("item replace entity @p inventory.20 with bread 32");
        BROKEN.clear();
        sleep(10);
    }

    private static final String[] MINED = {"stone", "deepslate", "iron_ore", "deepslate_diamond_ore", "oak_log", "gravel"};

    /** @param each number of every kind */
    private void field(int each) {
        for (int i = 0; i < MINED.length * each; i++) cmd("setblock " + (i % 10 - 5) + " " + (-60 + i / 10 % 2) + " " + (4 + i / 20 * 2) + " " + MINED[i % MINED.length]);
        List<String> ids = new java.util.ArrayList<>();
        for (String m : MINED) ids.add("minecraft:" + m);
        set("abbauen", "bloecke", ids);
    }

    private boolean mined(int each, int seconds) throws Exception {
        return until(() -> java.util.Arrays.stream(MINED).allMatch(m -> broken(m, null) >= each), seconds);
    }

    private void assign(String stone, String ore, String wood, String earth) {
        String[][] all = {{"stein", stone}, {"erze", ore}, {"holz", wood}, {"erde", earth}};
        for (String[] a : all) set("autotool", a[0], a[1]);
    }

    private void tools() throws Exception {
        String iron = "minecraft:iron_pickaxe", diamond = "minecraft:diamond_pickaxe";
        toolSet("iron_pickaxe");
        assign(iron, diamond, "minecraft:iron_axe", "minecraft:iron_shovel");
        MenuScreen[] screen = new MenuScreen[1];
        on(() -> {
            MC().setScreen(screen[0] = new MenuScreen());
            screen[0].show(Module.Category.ALLTAG, m("autotool"));
        });
        shot("panel-autotool");
        on(() -> screen[0].showTools("stein"));
        shot("tools");
        on(() -> MC().setScreen(null));

        // 102 blocks, with a fight in between.
        field(17);
        turn("autofight", true);
        on(() -> m("abbauen").run(p()));
        until(() -> broken("stone", null) + broken("iron_ore", null) >= 6, 40);
        // Read while the job runs: this Baritone gives it up once nothing is left.
        boolean own = get(() -> baritone.api.BaritoneAPI.getSettings().assumeExternalAutoTool.value);
        cmd("execute at @p run summon zombie ~3 ~ ~3 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
        boolean done = mined(17, 240);
        sleep(5);
        int soft = broken("stone", "iron_pickaxe") + broken("deepslate", "iron_pickaxe"), ores = broken("iron_ore", "diamond_pickaxe") + broken("deepslate_diamond_ore", "diamond_pickaxe");
        check("every block with its tool", done && soft == 34 && ores == 34 && broken("oak_log", "iron_axe") == 17 && broken("gravel", "iron_shovel") == broken("gravel", null), new java.util.TreeMap<>(BROKEN).toString());
        check("wear of the pickaxes", worn("iron_pickaxe") == soft && worn("diamond_pickaxe") == ores, "iron " + worn("iron_pickaxe") + ", diamond " + worn("diamond_pickaxe") + ", sword " + worn("diamond_sword"));
        check("the zombie died", alive("zombie") == 0, "");
        on(BaritoneLink::stop);
        sleep(5);
        check("baritone's setting is back", own && !get(() -> baritone.api.BaritoneAPI.getSettings().assumeExternalAutoTool.value), "");
        turn("autofight", false);

        for (String[] c : new String[][] {{"missing", null}, {"nearly broken", "iron_pickaxe[damage=243]"}}) {
            toolSet(c[1]);
            field(3);
            on(() -> m("abbauen").run(p()));
            done = mined(3, 60);
            check("chosen tool is " + c[0], done && broken("stone", "diamond_pickaxe") == 3 && broken("oak_log", "iron_axe") == 3, new java.util.TreeMap<>(BROKEN).toString());
            on(BaritoneLink::stop);
        }

        toolSet("iron_pickaxe");
        assign("", iron, "", "");
        cmd("setblock 0 -60 4 obsidian");
        cmd("setblock 2 -60 4 iron_ore");
        set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:obsidian", "minecraft:iron_ore")));
        on(() -> m("abbauen").run(p()));
        until(() -> broken("obsidian", null) == 1 && broken("iron_ore", null) == 1, 60);
        check("too weak for obsidian", broken("obsidian", "diamond_pickaxe") == 1 && broken("iron_ore", "iron_pickaxe") == 1, new java.util.TreeMap<>(BROKEN).toString());
        on(BaritoneLink::stop);

        // Two of the same kind, only the enchantment differs; by hand with AutoTool.
        toolSet(null);
        cmd("item replace entity @p hotbar.6 with diamond_pickaxe[enchantments={levels:{\"minecraft:fortune\":3}}]");
        sleep(5);
        String fortune = get(() -> com.sxwxbxr.kyrox.modules.Items.AutoTool.describe(p(), p().getInventory().getItem(6)));
        assign("", fortune, "", "");
        cmd("setblock 0 -59 2 iron_ore");
        cmd("tp @p 0.5 -60 0.5 0 20");
        turn("autotool", true);
        sleep(5);
        dig(true);
        until(() -> broken("iron_ore", null) == 1, 10);
        dig(false);
        check("tells enchantments apart", broken("iron_ore", null) == 1 && get(() -> p().getInventory().getItem(6).getDamageValue()) == 1, fortune);
        assign("", "", "", "");
    }

    private void axe() throws Exception {
        List<List<String>> kits = List.of(List.of("minecraft:iron_pickaxe", "minecraft:stone_axe"),
                List.of("minecraft:stone_axe", "minecraft:iron_pickaxe", "minecraft:iron_shovel"),
                List.of("minecraft:iron_pickaxe", "minecraft:iron_axe", "minecraft:iron_sword"),
                List.of("allthemodium:alloy_paxel", "minecraft:iron_pickaxe"),
                List.of("justdirethings:celestigem_paxel", "justdirethings:celestigem_pickaxe", "minecraft:iron_axe"),
                List.of("silentgear:paxel", "minecraft:iron_pickaxe", "minecraft:stone_axe"));
        for (List<String> kit : kits) {
            if (kit.stream().anyMatch(i -> !BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.parse(i)))) continue;
            for (String mode : List.of("killaura", "killaura autotool", "multiaura", "tpaura", "autofight")) {
                reset();
                for (int i = 0; i < kit.size(); i++) cmd("item replace entity @p hotbar." + i + " with " + kit.get(i));
                for (int i = 0; i < 3; i++) cmd("summon zombie " + (i - 1) * 1.5 + " -60 " + (mode.equals("tpaura") ? 7 : 2.5) + " {NoAI:1b,ArmorItems:[{},{},{},{id:\"minecraft:stone_button\"}]}");
                on(() -> p().getInventory().selected = 0);
                boolean digs = mode.endsWith("autotool");
                if (digs) {
                    cmd("fill -3 -61 -3 3 -61 3 obsidian");
                    cmd("tp @p 0.5 -60 0.5 0 90");
                }
                sleep(30);
                // Without armour three zombies are a reason to run, which is not the question here.
                set("autofight", "mutauto", false);
                set("autofight", "mut", 1.0);
                for (String m : mode.split(" ")) turn(m, true);
                long start = System.currentTimeMillis();
                int switches = 0, slot = get(() -> p().getInventory().selected);
                double left = 60;
                Map<String, Integer> hits = new java.util.TreeMap<>();
                while (left > 0 && System.currentTimeMillis() - start < 20000) {
                    if (digs) dig(true);
                    int now = get(() -> p().getInventory().selected);
                    double health = get(() -> {
                        double sum = 0;
                        for (Entity e : MC().level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.monster.Zombie z && z.isAlive()) sum += z.getHealth();
                        return sum;
                    });
                    if (now != slot) switches++;
                    if (health < left) hits.merge(slot < kit.size() ? kit.get(slot).replaceAll(".*:", "") : "hand", 1, Integer::sum);
                    slot = now;
                    left = health;
                    sleep(1);
                }
                dig(false);
                check("axe " + mode + " " + kit, left <= 0 && hits.keySet().stream().noneMatch(h -> h.contains("pickaxe") || h.contains("shovel")) && switches <= 1,
                        String.format("%.1f s, %d switches, hits %s", (System.currentTimeMillis() - start) / 1000.0, switches, hits));
                for (String m : mode.split(" ")) turn(m, false);
                set("autofight", "mutauto", true);
            }
        }
    }

    /** The hidden game never holds the mouse, and without that it does not dig. */
    private static void dig(boolean down) {
        on(() -> {
            MC().options.keyAttack.setDown(down);
            try {
                var grabbed = net.minecraft.client.MouseHandler.class.getDeclaredField("mouseGrabbed");
                grabbed.setAccessible(true);
                grabbed.setBoolean(MC().mouseHandler, down);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static long alive0(String type) {
        long n = 0;
        for (Entity e : MC().level.entitiesForRendering())
            if (e instanceof LivingEntity l && l.isAlive() && BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals(type)) n++;
        return n;
    }

    private static final java.util.concurrent.atomic.AtomicInteger RESETS = new java.util.concurrent.atomic.AtomicInteger();

    /** Counts every position correction of the server. */
    private static void countResets() throws Exception {
        var field = Arrays.stream(net.minecraft.network.Connection.class.getDeclaredFields()).filter(f -> f.getType() == io.netty.channel.Channel.class).findFirst().orElseThrow();
        field.setAccessible(true);
        var channel = (io.netty.channel.Channel) field.get(get(() -> p().connection.getConnection()));
        if (channel.pipeline().get("resets") != null) return;
        channel.pipeline().addBefore("packet_handler", "resets", new io.netty.channel.ChannelInboundHandlerAdapter() {
            @Override public void channelRead(io.netty.channel.ChannelHandlerContext context, Object message) {
                if (message instanceof net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket) RESETS.incrementAndGet();
                context.fireChannelRead(message);
            }
        });
    }

    private static LivingEntity dummy() {
        for (Entity e : MC().level.entitiesForRendering()) if (e instanceof LivingEntity l && BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals("husk")) return l;
        return null;
    }

    private void criticals() throws Exception {
        on(() -> p().getInventory().selected = 0);
        countResets();
        int before = RESETS.get();
        cmd("tp @p 0.5 -60 0.5 0 0");
        sleep(10);
        check("the reset counter sees a teleport", RESETS.get() > before, RESETS.get() - before);
        dummyAt("0.5 -60 2.5");
        series("without", false, false, false, 50);
        series("with", true, false, false, 50);
        series("with, attack key", true, true, false, 20);
        for (String id : List.of("nofall", "speed", "antihunger")) turn(id, true);
        series("with, sprinting, NoFall, Speed, AntiHunger", true, false, true, 20);
        for (String id : List.of("nofall", "speed", "antihunger")) turn(id, false);
        autoFight();
        reset();
        cmd("item replace entity @p hotbar.0 with iron_sword");
        cmd("fill -3 -54 -3 3 -54 3 stone");
        cmd("tp @p 0.5 -53 3.5 0 0");
        dummyAt("0.5 -53 1.5");
        series("with, beside a cliff", true, false, false, 10);
    }

    /** Holds the attack key inside the game and counts what the target really loses; an iron sword takes 6 fully charged. */
    private double held(String name, boolean crit, int hits) throws Exception {
        turn("criticals", crit);
        turn("timing", true);
        cmd("data merge entity @e[type=husk,limit=1] {Health:1024f}");
        sleep(30);
        // A press that comes too early must not become a weak hit.
        on(() -> { p().resetAttackStrengthTicker(); net.minecraft.client.KeyMapping.click(MC().options.keyAttack.getKey()); });
        int resets = RESETS.get(), landed = 0, full = 0, crits = 0, ticks = 0;
        double damage = 0;
        float was = get(() -> dummy().getHealth());
        for (; landed < hits && ticks < 60 * hits; ticks++) {
            on(() -> { Control.look(p(), dummy().getBoundingBox().getCenter()); MC().options.keyAttack.setDown(true); });
            sleep(1);
            float now = get(() -> dummy().getHealth());
            if (was - now > 0.1) {
                landed++;
                damage += was - now;
                if (was - now > 5.99) full++;
                if (was - now > 7.5) crits++;
            }
            was = now;
        }
        on(() -> MC().options.keyAttack.setDown(false));
        LOG.info("SELFTEST timing series {}: {} hits, {} full, {} critical, average damage {}, resets {}, {} checks", name, landed, full, crits, String.format("%.2f", damage / Math.max(1, landed)), RESETS.get() - resets, ticks);
        check("timing " + name, landed >= hits && full == landed && crits == (crit ? landed : 0) && RESETS.get() == resets, full + " of " + landed);
        return damage;
    }

    private void timing() throws Exception {
        on(() -> p().getInventory().selected = 0);
        countResets();
        cmd("tp @p 0.5 -60 0.5 0 0");
        dummyAt("0.5 -60 2.5");
        held("alone", false, 50);
        held("with Criticals", true, 50);
        turn("killaura", true);
        held("with Criticals and Killaura", true, 20);
        turn("killaura", false);
        cmd("attribute @p generic.attack_speed base set 1024");
        sleep(10);
        held("with attack speed 1024", true, 20);
        turn("timing", false);
        cmd("data merge entity @e[type=husk,limit=1] {Health:1024f}");
        sleep(20);
        turn("killaura", true);
        sleep(100);
        turn("killaura", false);
        LOG.info("SELFTEST attack speed 1024, Killaura with Criticals: {} damage in 5 s", 1024 - get(() -> dummy().getHealth()));
        turn("criticals", false);
        cmd("kill @p");
        sleep(60);
        if (get(() -> !p().isAlive())) { on(() -> p().respawn()); sleep(40); }
        LOG.info("SELFTEST attack speed after death: {}", get(() -> p().getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED)));
        if (SERVER != null) {
            cmd("attribute @p generic.attack_speed base set 1024");
            sleep(20);
            on(() -> p().connection.getConnection().disconnect(net.minecraft.network.chat.Component.literal("reconnect test")));
            until(() -> MC().player == null, 20);
            sleep(40);
            join();
            until(() -> MC().player != null && MC().level != null && MC().screen == null, 60);
            sleep(40);
            LOG.info("SELFTEST attack speed after reconnect: {}", get(() -> p().getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED)));
        }
        cmd("attribute @p generic.attack_speed base set 4");
        countResets();
        cmd("tp @p 0.5 -60 0.5 0 0");
        dummyAt("0.5 -60 2.5");
        turn("timing", true);
        float before = get(() -> dummy().getHealth());
        on(() -> MC().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(p())));
        for (int i = 0; i < 40; i++) { on(() -> MC().options.keyAttack.setDown(true)); sleep(1); }
        on(() -> { MC().options.keyAttack.setDown(false); MC().setScreen(null); });
        check("timing does nothing in a menu", get(() -> dummy().getHealth()) >= before, "");
        cmd("kill @e[type=husk]");
        sleep(25);
        cmd("summon villager 0.5 -60 2.5 {NoAI:1b,Silent:1b}");
        sleep(20);
        for (int i = 0; i < 60; i++) { on(() -> { villager().ifPresent(v -> Control.look(p(), v.getBoundingBox().getCenter())); MC().options.keyAttack.setDown(true); }); sleep(1); }
        on(() -> MC().options.keyAttack.setDown(false));
        check("timing spares villagers", get(() -> villager().map(v -> v.getHealth() == v.getMaxHealth()).orElse(false)), "");
        cmd("kill @e[type=villager]");
        turn("timing", false);
        turn("criticals", false);
    }

    private static java.util.Optional<LivingEntity> villager() {
        for (Entity e : MC().level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.npc.Villager v) return java.util.Optional.of(v);
        return java.util.Optional.empty();
    }

    private void dummyAt(String at) throws InterruptedException {
        cmd("kill @e[type=husk]");
        sleep(25);
        cmd("summon husk " + at + " {NoAI:1b,Silent:1b,PersistenceRequired:1b}");
        cmd("attribute @e[type=husk,limit=1] generic.max_health base set 1024");
        cmd("attribute @e[type=husk,limit=1] generic.armor base set 0");
        cmd("attribute @e[type=husk,limit=1] generic.knockback_resistance base set 1");
        cmd("item replace entity @p hotbar.0 with iron_sword");
        sleep(20);
    }

    private void series(String name, boolean module, boolean key, boolean sprint, int hits) throws Exception {
        turn("criticals", module);
        cmd("data merge entity @e[type=husk,limit=1] {Health:1024f}");
        sleep(30);
        LOG.info("SELFTEST crit entities before {}: {}", name, get(() -> {
            var out = new java.util.ArrayList<String>();
            for (Entity e : MC().level.entitiesForRendering()) if (e instanceof LivingEntity l) out.add(e.getType().toShortString() + " " + l.getHealth() + "/" + l.getMaxHealth() + " " + e.position());
            return out;
        }));
        int resets = RESETS.get(), crits = 0, landed = 0;
        double damage = 0;
        float health = get(() -> p().getHealth()), hurt = 0;
        for (int i = 0; i < hits; i++) {
            until(() -> p().getAttackStrengthScale(0) >= 1, 5);
            on(() -> Control.look(p(), dummy().getBoundingBox().getCenter()));
            sleep(3);
            float was = get(() -> dummy().getHealth());
            on(() -> {
                if (sprint) {
                    p().setSprinting(true);
                    p().connection.send(new net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket(p(), net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action.START_SPRINTING));
                }
                if (key) net.minecraft.client.KeyMapping.click(MC().options.keyAttack.getKey());
                else Hands.attack(p(), dummy());
            });
            sleep(10);
            double lost = was - get(() -> dummy().getHealth());
            if (lost > 0.1) landed++;
            // Iron sword: 6, a critical hit 9.
            if (lost > 7.5) crits++;
            damage += lost;
            float now = get(() -> p().getHealth());
            if (now < health) LOG.info("SELFTEST crit hurt in {} at hit {}: {} by {}, y {}", name, i, health - now, get(() -> String.valueOf(p().getLastDamageSource() == null ? null : p().getLastDamageSource().getMsgId())), get(() -> p().getY()));
            hurt += Math.max(0, health - now);
            health = now;
        }
        LOG.info("SELFTEST crit series {}: {} hits, {} landed, {} critical, average damage {}, resets {}, own damage {}, seen share {}, on ground {}, y {}", name, hits, landed, crits,
                String.format("%.2f", damage / hits), RESETS.get() - resets, hurt, String.format("%.2f", get(() -> Modules.CRITICALS.share())), get(() -> p().onGround()), get(() -> p().getY()));
        boolean wanted = module && !name.contains("cliff");
        check("crits " + name, landed >= hits - 1 && RESETS.get() == resets && hurt == 0 && (wanted ? crits >= hits * 0.9 : crits == 0), crits + " of " + hits);
    }

    /** AutoFight on its own: how many of its hits are critical ones, and whether it still jumps. */
    private void autoFight() throws Exception {
        // Against 1024 health AutoFight would rightly run away.
        cmd("attribute @e[type=husk,limit=1] generic.max_health base set 100");
        sleep(30);
        equip(false);
        set("autofight", "mutauto", false);
        set("autofight", "mut", 1.0);
        turn("criticals", true);
        int resets = RESETS.get();
        float health = get(() -> p().getHealth()), was = get(() -> dummy().getHealth());
        turn("autofight", true);
        int hits = 0, crits = 0, air = 0;
        for (int i = 0; i < 600; i++) {
            sleep(1);
            float now = get(() -> dummy().getHealth());
            if (now < 40) {
                cmd("data merge entity @e[type=husk,limit=1] {Health:100f}");
                sleep(20);
                was = get(() -> dummy().getHealth());
                continue;
            }
            if (i % 100 == 0) LOG.info("SELFTEST crit autofight status: {}", get(() -> Modules.AUTO_FIGHT.status()));
            if (!get(() -> p().onGround())) air++;
            if (was - now > 0.1) {
                hits++;
                if (was - now > 7.5) crits++;
            }
            was = now;
        }
        LOG.info("SELFTEST crit autofight: {} hits, {} critical, {} of 600 samples in the air, resets {}, own damage {}, seen share {}, {}", hits, crits, air, RESETS.get() - resets,
                health - get(() -> p().getHealth()), String.format("%.2f", get(() -> Modules.CRITICALS.share())), get(() -> Modules.AUTO_FIGHT.status()));
        check("crits autofight", hits > 10 && crits >= hits * 0.8 && RESETS.get() == resets, crits + " of " + hits);
        turn("autofight", false);
    }

    private void bunker() throws Exception {
        for (boolean hill : new boolean[] {false, true}) {
            reset();
            equip(false);
            if (hill) cmd("fill -3 -60 1 3 -58 3 stone");
            cmd("damage @p 14 minecraft:magic");
            cmd("effect give @p hunger 1 1 true");
            sleep(10);
            int before = count("cobblestone");
            long start = System.currentTimeMillis();
            on(() -> m("bunker").run(p()));
            boolean closed = until(() -> closed0(), 5);
            double took = (System.currentTimeMillis() - start) / 1000.0;
            check("bunker closes" + (hill ? " at a wall" : ""), closed, String.format("%.2f s, %d blocks", took, before - count("cobblestone")));
            shot("bunker-inside");
            boolean open = until(() -> !Modules.SHELTER.running(), 60);
            sleep(20);
            check("bunker heals and is taken back", open && get(() -> p().getHealth()) > 15 && count("cobblestone") >= before - 1,
                    "health " + get(() -> p().getHealth()) + ", cobblestone " + count("cobblestone") + " of " + before + get(() -> {
                        int standing = 0, lying = 0;
                        for (BlockPos q : BlockPos.betweenClosed(p().blockPosition().offset(-4, -1, -4), p().blockPosition().offset(4, 3, 4)))
                            if (MC().level.getBlockState(q).is(net.minecraft.world.level.block.Blocks.COBBLESTONE)) standing++;
                        for (Entity e : MC().level.entitiesForRendering())
                            if (e instanceof net.minecraft.world.entity.item.ItemEntity i && i.getItem().is(net.minecraft.world.item.Items.COBBLESTONE)) lying += i.getItem().getCount();
                        return ", standing " + standing + ", lying " + lying;
                    }));
        }
    }

    private static boolean closed0() {
        BlockPos f = p().blockPosition();
        for (int[] o : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1}, {0, 2, 0}, {0, -1, 0}})
            if (MC().level.getBlockState(f.offset(o[0], o[1], o[2])).getCollisionShape(MC().level, f).isEmpty()) return false;
        return true;
    }

    private void fight() throws Exception {
        for (var scene : new java.util.TreeMap<>(Map.of("1 zombie", List.of("zombie"), "2 skeleton", List.of("skeleton"), "3 zombie and skeleton", List.of("zombie", "skeleton"),
                "4 three zombies", List.of("zombie", "zombie", "zombie"), "5 creeper", List.of("creeper"), "6 spider and witch", List.of("spider", "witch"),
                "7 two skeletons", List.of("skeleton", "skeleton"), "8 creeper with a name", List.of("creeper"))).entrySet()) {
            reset();
            equip(true);
            int i = 0;
            for (String mob : scene.getValue()) cmd("summon " + mob + " " + (i++ * 3 - 2) + " -60 11 {PersistenceRequired:1b" + (mob.equals("witch") || mob.equals("creeper") || mob.equals("spider") ? "" : ",ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]" + (mob.equals("skeleton") ? ",HandItems:[{id:\"minecraft:bow\"},{}]" : "")) + "}");
            cmd("time set midnight");
            sleep(5);
            long start = System.currentTimeMillis();
            if (scene.getKey().contains("name")) cmd("data merge entity @e[type=creeper,limit=1] {CustomName:'\"John\"'}");
            turn("autofight", true);
            boolean[] taken = new boolean[1];
            boolean won = until(() -> {
                if (!taken[0] && Modules.AUTO_FIGHT.shownTarget() != null && MC().player.distanceTo(Modules.AUTO_FIGHT.shownTarget()) < 6) {
                    taken[0] = true;
                    Screenshot.grab(MC().gameDirectory, "hc-fight-" + scene.getKey().charAt(0) + ".png", MC().getMainRenderTarget(), c -> {});
                }
                return scene.getValue().stream().allMatch(t -> alive0(t) == 0) || !p().isAlive();
            }, 60);
            check("fight " + scene.getKey(), won && get(() -> p().isAlive()), String.format("%.1f s, health %.1f, golden apples left %d, status %s",
                    (System.currentTimeMillis() - start) / 1000.0, get(() -> p().getHealth()), count("golden_apple"), get(() -> Modules.AUTO_FIGHT.status())));
            if (!won) LOG.info("SELFTEST left over: {}", get(() -> {
                var left = new java.util.ArrayList<String>();
                for (Entity e : MC().level.entitiesForRendering())
                    if (e instanceof LivingEntity l && e != p()) left.add(e.getType().toShortString() + " at " + e.blockPosition().toShortString() + " health " + l.getHealth()
                            + " sees " + p().hasLineOfSight(e) + " invulnerable " + e.isInvulnerable() + " invisible " + e.isInvisible() + " name " + e.getName().getString());
                return p().blockPosition().toShortString() + ": " + left;
            }));
            if (get(() -> !p().isAlive())) { on(() -> p().respawn()); sleep(40); }
            turn("autofight", false);
            cmd("time set noon");
        }
    }

    // ---- Steady look in a fight ----

    /** One value per tick of a fight, taken after everything has moved. */
    private static final class Gaze {
        int ticks, fight, onEnemy, onBlock, jumps, turns, states, targets, lines;
        double turned;
        float yaw, pitch;
        double lastTurn;
        String state = "";
        int target = -1;
        /** Times and ticks the enemy it wants to hit was not in view, hits, and hits meanwhile. */
        int lost, late, hits, blind;
        boolean away;
        float charge;

        void tick() {
            var p = p();
            if (p == null) return;
            double turn = net.minecraft.util.Mth.wrapDegrees(p.getYRot() - yaw);
            boolean first = ticks++ == 0;
            yaw = p.getYRot();
            pitch = p.getXRot();
            if (first || !Modules.AUTO_FIGHT.defending()) { lastTurn = 0; return; }
            fight++;
            turned += Math.abs(turn);
            if (Math.abs(turn) > 30) jumps++;
            // To and fro is what the eye sees as trembling.
            if (Math.abs(turn) > 8 && Math.abs(lastTurn) > 8 && turn * lastTurn < 0) turns++;
            lastTurn = turn;
            Vec3 eye = p.getEyePosition(), view = p.getViewVector(1);
            boolean seen = false;
            for (LivingEntity e : Targets.near(p, 12, false, false, false)) seen |= e.getBoundingBox().getCenter().subtract(eye).normalize().dot(view) > 0.87 || e.getEyePosition().subtract(eye).normalize().dot(view) > 0.87;
            if (seen) onEnemy++;
            else if (MC().hitResult instanceof BlockHitResult hit && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) onBlock++;
            String now = Modules.AUTO_FIGHT.status().replaceAll("  S .*", "");
            if (!now.equals(state)) states++;
            state = now;
            var t = Modules.AUTO_FIGHT.shownTarget();
            int id = t == null ? -1 : t.getId();
            if (id >= 0 && target >= 0 && id != target) targets++;
            if (id >= 0) target = id;
            boolean off = t != null && t.getBoundingBox().getCenter().subtract(eye).normalize().dot(view) < 0.87;
            if (off) late++;
            if (off && !away) lost++;
            away = off;
            float load = p.getAttackStrengthScale(0);
            if (load < charge - 0.5) { hits++; if (off) blind++; }
            charge = load;
            if (Boolean.getBoolean("kyrox.selftest.gaze") && lines++ < 400) LOG.info("SELFTEST gaze yaw {} pitch {} turn {} enemy {} target {} hand {} using {} : {}", (int) yaw, (int) pitch, (int) turn, seen, id, p.getInventory().selected, p.isUsingItem(), now);
        }
    }

    private static volatile Gaze gaze;

    /** Both ways through the connection take this long, like a distant server; 0 removes it. */
    private static void delay(int ms) {
        on(() -> {
            var pipe = MC().getConnection().getConnection().channel().pipeline();
            if (pipe.get("kyrox_delay") != null) pipe.remove("kyrox_delay");
            if (ms > 0) pipe.addFirst("kyrox_delay", new io.netty.channel.ChannelDuplexHandler() {
                @Override public void channelRead(io.netty.channel.ChannelHandlerContext c, Object msg) {
                    c.executor().schedule(() -> { c.fireChannelRead(msg); c.fireChannelReadComplete(); }, ms / 2, java.util.concurrent.TimeUnit.MILLISECONDS);
                }

                @Override public void write(io.netty.channel.ChannelHandlerContext c, Object msg, io.netty.channel.ChannelPromise done) {
                    c.executor().schedule(() -> { c.writeAndFlush(msg, done); }, ms / 2, java.util.concurrent.TimeUnit.MILLISECONDS);
                }
            });
        });
    }

    private void look() throws Exception {
        Map<String, List<String>> scenes = new java.util.TreeMap<>(Map.of("1 zombie", List.of("zombie"), "2 two zombies", List.of("zombie", "zombie"), "3 zombie and skeleton", List.of("zombie", "skeleton"),
                "4 four zombies", List.of("zombie", "zombie", "zombie", "zombie"), "5 slime and spider", List.of("slime", "spider"), "6 blaze and vex", List.of("blaze", "vex"),
                "7 strong husk", List.of("husk"), "8 ravager", List.of("ravager"), "9 vindicators", List.of("vindicator", "vindicator")));
        String only = System.getProperty("kyrox.selftest.scenes", "");
        if (!only.isEmpty()) scenes.keySet().removeIf(k -> only.indexOf(k.charAt(0)) < 0);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, net.neoforged.neoforge.client.event.ClientTickEvent.Post.class, e -> { Gaze g = gaze; if (g != null) g.tick(); });
        for (String mode : List.of(" flat 0", " rough 100", "killaura flat 100", "killaura rough 0", "killaura rough 100")) {
            String[] parts = mode.split(" ");
            String helpers = parts[0];
            boolean rough = parts[1].equals("rough");
            int ms = Integer.parseInt(parts[2]);
            int[] sum = new int[14];
            double all = 0;
            int died = deaths;
            for (var scene : scenes.entrySet()) {
                reset();
                equip(true);
                for (String id : List.of("criticals", "timing", "antihunger", "nofall")) turn(id, true);
                if (!helpers.isEmpty()) { set("killaura", "reichweite", 5.0); turn("killaura", true); }
                // Some walls, as in the open field nothing is ever in the way.
                cmd("fill 5 -60 -3 5 -58 3 stone");
                // Rocks, steps and holes like in a cave: most ways away are shut and change with every step.
                if (rough) {
                    java.util.Random dice = new java.util.Random(7);
                    for (int n = 0; n < 70; n++) {
                        int x = dice.nextInt(30) - 15, z = dice.nextInt(30) - 15, h = dice.nextInt(3);
                        if (Math.abs(x) < 2 && Math.abs(z) < 2 || Math.abs(x) < 5 && z == 7) continue;
                        cmd(n % 6 == 0 ? "setblock " + x + " -61 " + z + " air" : "fill " + x + " -60 " + z + " " + (x + dice.nextInt(3)) + " " + (-60 + h) + " " + z + " stone");
                    }
                }
                cmd("time set midnight");
                int i = 0;
                for (String mob : scene.getValue()) cmd("summon " + mob + " " + (i++ * 3 - 3) + " -60 7 {PersistenceRequired:1b" + (scene.getKey().contains("strong") ? ",Health:60f,attributes:[{id:\"minecraft:generic.max_health\",base:60},{id:\"minecraft:generic.attack_damage\",base:9}]"
                        : mob.equals("slime") ? ",Size:3" : mob.equals("zombie") || mob.equals("skeleton") ? ",ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]" : "") + (mob.equals("skeleton") ? ",HandItems:[{id:\"minecraft:bow\"},{}]" : mob.equals("vindicator") ? ",HandItems:[{id:\"minecraft:iron_axe\"},{}]" : "") + "}");
                delay(ms);
                sleep(10);
                BLOCKED.set(0);
                LANDED.set(0);
                Gaze g = new Gaze();
                long start = System.currentTimeMillis();
                int before = deaths;
                turn("autofight", true);
                gaze = g;
                boolean won = until(() -> scene.getValue().stream().allMatch(t -> alive0(t) == 0) || deaths > before, 40);
                gaze = null;
                delay(0);
                LOG.info("SELFTEST look {}, {} ms, {}: {} s, won {}, died {}, fight {} ticks, jumps {}, to and fro {}, on enemy {} %, on block {} %, states {}, targets {}, blocked {} of {}, turned {} per tick, off target {} times {} ticks, hits {}, blind {}", (helpers.isEmpty() ? "alone" : "with " + helpers) + (rough ? ", rough" : ", flat"), ms, scene.getKey(),
                        (System.currentTimeMillis() - start) / 1000, won, deaths - before, g.fight, g.jumps, g.turns, 100 * g.onEnemy / Math.max(1, g.fight), 100 * g.onBlock / Math.max(1, g.fight), g.states, g.targets, BLOCKED.get(), BLOCKED.get() + LANDED.get(), (int) (g.turned / Math.max(1, g.fight)), g.lost, g.late, g.hits, g.blind);
                int[] add = {g.fight, g.jumps, g.turns, g.onEnemy, g.onBlock, g.states, g.targets, won ? 1 : 0, g.lost, g.late, g.hits, g.blind, BLOCKED.get(), BLOCKED.get() + LANDED.get()};
                for (int k = 0; k < add.length; k++) sum[k] += add[k];
                all += (System.currentTimeMillis() - start) / 1000.0;
                if (get(() -> !p().isAlive())) { on(() -> p().respawn()); sleep(40); }
            }
            double s = Math.max(1, sum[0]) / 20.0;
            LOG.info("SELFTEST look sum {}, {} ms: jumps {} per s, to and fro {} per s, on enemy {} %, on block {} %, states {} per s, targets {} per s, won {} of {}, deaths {}, {} s, off target {} times {} ticks, hits {}, blind {}, blocked {} of {}", (helpers.isEmpty() ? "alone" : "with " + helpers) + (rough ? ", rough" : ", flat"), ms,
                    String.format("%.2f", sum[1] / s), String.format("%.2f", sum[2] / s), 100 * sum[3] / Math.max(1, sum[0]), 100 * sum[4] / Math.max(1, sum[0]), String.format("%.2f", sum[5] / s), String.format("%.2f", sum[6] / s), sum[7], scenes.size(), deaths - died, (int) all, sum[8], sum[9], sum[10], sum[11], sum[12], sum[13]);
        }
        cmd("time set noon");
        reset();
    }

    // ---- AntiFall ----

    /** A platform that ends at x = 1 with the feet at -30, and beyond it: stone or lava the given depth below, or the void. */
    private void ledge(String below, int depth) throws Exception {
        on(() -> m("antifall").enabled.value = false);
        cmd("tp @p -1.5 -20 0.5");
        cmd("fill -6 -60 -6 14 -18 10 air");
        cmd("fill -6 -64 -6 14 -61 10 stone");
        cmd("fill -5 -31 -4 0 -31 8 stone");
        if (below.equals("stone")) cmd("fill 1 " + (-31 - depth) + " -4 12 " + (-31 - depth) + " 8 stone");
        if (below.equals("lava")) {
            cmd("fill 0 -35 -5 13 -34 9 stone");
            cmd("fill 1 -34 -4 12 -34 8 lava");
        }
        if (below.equals("void")) cmd("fill 1 -64 -4 12 -61 8 air");
        cmd("effect give @p resistance 600 4 true");
        cmd("effect give @p fire_resistance 600 0 true");
        cmd("item replace entity @p hotbar.3 with cobblestone 64");
        on(() -> p().getInventory().selected = 0);
    }

    /** Puts the player on the platform and returns the corrections so far. */
    private int stand(boolean antifall, String at) throws Exception {
        cmd("tp @p " + at);
        sleep(15);
        turn("antifall", antifall);
        return RESETS.get();
    }

    /** How far below the platform the player gets within these ticks. */
    private double fall(int ticks) throws Exception {
        double low = -30;
        for (int i = 0; i < ticks && low > -60; i++) {
            sleep(1);
            low = Math.min(low, get(() -> p().getY()));
        }
        return -30 - low;
    }

    private void keys(boolean forward, boolean jump) {
        on(() -> {
            MC().options.keyUp.setDown(forward);
            MC().options.keyJump.setDown(jump);
        });
    }

    private String where() {
        return get(() -> String.format("%.2f %.2f %.2f", p().getX(), p().getY(), p().getZ()));
    }

    private int cobble() {
        return get(() -> p().getInventory().countItem(net.minecraft.world.item.Items.COBBLESTONE));
    }

    private void antifall() throws Exception {
        countResets();
        equip(false);
        for (boolean on : new boolean[] {false, true}) {
            String mode = on ? "on" : "off";
            for (String[] edge : new String[][] {{"stone", "3"}, {"stone", "5"}, {"stone", "20"}, {"lava", "3"}, {"void", "0"}}) {
                ledge(edge[0], Integer.parseInt(edge[1]));
                int before = stand(on, "-1.5 -30 0.5 -90 0");
                keys(true, false);
                double drop = fall(40);
                keys(false, false);
                int resets = RESETS.get() - before;
                boolean over = !on || edge[0].equals("stone") && edge[1].equals("3");
                check("antifall " + mode + ", walk to " + edge[0] + " " + edge[1] + (over ? ": goes over" : ": stops"),
                        (over ? drop > 2 : drop < 0.1) && (!on || resets == 0), String.format("drop %.2f, at %s, corrections %d", drop, where(), resets));
            }

            ledge("stone", 20);
            int before = stand(on, "0.5 -30 -2.5 -45 0");
            keys(true, false);
            double drop = fall(25);
            keys(false, false);
            double z = get(() -> p().getZ());
            check("antifall " + mode + ", sideways along the edge" + (on ? " stays free" : ": falls"), on ? drop < 0.1 && z > 0 && RESETS.get() == before : drop > 2,
                    String.format("drop %.2f, at %s, corrections %d", drop, where(), RESETS.get() - before));

            ledge("stone", 5);
            before = stand(on, "-1.5 -30 0.5 -90 0");
            keys(true, true);
            drop = fall(40);
            keys(false, false);
            check("antifall " + mode + ", deliberate jump off works", drop > 4 && cobble() == 64 && RESETS.get() == before,
                    String.format("drop %.2f, blocks used %d, corrections %d", drop, 64 - cobble(), RESETS.get() - before));

            for (String[] below : new String[][] {{"stone", "20"}, {"lava", "3"}, {"void", "0"}})
                for (double push : new double[] {0.3, 0.5, 0.8})
                    for (boolean blocks : new boolean[] {true, false}) {
                        // Without the function the blocks make no difference.
                        if (!on && !blocks || !blocks && push != 0.5) continue;
                        ledge(below[0], Integer.parseInt(below[1]));
                        if (!blocks) cmd("clear @p cobblestone");
                        before = stand(on, "0.5 -30 0.5 -90 0");
                        on(() -> p().setDeltaMovement(new net.minecraft.world.phys.Vec3(push, 0.42, 0)));
                        drop = fall(50);
                        int resets = RESETS.get() - before;
                        boolean caught = drop < 2.6 && get(() -> p().onGround());
                        check("antifall " + mode + ", knocked " + push + " over " + below[0] + (blocks ? " with blocks" : " without blocks") + (on && blocks ? ": caught" : ": falls"),
                                (on && blocks ? caught : !caught) && (!on || resets == 0),
                                String.format("drop %.2f, at %s, blocks used %d, corrections %d", drop, where(), blocks ? 64 - cobble() : 0, resets));
                    }
        }

        if (!BaritoneLink.loaded()) { check("baritone is installed", false, ""); return; }
        set("antifall", "tiefe", 2.0);
        ledge("stone", 3);
        stand(true, "-1.5 -30 0.5 -90 0");
        keys(true, false);
        double drop = fall(30);
        keys(false, false);
        check("antifall at depth 2 stops the player at the 3 deep edge Baritone has to take", drop < 0.1, drop);
        for (boolean guard : new boolean[] {false, true}) {
            ledge("stone", 3);
            // Without blocks it cannot bridge and has to take the drop.
            cmd("clear @p cobblestone");
            int before = stand(guard, "-1.5 -30 0.5 -90 0");
            on(() -> BaritoneLink.go(5, -33, 0));
            boolean there = until(() -> p().position().distanceTo(new net.minecraft.world.phys.Vec3(5.5, -33, 0.5)) < 1.5, 20);
            check("antifall " + (guard ? "on" : "off") + ", baritone descends 3 blocks to its goal", there && (!guard || RESETS.get() == before),
                    where() + ", corrections " + (RESETS.get() - before));
            on(BaritoneLink::stop);
            sleep(10);
        }
        set("antifall", "tiefe", 4.0);

        ledge("stone", 20);
        cmd("fill 6 -31 -4 10 -31 8 stone");
        for (int side : new int[] {-2, 2}) cmd("fill -5 -51 " + side + " 10 -28 " + side + " barrier");
        int before = stand(true, "-1.5 -30 0.5 -90 0");
        on(() -> BaritoneLink.go(8, -30, 0));
        check("antifall on, baritone bridges to its goal", until(() -> p().getX() > 7.5 && p().getY() > -30.5, 30) && RESETS.get() == before,
                where() + ", blocks used " + (64 - cobble()) + ", corrections " + (RESETS.get() - before));
        on(BaritoneLink::stop);
        sleep(10);
        cmd("fill -6 -60 -6 14 -18 10 air");
    }

    private void baritone() throws Exception {
        if (!BaritoneLink.loaded()) { check("baritone is installed", false, ""); return; }
        equip(true);
        for (int i = 0; i < 12; i++) cmd("setblock " + (i % 4 * 5 - 8) + " -60 " + (8 + i / 4 * 5) + " diamond_ore");
        on(() -> ((Setting.Ids) m("abbauen").settings.stream().filter(s -> s instanceof Setting.Ids).findFirst().orElseThrow()).value = new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
        turn("autofight", true);
        on(() -> m("abbauen").run(p()));
        check("baritone starts mining", until(() -> p().getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) >= 2, 40), count("diamond") + " diamonds");
        cmd("time set midnight");
        cmd("execute at @p run summon zombie ~4 ~ ~5 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
        cmd("execute at @p run summon skeleton ~-5 ~ ~8 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}],HandItems:[{id:\"minecraft:bow\"},{}]}");
        boolean[] paused = new boolean[1];
        boolean won = until(() -> {
            paused[0] |= Modules.AUTO_FIGHT.defending();
            return alive0("zombie") + alive0("skeleton") == 0;
        }, 60);
        int during = count("diamond");
        check("baritone pauses and the attackers die", won && paused[0], "health " + get(() -> p().getHealth()) + ", " + during + " diamonds so far");
        check("baritone goes on afterwards", until(() -> p().getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) >= during + 2, 40), count("diamond") + " diamonds");
        turn("autofight", false);
        on(BaritoneLink::stop);
        sleep(10);
        check("baritone stops", !get(BaritoneLink::working), "");
        cmd("time set noon");
    }

    /** Whoever cannot get here is ignored while the job goes on; once the wall is open the fight begins. */
    private void walls() throws Exception {
        equip(true);
        cmd("time set midnight");
        cmd("fill 3 -61 -2 7 -57 2 stone hollow");
        cmd("summon zombie 5 -60 0 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
        for (int i = 0; i < 8; i++) cmd("setblock 0 -60 " + (5 + 2 * i) + " diamond_ore");
        set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
        turn("autofight", true);
        boolean[] fought = new boolean[1];
        sleep(40);
        fought[0] = get(() -> Modules.AUTO_FIGHT.defending());
        on(() -> m("abbauen").run(p()));
        boolean mined = until(() -> {
            fought[0] |= Modules.AUTO_FIGHT.defending();
            return p().getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) >= 3;
        }, 40);
        check("zombie behind a wall is ignored and mining goes on", mined && !fought[0] && alive("zombie") == 1, "defending " + fought[0] + ", diamonds " + count("diamond"));
        on(BaritoneLink::stop);
        cmd("tp @p 0.5 -60 0.5 0 0");
        cmd("fill 3 -60 0 3 -59 0 air");
        check("zombie is fought once the wall is open", until(() -> alive0("zombie") == 0, 20), get(() -> Modules.AUTO_FIGHT.status() + ", me " + p().position() + ", wall " + MC().level.getBlockState(new BlockPos(3, -60, 0))
                + ", near " + Targets.near(p(), 32, false, false, false).stream().map(e -> e.getType().toShortString() + " " + e.position() + " sees " + p().hasLineOfSight(e) + " way " + Targets.hasWay(Targets.ways(p(), 8), e)).toList()));
        shot("walls");
        turn("autofight", false);
        cmd("time set noon");
    }

    /** Out of sight still counts whoever harms through the wall: a lit creeper close by, a witch whose potion has just hit. */
    private void through() throws Exception {
        equip(true);
        cmd("time set midnight");
        cmd("gamerule mobGriefing false");
        for (String mob : List.of("creeper", "witch")) {
            cmd("fill 3 -61 -2 7 -57 2 stone hollow");
            cmd("summon " + mob + " 4.5 -60 0.5 {PersistenceRequired:1b,NoAI:1b" + (mob.equals("creeper") ? ",Fuse:80s" : "") + "}");
            turn("autofight", true);
            sleep(30);
            boolean before = get(() -> !Modules.AUTO_FIGHT.status().startsWith("No enemy"));
            if (mob.equals("creeper")) cmd("data merge entity @e[type=creeper,limit=1] {ignited:1b}");
            else cmd("damage @p 2 minecraft:indirect_magic by @e[type=witch,limit=1]");
            boolean seen = until(() -> !Modules.AUTO_FIGHT.status().startsWith("No enemy") || Modules.SHELTER.running(), 3);
            check(mob + " behind a wall counts once it can harm", !before && seen, "before " + before + ", then " + seen + ", " + get(() -> Modules.AUTO_FIGHT.status()));
            turn("autofight", false);
            on(() -> Modules.SHELTER.reset());
            cmd("kill @e[type=" + mob + "]");
            sleep(20);
        }
        cmd("time set noon");
    }

    /** Under ground in water Baritone cannot leave: ankle deep, two deep, and in the middle of a deep lake. */
    private void lake() throws Exception {
        int[][] shapes = {{2, 1}, {2, 2}, {6, 5}};
        for (int[] shape : shapes) {
            reset();
            equip(false);
            cmd("gamerule doMobSpawning false");
            int r = shape[0], deep = shape[1], y = -60;
            cmd("fill -20 " + (y - 1) + " -20 20 " + (y + 14) + " 20 stone");
            cmd("fill -" + r + " " + y + " -" + r + " " + r + " " + (y + deep + 1) + " " + r + " air");
            cmd("fill -" + r + " " + y + " -" + r + " " + r + " " + (y + deep - 1) + " " + r + " water");
            cmd("setblock 10 " + (y + 9) + " 10 diamond_ore");
            cmd("setblock 10 " + (y + 9) + " 11 diamond_ore");
            cmd("item replace entity @p hotbar.1 with iron_pickaxe");
            cmd("item replace entity @p hotbar.2 with cooked_beef 32");
            cmd("item replace entity @p inventory.3 with cobblestone 64");
            cmd("tp @p 0.5 " + (y + deep - 1) + " 0.5");
            sleep(20);
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
            set("afkmining", "kisten", false);
            long start = System.currentTimeMillis();
            turn("afkmining", true);
            boolean got = until(() -> p() == null || p().getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) >= 2, 100) && get(() -> p() != null);
            check("out of a pool, " + r + " wide, " + deep + " deep", got, (System.currentTimeMillis() - start) / 1000 + " s, " + get(() -> p() == null ? "gone" : BaritoneLink.describe() + " at " + p().blockPosition().toShortString()));
            if (get(() -> p() == null)) return;
            turn("afkmining", false);
        }
        cmd("fill -20 -60 -20 20 -46 20 air");
    }

    /** Over a deep gap and over lava, with the cheap blocks only in the inventory. */
    private void bridge() throws Exception {
        for (String below : List.of("air", "lava")) for (int blocks : new int[] {64, 21}) {
            reset();
            equip(false);
            cmd("fill -3 -40 -2 10 -30 2 air");
            cmd("fill -3 -44 -2 10 -41 2 stone");
            cmd("fill 1 -44 -2 6 -41 2 air");
            // No way around it.
            for (int side : new int[] {-3, 3}) cmd("fill -3 -44 " + side + " 10 -30 " + side + " barrier");
            if (below.equals("lava")) {
                cmd("fill 0 -44 -2 7 -43 2 stone");
                cmd("fill 1 -43 -2 6 -43 2 lava");
            }
            cmd("setblock 9 -40 0 diamond_ore");
            cmd("tp @p -1.5 -40 0.5 -90 0");
            cmd("clear @p cobblestone");
            cmd("item replace entity @p hotbar.1 with iron_pickaxe");
            cmd("item replace entity @p hotbar.2 with cooked_beef 32");
            cmd("item replace entity @p inventory.3 with cobbled_deepslate " + blocks);
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
            sleep(20);
            int before = deaths;
            turn("afkmining", true);
            boolean there = until(() -> p() == null || p().getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) >= 1, blocks > 30 ? 40 : 15);
            int left = count("cobbled_deepslate");
            check("bridge over " + below + " with " + blocks + " blocks", deaths == before && left >= 16 && there == blocks > 30, "diamond " + there + ", blocks left " + left);
            turn("afkmining", false);
            check("baritone settings are back", get(() -> baritone.api.BaritoneAPI.getSettings().allowPlace.value && baritone.api.BaritoneAPI.getSettings().acceptableThrowawayItems.value.size() < 6), "");
            cmd("fill -3 -44 -3 10 -30 3 air");
        }
    }

    /** What lies in the chests around, asked at the server. */
    private static int inChests(net.minecraft.world.item.Item item) throws Exception {
        var server = MC().getSingleplayerServer();
        return server.submit(() -> {
            int n = 0;
            for (BlockPos at : BlockPos.betweenClosed(new BlockPos(-24, -61, -24), new BlockPos(24, -56, 24)))
                if (server.overworld().getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity) {
                    var c = (net.minecraft.world.level.block.entity.ChestBlockEntity) server.overworld().getBlockEntity(at);
                    for (int i = 0; i < c.getContainerSize(); i++) if (c.getItem(i).getItem() == item) n += c.getItem(i).getCount();
                }
            return n;
        }).join();
    }

    /** The inventory fills up twice while mining, the second time with a zombie coming during the storing. */
    private void chests() throws Exception {
        equip(true);
        cmd("setblock 3 -60 3 chest");
        for (int i = 0; i < 28; i++) cmd("setblock " + (i % 7 * 3 - 9) + " -60 " + (8 + i / 7 * 3) + " diamond_ore");
        cmd("item replace entity @p hotbar.5 with chest 8");
        set("abbauen", "bloecke", new java.util.ArrayList<>(java.util.Arrays.asList("minecraft:diamond_ore")));
        set("afkmining", "kistenorte", new java.util.ArrayList<String>());
        sleep(20);
        int before = deaths;
        turn("afkmining", true);
        check("afk mining starts with chests", get(() -> m("afkmining").enabled.value), "");
        for (int run = 1; run <= 2; run++) {
            for (int i = 0; i < 28; i++) cmd("give @p raw_iron 64");
            boolean[] seen = new boolean[1];
            boolean opened = until(() -> p().containerMenu instanceof net.minecraft.world.inventory.ChestMenu, 30);
            shot("kiste-" + run);
            if (run == 2) cmd("summon zombie 4 -60 4 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
            int all = run * 28 * 64;
            until(() -> { seen[0] |= Modules.AUTO_FIGHT.defending(); return count0or(net.minecraft.world.item.Items.RAW_IRON) <= 256 && !Modules.AFK_MINING.storing(); }, 60);
            if (run == 2) until(() -> alive0("zombie") == 0, 30);
            sleep(20);
            check("ores are in own chests, run " + run, opened && inChests(net.minecraft.world.item.Items.RAW_IRON) + get(() -> count0or(net.minecraft.world.item.Items.RAW_IRON)) == all && get(() -> count0or(net.minecraft.world.item.Items.RAW_IRON)) <= 256 && (run == 1 || seen[0]), "opened " + opened + ", fought " + seen[0] + ", stored " + inChests(net.minecraft.world.item.Items.RAW_IRON) + " of " + all
                    + ", carried " + get(() -> count0or(net.minecraft.world.item.Items.RAW_IRON)) + ", places " + get(() -> ((Setting.Places) m("afkmining").settings.stream().filter(s -> s.key.equals("kistenorte")).findFirst().orElseThrow(IllegalStateException::new)).value));
        }
        for (int i = 0; i < 7; i++) cmd("setblock " + (i * 3 - 9) + " -60 -8 diamond_ore");
        int diamonds = get(() -> p().getInventory().countItem(net.minecraft.world.item.Items.DIAMOND));
        check("mining goes on afterwards", until(() -> p().getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) > diamonds, 40) && get(() -> m("afkmining").enabled.value), get(() -> p().getInventory().countItem(net.minecraft.world.item.Items.DIAMOND)) + " diamonds");
        check("own things are still there", count("diamond_sword") == 1 && count("diamond_pickaxe") == 1 && count("golden_apple") >= 1 && count("cooked_beef") >= 8 && count("cobblestone") >= 32, "blocks " + count("cobblestone") + ", food " + count("cooked_beef"));
        int stored = inChests(net.minecraft.world.item.Items.RAW_IRON);
        cmd("setblock 3 -60 3 air");
        sleep(10);
        check("the foreign chest was not used", inChests(net.minecraft.world.item.Items.RAW_IRON) == stored, "");
        check("nobody died", deaths == before && get(() -> p().isAlive()), "");
        turn("afkmining", false);
        check("chests may be broken again", get(() -> baritone.api.BaritoneAPI.getSettings().blocksToDisallowBreaking.value.isEmpty()), "");
    }

    /** Raw iron in the numbered backpack, read in its own window. */
    private int inBackpack(int number) throws InterruptedException {
        on(() -> Stores.openBackpack(p(), number));
        until(() -> Stores.BACKPACK.isOpen(p()), 5);
        sleep(15);
        int n = get(() -> Stores.BACKPACK.isOpen(p()) ? Stores.BACKPACK.read(p()).getOrDefault("minecraft:raw_iron", 0) : -1);
        on(() -> p().closeContainer());
        sleep(5);
        return n;
    }

    /** Two small backpacks, then a chest; a zombie comes while the second one is filled. */
    private void backpack() throws Exception {
        reset();
        set("afkmining", "kisten", true);
        equip(true);
        cmd("item replace entity @p hotbar.5 with chest 4");
        cmd("item replace entity @p hotbar.6 with sophisticatedbackpacks:backpack");
        cmd("item replace entity @p inventory.0 with sophisticatedbackpacks:backpack");
        for (int i = 0; i < 28; i++) cmd("setblock " + (i % 7 * 3 - 9) + " -60 " + (8 + i / 7 * 3) + " diamond_ore");
        set("abbauen", "bloecke", new java.util.ArrayList<>(java.util.Arrays.asList("minecraft:diamond_ore")));
        sleep(20);
        check("two backpacks are seen", get(() -> Stores.backpacks(p())) == 2, get(() -> Stores.backpacks(p())));
        int before = deaths, all = 0;
        turn("afkmining", true);
        for (int run = 1; run <= 3; run++) {
            int was = get(() -> count0or(net.minecraft.world.item.Items.RAW_IRON));
            for (int i = 0; i < 26; i++) cmd("give @p raw_iron 64");
            until(() -> count0or(net.minecraft.world.item.Items.RAW_IRON) >= was + 64 * 20, 10);
            sleep(5);
            boolean opened = until(() -> Modules.AFK_MINING.storing(), 30);
            if (run == 2) cmd("summon zombie 4 -60 4 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
            boolean done = until(() -> count0or(net.minecraft.world.item.Items.RAW_IRON) <= 256 && !Modules.AFK_MINING.storing(), 60);
            if (run == 2) until(() -> alive0("zombie") == 0, 30);
            check("inventory is emptied, run " + run, opened && done, get(() -> count0or(net.minecraft.world.item.Items.RAW_IRON)) + " raw iron carried");
        }
        turn("afkmining", false);
        sleep(10);
        int first = inBackpack(0), second = inBackpack(1), chest = inChests(net.minecraft.world.item.Items.RAW_IRON), carried = get(() -> count0or(net.minecraft.world.item.Items.RAW_IRON));
        int ground = get(() -> {
            int n = 0;
            for (Entity e : MC().level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.item.ItemEntity i && i.getItem().is(net.minecraft.world.item.Items.RAW_IRON)) n += i.getItem().getCount();
            return n;
        });
        check("nothing is lost", first + second + chest + carried + ground == 3 * 26 * 64 && first > 0 && second > 0 && chest > 0,
                "backpacks " + first + " and " + second + ", chests " + chest + ", carried " + carried + ", on the ground " + ground + " of " + 3 * 26 * 64);
        check("both backpacks and own things are still there", get(() -> Stores.backpacks(p())) == 2 && count("diamond_sword") == 1 && count("diamond_pickaxe") == 1, "");
        check("nobody died", deaths == before && get(() -> p().isAlive()), "");
    }

    private static final String IRON = "raw_iron";

    /** Everything in the worn backpack, whatever it is. */
    private int inWorn(String item) throws InterruptedException {
        on(() -> Stores.openBackpack(p(), 0));
        until(() -> Stores.BACKPACK.isOpen(p()), 5);
        sleep(15);
        int n = get(() -> Stores.BACKPACK.isOpen(p()) ? Stores.BACKPACK.read(p()).getOrDefault("minecraft:" + item, 0) : -1);
        on(() -> p().closeContainer());
        sleep(5);
        return n;
    }

    /** A backpack in a Curios slot takes what is mined, also below the pause menu and with a marked base. */
    private void wornBag() throws Exception {
        // The test world starts without places for Curios, they come with the data packs.
        cmd("reload");
        sleep(100);
        String[] marks = {"ecke1", "16 -60 -5 overworld", "ecke2", "22 -57 5 overworld"};
        for (String kind : List.of("nothing open", "pause menu open", "base marked, way home off", "base marked")) {
            plain(marks);
            cmd("curios clear @p");
            equip(true);
            cmd("curios replace back 0 @p with sophisticatedbackpacks:diamond_backpack");
            // In a large pack the reload takes its time.
            until(() -> Stores.backpacks(p()) > 0, 90);
            set("afkmining", "kisten", true);
            cmd("fill -23 -60 -20 -21 -58 20 diamond_ore");
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
            if (kind.startsWith("base")) {
                cmd("fill 16 -61 -5 22 -56 5 stone_bricks hollow");
                cmd("setblock 16 -60 0 oak_door[half=lower,facing=east]");
                cmd("setblock 16 -59 0 oak_door[half=upper,facing=east]");
                cmd("setblock 20 -60 3 chest");
                for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
                cmd("tp @p -12.5 -60 0.5");
                sleep(60);
            }
            sleep(20);
            check("the worn backpack is seen, " + kind, get(() -> Stores.backpacks(p())) == 1, get(() -> Stores.backpacks(p())));
            if (kind.startsWith("base")) turn("heimkehr", kind.equals("base marked"));
            // In a world of one player the real one stops the game; on a server it does not.
            if (kind.startsWith("pause")) on(() -> MC().setScreen(new net.minecraft.client.gui.screens.PauseScreen(true) {
                @Override public boolean isPauseScreen() { return false; }
            }));
            turn("afkmining", true);
            sleep(20);
            if (kind.startsWith("pause")) check("the pause menu is open", get(() -> MC().screen instanceof net.minecraft.client.gui.screens.PauseScreen), "");
            for (int i = 0; i < 30; i++) cmd("give @p raw_iron 64");
            until(() -> count0or(net.minecraft.world.item.Items.RAW_IRON) >= 64 * 20, 10);
            boolean emptied = until(() -> count0or(net.minecraft.world.item.Items.RAW_IRON) <= 256, 90);
            int diamonds = count("diamond");
            boolean on = until(() -> count0or(net.minecraft.world.item.Items.DIAMOND) > diamonds, 60);
            check("the worn backpack is filled and mining goes on, " + kind, emptied && on && get(() -> m("afkmining").enabled.value) && parked().equals("null"), "emptied " + emptied + ", mines on " + on + ", end " + parked() + ", iron carried " + count(IRON));
            turn("afkmining", false);
            sleep(10);
            int packed = inWorn(IRON);
            check("the iron is in the worn backpack, " + kind, packed > 1000, packed);
        }
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        cmd("curios clear @p");
    }

    /** With the backpack full too it goes home, empties both there and goes on at the same place. Without a way it waits walled in and tells why. */
    private void haulHome() throws Exception {
        cmd("reload");
        sleep(100);
        String[] marks = {"ecke1", "6 -60 -5 overworld", "ecke2", "16 -57 5 overworld"};
        for (String kind : List.of("free way", "time nearly over", "home shut", "way back shut", "way back shut farther off")) {
            plain(marks);
            cmd("curios clear @p");
            equip(true);
            cmd("curios replace back 0 @p with sophisticatedbackpacks:backpack");
            // In a large pack the reload takes its time.
            until(() -> Stores.backpacks(p()) > 0, 90);
            set("afkmining", "kisten", true);
            cmd("fill 6 -61 -5 16 -56 5 stone_bricks hollow");
            cmd("setblock 6 -60 0 oak_door[half=lower,facing=east]");
            cmd("setblock 6 -59 0 oak_door[half=upper,facing=east]");
            for (int z : new int[] {-4, -2, 2, 4}) cmd("setblock 15 -60 " + z + " barrel");
            // The place to mine lies farther away than the margin around the base.
            cmd("fill -62 -61 -8 -25 -61 8 stone");
            cmd("fill -62 -60 -8 -25 -56 8 air");
            cmd("fill -60 -60 -6 -58 -58 6 diamond_ore");
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
            for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
            cmd("tp @p 9.5 -60 0.5");
            until(() -> Modules.HOME.survey.complete() && Modules.HOME.shutIn() == null, 30);
            turn("heimkehr", true);
            // Something of the player's own lies in the backpack and stays there.
            cmd("give @p gold_ingot 7");
            sleep(10);
            on(() -> Stores.openBackpack(p(), 0));
            until(() -> Stores.BACKPACK.isOpen(p()), 5);
            sleep(15);
            on(() -> p().containerMenu.slots.stream().filter(s -> s.container == p().getInventory() && s.getItem().is(net.minecraft.world.item.Items.GOLD_INGOT)).findFirst()
                    .ifPresent(s -> MC().gameMode.handleInventoryMouseClick(p().containerMenu.containerId, s.index, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, p())));
            sleep(5);
            on(() -> p().closeContainer());
            cmd("tp @p -50.5 -60 0.5");
            sleep(40);
            set("afkmining", "minuten", kind.startsWith("time") ? 5.0 : 0.0);
            turn("afkmining", true);
            sleep(60);
            for (int i = 0; i < 26; i++) cmd("give @p raw_iron 64");
            until(() -> count0or(net.minecraft.world.item.Items.RAW_IRON) >= 64 * 20, 10);
            if (kind.startsWith("time")) on(() -> { try {
                var f = com.sxwxbxr.kyrox.modules.AfkMining.class.getDeclaredField("started");
                f.setAccessible(true);
                f.setLong(Modules.AFK_MINING, System.currentTimeMillis() - 265_000);
            } catch (ReflectiveOperationException x) { throw new RuntimeException(x); } });
            for (int i = 0; i < 30; i++) cmd("give @p raw_iron 64");
            BlockPos shut = kind.startsWith("home") ? get(() -> Modules.HOME.exit()) : null;
            if (shut != null) cmd("fill " + (shut.getX() - 2) + " -62 " + (shut.getZ() - 2) + " " + (shut.getX() + 2) + " -56 " + (shut.getZ() + 2) + " bedrock hollow");
            boolean goes = until(() -> Modules.HOME.running(), 150);
            BlockPos place = get(() -> p().blockPosition()), trap = null;
            if (kind.startsWith("way back")) {
                // Caught on the way, far from the place and from the base.
                until(() -> p().getX() > 6, 120);
                until(() -> !Modules.HOME.running() && p().getX() < (kind.endsWith("off") ? -16 : -6), 120);
                trap = get(() -> p().blockPosition());
                cmd("fill " + (trap.getX() - 4) + " -61 " + (trap.getZ() - 4) + " " + (trap.getX() + 4) + " -55 " + (trap.getZ() + 4) + " bedrock hollow");
            }
            if (kind.equals("free way")) {
                // It fetches food of a kind it did not have before.
                cmd("item replace block 15 -60 2 container.0 with bread 64");
                cmd("clear @p cooked_beef");
                // The chat is open at the moment the backpack is to be emptied.
                boolean[] chat = {false};
                java.util.function.Consumer<net.neoforged.neoforge.client.event.ClientTickEvent.Pre> type = e -> {
                    if (chat[0] || !field(Modules.HOME, "leg").toString().equals("UNPACK") || (boolean) field(Modules.HOME, "unpacking")) return;
                    chat[0] = true;
                    MC().setScreen(new net.minecraft.client.gui.screens.ChatScreen(""));
                };
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(net.neoforged.neoforge.client.event.ClientTickEvent.Pre.class, type);
                boolean typed = until(() -> chat[0], 200);
                sleep(60);
                check("does not open the backpack while the player writes", typed && get(() -> MC().screen instanceof net.minecraft.client.gui.screens.ChatScreen && !(boolean) field(Modules.HOME, "unpacking")), String.valueOf(get(() -> MC().screen)));
                net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(type);
                on(() -> MC().setScreen(null));
                boolean stored = until(() -> !Modules.HOME.running(), 200);
                boolean there = until(() -> p().blockPosition().closerThan(place, 4), 120);
                int diamonds = count("diamond");
                boolean on = until(() -> count0or(net.minecraft.world.item.Items.DIAMOND) > diamonds, 60);
                check("goes home with a full backpack, and back to the same place", goes && stored && there && on, goes + " " + stored + " " + there + " " + on + ", at " + get(() -> p().blockPosition().subtract(place).toShortString()) + " from it, end " + parked());
                check("food from home stays with the player", count("bread") > 0, count("bread"));
                turn("afkmining", false);
                int iron = inWorn(IRON), gold = inWorn("gold_ingot");
                cmd("tp @p 9.5 -60 0.5");
                sleep(20);
                int home = 0;
                for (int z : new int[] {-4, -2, 2, 4}) home += Math.max(0, inBox(new BlockPos(15, -60, z), IRON));
                check("the backpack is emptied too, own things stay in it", iron == 0 && gold == 7 && home > 26 * 64, "iron in it " + iron + ", gold " + gold + ", iron at home " + home);
            } else if (kind.startsWith("time")) {
                boolean over = until(() -> !parked().equals("null"), 240);
                check("ends at home when the time is too short for the way back", goes && over && parked().contains("The time is up, everything stored") && get(() -> p().getX()) > -20, parked() + ", at x " + get(() -> p().getX()));
            } else {
                boolean over = until(() -> !parked().equals("null"), 400), safe = over && until(() -> Modules.SHELTER.closed(), 60);
                check("walls itself in and tells why, " + kind, safe && parked().contains(kind.startsWith("home") ? "could not go home: No way out of the base" : "No way back to the place"), goes + " " + over + " " + safe + ", " + parked());
            }
            turn("afkmining", false);
            sleep(10);
            if (trap != null) cmd("fill " + (trap.getX() - 4) + " -60 " + (trap.getZ() - 4) + " " + (trap.getX() + 4) + " -55 " + (trap.getZ() + 4) + " air");
            if (shut != null) cmd("fill " + (shut.getX() - 2) + " -62 " + (shut.getZ() - 2) + " " + (shut.getX() + 2) + " -56 " + (shut.getZ() + 2) + " air");
        }
        check("the connection may break while the backpack is emptied", get(() -> {
            try {
                var unpacking = Modules.HOME.getClass().getDeclaredField("unpacking");
                unpacking.setAccessible(true);
                unpacking.setBoolean(Modules.HOME, true);
                var stop = Modules.HOME.getClass().getDeclaredMethod("stop", net.minecraft.client.player.LocalPlayer.class);
                stop.setAccessible(true);
                stop.invoke(Modules.HOME, (Object) null);
                return !unpacking.getBoolean(Modules.HOME);
            } catch (ReflectiveOperationException x) {
                return false;
            }
        }), "");
        set("afkmining", "minuten", 0.0);
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        cmd("curios clear @p");
    }

    private static boolean good() {
        for (int i = 0; i < 36; i++) {
            var s = p().getInventory().getItem(i);
            if (s.is(net.minecraft.world.item.Items.IRON_PICKAXE) && s.getDamageValue() < 10) return true;
        }
        return false;
    }

    private static int blocksAround(String... ids) {
        int n = 0;
        for (BlockPos at : BlockPos.betweenClosed(-8, -61, -8, 8, -56, 8)) for (String id : ids)
            if (BuiltInRegistries.BLOCK.getKey(MC().level.getBlockState(at).getBlock()).toString().equals("minecraft:" + id)) n++;
        return n;
    }

    /** A nearly broken iron pickaxe and this material. @param kept what must still be there afterwards, as "item count" */
    private void restock(String name, boolean possible, Runnable meanwhile, List<String> items, String... kept) throws Exception {
        reset();
        cmd("item replace entity @p hotbar.0 with diamond_sword");
        cmd("item replace entity @p hotbar.1 with iron_pickaxe[damage=225]");
        for (String i : items) cmd("give @p " + i);
        sleep(10);
        set("nachschub", "werkzeuge", new java.util.ArrayList<>(List.of("minecraft:iron_pickaxe")));
        int before = deaths;
        long start = System.currentTimeMillis();
        turn("nachschub", true);
        if (meanwhile != null) {
            until(() -> Modules.RESTOCK.running(), 10);
            sleep(15);
            meanwhile.run();
        }
        boolean made = until(() -> good() && !Modules.RESTOCK.running(), possible ? 90 : 12);
        double took = (System.currentTimeMillis() - start) / 1000.0;
        sleep(10);
        StringBuilder wrong = new StringBuilder();
        for (String k : kept) {
            String[] w = k.split(" ");
            if (count(w[0]) != Integer.parseInt(w[1])) wrong.append(w[0]).append(' ').append(count(w[0])).append(" instead of ").append(w[1]).append("; ");
        }
        int left = get(() -> blocksAround("crafting_table", "furnace", "blast_furnace"));
        check("restock " + name, made == possible && wrong.isEmpty() && left == 0 && deaths == before && get(() -> MC().screen == null),
                String.format("made %b in %.1f s, blocks left %d, %s", made, took, left, wrong));
        turn("nachschub", false);
        turn("autofight", false);
    }

    private void restock() throws Exception {
        // Whoever owns an iron pickaxe has unlocked planks and sticks long ago.
        cmd("recipe give @p *");
        List<String> plain = List.of("iron_ingot 3", "stick 2", "crafting_table");
        restock("from ingots, sticks and a table", true, null, plain, "crafting_table 1", "iron_ingot 0", "stick 0", "iron_pickaxe 2");
        if (BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.parse("crafting_on_a_stick:crafting_table")))
            restock("with crafting on a stick", true, null, List.of("iron_ingot 3", "stick 2", "crafting_on_a_stick:crafting_table"), "iron_ingot 0");
        restock("table and sticks from a log", true, null, List.of("iron_ingot 3", "oak_log 2"), "iron_ingot 0");
        restock("raw iron and a furnace", true, null, List.of("raw_iron 3", "stick 2", "crafting_table", "furnace", "coal 2"), "furnace 1", "crafting_table 1", "raw_iron 0", "coal 1");
        restock("raw iron without a furnace", true, null, List.of("raw_iron 3", "stick 2", "crafting_table", "cobblestone 20", "coal 2"), "furnace 1", "crafting_table 1", "cobblestone 12");
        restock("one ingot short", false, null, List.of("iron_ingot 2", "stick 2", "crafting_table"), "iron_ingot 2", "stick 2", "crafting_table 1");
        List<String> full = new java.util.ArrayList<>(plain);
        for (int i = 0; i < 31; i++) full.add("dirt 64");
        restock("full inventory", false, null, full, "iron_ingot 3", "stick 2", "crafting_table 1", "dirt " + 31 * 64);
        restock("zombie in between", true, () -> {
            m("autofight").enabled.value = true;
            cmd("summon zombie 5 -60 5 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
        }, List.of("raw_iron 3", "stick 2", "crafting_table", "furnace", "coal 2"), "furnace 1", "crafting_table 1");
        restock("twice in a row", true, null, List.of("iron_ingot 6", "stick 4", "crafting_table"), "iron_ingot 3", "stick 2");
        cmd("clear @p iron_pickaxe");
        cmd("item replace entity @p hotbar.0 with iron_pickaxe[damage=225]");
        sleep(5);
        turn("nachschub", true);
        check("second one", until(() -> good() && !Modules.RESTOCK.running(), 60), "ingots left " + count("iron_ingot"));
        turn("nachschub", false);
    }

    private static int count0or(net.minecraft.world.item.Item item) {
        return p().getInventory().countItem(item);
    }

    /** A witch, a creeper and a skeleton around somebody who is hurt already. */
    /** Four zombies on both sides and partly inside the player with little health left, in a tunnel, on a step and in the open. */
    private void blast() throws Exception {
        cmd("difficulty hard");
        cmd("gamerule doMobSpawning false");
        int rounds = Integer.getInteger("kyrox.selftest.rounds", 16), died = 0, left = 0, cleared = 0;
        for (int round = 0; round < rounds; round++) {
            reset();
            equip(true);
            for (String part : List.of("head helmet", "chest chestplate", "legs leggings", "feet boots")) cmd("item replace entity @p armor." + part.split(" ")[0] + " with iron_" + part.split(" ")[1]);
            cmd("item replace entity @p hotbar.0 with iron_sword");
            cmd("item replace entity @p inventory.0 with cobblestone 64");
            cmd("item replace entity @p weapon.offhand with shield");
            cmd("fill -5 -60 -12 5 -56 12 stone");
            cmd("fill -1 -60 -9 1 -58 9 air");
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
            set("afkmining", "kisten", false);
            set("afkmining", "verlassen", true);
            turn("autofight", true);
            turn("afkmining", true);
            on(BaritoneLink::stop);
            sleep(10);
            // Every way they can come: together from one side, from both, close behind each other.
            List<String> at = List.of(List.of("0.5 -60 6.5", "-0.4 -60 7.5"), List.of("0.5 -60 6.5", "0.5 -60 -5.5"), List.of("1.4 -60 5.0", "-0.4 -60 5.0"), List.of("0.5 -60 4.5", "0.5 -60 -4.0"), List.of("0.5 -60 1.9", "0.5 -60 -5.5")).get(round % 5);
            for (String a : at) cmd("summon creeper " + a + " {PersistenceRequired:1b}");
            cmd("summon skeleton 0.5 -60 8.5 {PersistenceRequired:1b,HandItems:[{id:\"minecraft:bow\"},{}]}");
            int before = deaths;
            float[] low = {20};
            until(() -> alive0("creeper") == 2, 5);
            boolean over = until(() -> {
                if (p() == null) return true;
                low[0] = Math.min(low[0], p().getHealth());
                return deaths > before || alive0("creeper") + alive0("skeleton") == 0;
            }, 25);
            boolean dead = deaths > before, gone = get(() -> p() == null);
            if (dead) died++;
            else if (gone) left++;
            else if (over) cleared++;
            LOG.info("SELFTEST blast round {} way {}: died {}, left {}, lowest {}, all killed {}, {}", round, round % 5, dead, gone, low[0], over && !dead && !gone, gone ? leftBecause().replaceAll("\\s+", " ") : get(() -> Modules.AUTO_FIGHT.status()));
            if (gone) break;
            turn("afkmining", false);
            turn("autofight", false);
            on(Modules.SHELTER::reset);
            if (get(() -> !p().isAlive())) { on(() -> p().respawn()); sleep(40); }
        }
        check("unattended among creepers", died == 0 && left == 0, "died " + died + ", left " + left + ", all killed " + cleared + " of " + rounds);
    }

    /** Walled in together with a zombie, with little health and something to eat. */
    private void guest() throws Exception {
        cmd("difficulty hard");
        cmd("gamerule doMobSpawning false");
        for (int round = 0; round < 5; round++) {
            reset();
            equip(true);
            cmd("item replace entity @p hotbar.0 with iron_sword");
            cmd("damage @p 10 minecraft:generic_kill");
            sleep(3);
            int before = deaths;
            cmd("execute at @p run summon zombie ~ ~ ~ {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\",count:1}]}");
            until(() -> alive0("zombie") == 1, 5);
            // Without it nobody would fight when the walls do not close.
            turn("autofight", true);
            on(() -> Modules.SHELTER.start(p(), 1, 0, false));
            float[] low = {20};
            boolean[] closed = {false};
            boolean dead = until(() -> {
                low[0] = Math.min(low[0], p().getHealth());
                closed[0] |= Modules.SHELTER.closed();
                return deaths > before || alive0("zombie") == 0;
            }, 15);
            check("kills whoever is walled in with it " + round, dead && deaths == before && closed[0], "closed " + closed[0] + ", lowest " + low[0] + ", deaths " + (deaths - before));
            turn("autofight", false);
            on(Modules.SHELTER::reset);
            cmd("kill @e[type=zombie]");
        }
        cmd("difficulty normal");
    }

    /** Somebody hits through the closed walls and sets on fire, as a pack monster did. */
    private void leak() throws Exception {
        for (int round = 0; round < 3; round++) {
            reset();
            equip(true);
            cmd("gamerule doMobSpawning false");
            cmd("give @p cobblestone 64");
            sleep(20);
            int before = deaths;
            cmd("summon skeleton 0.5 -60 3.5 {NoAI:1b,PersistenceRequired:1b,HandItems:[{id:\"minecraft:iron_sword\",count:1},{}],ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
            turn("autofight", true);
            on(() -> Modules.SHELTER.start(p(), 0, 1, false));
            boolean closed = until(() -> Modules.SHELTER.closed(), 5);
            // Magic, because the shield would stop a blow.
            cmd("damage @p 1 minecraft:indirect_magic by @e[type=skeleton,limit=1]");
            boolean out = false;
            float low = 20;
            for (int i = 0; i < 20 && !out && deaths == before; i++) {
                cmd("damage @p 2 minecraft:on_fire");
                sleep(12);
                low = Math.min(low, get(() -> p().getHealth()));
                out = !get(() -> Modules.SHELTER.running());
            }
            check("leaves walls that do not hold, run " + round, closed && out && deaths == before, "closed " + closed + ", out " + out + ", lowest health " + low);
            turn("autofight", false);
            on(Modules.SHELTER::reset);
        }
    }

    private void crowd() throws Exception {
        crowd(-1);
    }

    /** The same in the MekaSuit. @param charge percent, or -1 for iron */
    private void crowd(double charge) throws Exception {
        cmd("difficulty hard");
        cmd("gamerule doMobSpawning false");
        int rounds = Integer.getInteger("kyrox.selftest.rounds", 9), died = 0, left = 0, cleared = 0;
        double sum = 0;
        for (int round = 0; round < rounds; round++) {
            int kind = round % 3;
            String where = List.of("tunnel", "step", "open").get(kind);
            reset();
            for (String part : List.of("head", "chest", "legs", "feet"))
                cmd("item replace entity @p armor." + part + " with iron_" + (part.equals("head") ? "helmet" : part.equals("chest") ? "chestplate" : part.equals("legs") ? "leggings" : "boots"));
            if (charge >= 0) suit(charge);
            cmd("item replace entity @p hotbar.0 with iron_sword");
            cmd("item replace entity @p hotbar.1 with iron_pickaxe");
            cmd("item replace entity @p inventory.0 with cobblestone 64");
            cmd("item replace entity @p inventory.1 with cooked_beef 64");
            cmd("item replace entity @p weapon.offhand with shield");
            if (kind < 2) {
                cmd("fill -4 -60 -12 4 -56 12 stone");
                cmd("fill -1 -60 -10 1 -58 10 air");
            }
            if (kind == 1) {
                // Stands on the edge of a step, with zombies above and below.
                cmd("fill -1 -60 -10 1 -60 0 stone");
                cmd("tp @p 0.5 -59 0.8 0 0");
                sleep(10);
            }
            cmd("damage @p 6.5 minecraft:generic_kill");
            // Until it no longer counts as lost lately.
            cmd("gamerule naturalRegeneration false");
            sleep(70);
            cmd("gamerule naturalRegeneration true");
            for (String at : List.of("0.5 ~ 0.9", "0.9 ~ -0.2", "0.1 -60 1.9", "0.9 ~ -1.4")) cmd("execute at @p run summon zombie " + at + " {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
            float[] low = {20};
            int[] built = {0, 0};
            boolean[] gone = new boolean[1];
            java.util.Set<String> seen = new java.util.LinkedHashSet<>();
            int before = deaths;
            long start = System.currentTimeMillis();
            turn("autofight", true);
            boolean over = until(() -> {
                low[0] = Math.min(low[0], p().getHealth());
                // The rule by which unattended mining leaves the world.
                double losing = Modules.AUTO_FIGHT.losing();
                gone[0] |= !Modules.SHELTER.closed() && losing > 0 && p().getHealth() - losing <= 4;
                if (Modules.SHELTER.running() && !Modules.SHELTER.closed()) built[0]++;
                if (Modules.SHELTER.closed()) built[1] = 1;
                seen.add(Modules.AUTO_FIGHT.status().replaceAll("  .*", "") + (Modules.SHELTER.running() ? Modules.SHELTER.closed() ? " [closed]" : " [building]" : ""));
                return deaths > before || alive0("zombie") == 0;
            }, 30);
            boolean dead = deaths > before;
            if (dead) died++;
            else if (gone[0]) left++;
            if (over && !dead) cleared++;
            sum += dead ? 0 : low[0];
            LOG.info("SELFTEST crowd {} {}: died {}, would leave {}, lowest {}, {} s, zombies left {}, open walls for {} looks, closed {}, {}", round, where, dead, gone[0], low[0], (System.currentTimeMillis() - start) / 1000, alive("zombie"), built[0], built[1], seen);
            turn("autofight", false);
            on(Modules.SHELTER::reset);
            if (get(() -> !p().isAlive())) { on(() -> p().respawn()); sleep(40); }
        }
        LOG.info("SELFTEST crowd sum, charge " + charge + ": of {} died {}, would leave {}, all killed {}, lowest health on average {}", rounds, died, left, cleared, sum / rounds);
        check("survives four at arm's length", died == 0 && left == 0, "died " + died + ", would leave " + left);
    }

    private void siege() throws Exception {
        cmd("time set midnight");
        for (int run = 1; run <= 5; run++) {
            reset();
            equip(true);
            cmd("item replace entity @p hotbar.2 with cooked_beef 16");
            cmd("fill -5 -60 -5 5 -57 5 stone outline");
            cmd("fill -4 -60 -4 4 -57 4 air");
            cmd("damage @p 13 minecraft:magic");
            for (String e : List.of("witch 3 -60 3 {PersistenceRequired:1b}", "creeper -4 -60 3 {PersistenceRequired:1b}",
                    "skeleton 3 -60 -4 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}],HandItems:[{id:\"minecraft:bow\"},{}]}")) cmd("summon " + e);
            float[] low = {20};
            int before = deaths;
            long start = System.currentTimeMillis();
            turn("autofight", true);
            boolean won = until(() -> { low[0] = Math.min(low[0], p().getHealth()); return deaths > before || alive0("witch") + alive0("creeper") + alive0("skeleton") == 0; }, 90);
            check("siege, run " + run, won && deaths == before, String.format("%.0f s, lowest health %.1f, deaths %d, left: witch %d creeper %d skeleton %d, %s", (System.currentTimeMillis() - start) / 1000.0, low[0],
                    deaths - before, alive("witch"), alive("creeper"), alive("skeleton"), get(() -> Modules.AUTO_FIGHT.status())));
            turn("autofight", false);
        }
        cmd("time set noon");
    }

    /** Unattended mining with nothing to mine; the change is made right after the start. */
    private void mineNothing(String... changes) throws Exception {
        reset();
        equip(true);
        cmd("gamerule doMobSpawning false");
        // Out in the open it would go on searching for ever.
        cmd("fill -8 -61 -8 8 -55 8 bedrock outline");
        set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
        set("afkmining", "kisten", false);
        turn("afkmining", true);
        check("afk mining starts", get(() -> m("afkmining").enabled.value), "");
        for (String c : changes) cmd(c);
    }

    /** The base stands between the mine and the start point: the straight way home would go through its walls. */
    private void home(int rounds) throws Exception {
        String[] marks = {"ecke1", "6 -61 -5 overworld", "ecke2", "16 -56 5 overworld", "start", "3 -60 0 overworld", "lager1", "12 -60 -4 overworld", "lager2", "14 -58 4 overworld"};
        List<String> cases = List.of("full", "hungry", "toolless", "shut", "grid", "time", "typed", "buried", "nothing", "deep");
        int good = 0;
        for (int round = 0; round < rounds; round++) {
            String kind = cases.get(round % cases.size());
            reset();
            equip(true);
            cmd("gamerule doMobSpawning false");
            cmd("fill 6 -61 -5 16 -56 5 stone_bricks hollow");
            cmd("setblock 6 -60 0 oak_door[half=lower,facing=east]");
            cmd("setblock 6 -59 0 oak_door[half=upper,facing=east]");
            cmd("setblock 14 -60 -2 chest[facing=west]{Items:[{Slot:0b,id:\"minecraft:bread\",count:64},{Slot:1b,id:\"minecraft:diamond_pickaxe\",count:1},{Slot:2b,id:\"minecraft:bread\",count:64}]}");
            cmd("setblock 14 -60 0 barrel");
            cmd("setblock 14 -60 2 chest[facing=west]");
            if (kind.equals("grid")) {
                cmd("fill 14 -60 -2 14 -60 2 air");
                cmd("setblock 15 -60 3 chest{Items:[{Slot:0b,id:\"minecraft:bread\",count:64}]}");
                cmd("setblock 13 -60 3 refinedstorage:creative_controller");
                cmd("setblock 14 -60 3 refinedstorage:external_storage[direction=east]");
                cmd("setblock 12 -60 3 refinedstorage:grid");
            }
            cmd("fill 36 -60 -6 48 -52 6 " + (kind.equals("deep") ? "stone" : "air"));
            if (kind.equals("deep")) cmd("fill 40 -60 -1 43 -58 1 diamond_ore");
            else {
                // Farther off than the margin, in which nothing is dug.
                cmd("fill 39 -60 -4 44 -56 4 stone");
                cmd("fill 40 -60 -3 43 -57 3 diamond_ore");
            }
            cmd(kind.equals("deep") ? "fill 39 -60 0 39 -59 0 air" : "say near");
            cmd(kind.equals("deep") ? "tp @p 39.5 -60 0.5" : "tp @p 37.5 -60 0.5");
            sleep(20);
            Map<BlockPos, net.minecraft.world.level.block.Block> house = get(SelfTest::land);
            for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], kind.equals("typed") ? "" : marks[i + 1]);
            // The scan looks again every five seconds, until then it still knows the chests of the round before.
            sleep(160);
            // Three blocks too high, and no base at all.
            set("heimkehr", "koordinaten", kind.equals("typed") ? "3, -57, 0" : "");
            set("afkmining", "minuten", kind.equals("time") || kind.equals("nothing") ? 0.1 : 0.0);
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
            turn("heimkehr", true);
            turn("afkmining", true);
            sleep(60);
            boolean started = get(() -> m("afkmining").enabled.value);
            if (kind.equals("buried")) cmd("fill 38 -60 -4 38 -56 4 stone");
            if (kind.equals("time")) cmd("give @p raw_iron 320");
            if (kind.equals("nothing")) cmd("give @p cooked_beef 64");
            if (kind.equals("full") || kind.equals("shut") || kind.equals("typed") || kind.equals("buried") || kind.equals("deep")) for (int i = 0; i < 34; i++) cmd("give @p raw_iron 64");
            if (kind.equals("hungry")) { cmd("clear @p cooked_beef"); cmd("effect give @p hunger 20 255 true"); }
            if (kind.equals("grid")) { cmd("give @p raw_iron 320"); cmd("clear @p cooked_beef"); cmd("effect give @p hunger 20 255 true"); }
            if (kind.equals("toolless")) cmd("clear @p diamond_pickaxe");
            if (kind.equals("shut")) { cmd("setblock 6 -59 0 stone_bricks"); cmd("setblock 6 -60 0 stone_bricks"); sleep(5); house = get(SelfTest::land); }
            boolean left = until(() -> Modules.HOME.running(), 60);
            boolean back = until(() -> !Modules.HOME.running(), 120);
            sleep(20);
            String end = parked();
            boolean fine = switch (kind) {
                // The wall of "buried" is open at its sides.
                case "full", "deep", "buried" -> count("raw_iron") == 0 && end.equals("null");
                case "grid" -> count("bread") >= 32 && count("raw_iron") == 0 && end.equals("null");
                case "hungry" -> count("bread") >= 32 && end.equals("null");
                case "toolless" -> count("diamond_pickaxe") == 1 && end.equals("null");
                case "time" -> count("raw_iron") == 0 && end.contains("time is up, everything stored");
                case "nothing" -> end.contains("time is up");
                case "typed" -> end.contains("Inventory full, back at the exit") && get(() -> p().blockPosition().distManhattan(new BlockPos(3, -60, 0))) <= 1;
                default -> end.contains("without digging");
            };
            Map<BlockPos, net.minecraft.world.level.block.Block> before = house, now = get(SelfTest::land);
            var changed = now.keySet().stream().filter(at -> now.get(at) != before.get(at) && at.getX() > 5 && at.getX() < 18).toList();
            String at = get(() -> p() == null ? "gone" : p().blockPosition().toShortString());
            check("way home, " + kind + ", run " + round, started && left && back && fine && changed.isEmpty(), "started " + started + ", left " + left + ", back " + back + ", changed " + changed + ", at " + at + ", end " + end);
            if (started && left && back && fine && changed.isEmpty()) good++;
            if (kind.equals("time")) {
                boolean shut = until(() -> Modules.SHELTER.closed(), 20);
                var all = get(SelfTest::land);
                var close = all.keySet().stream().filter(b -> b.getX() >= 3 && b.getX() < 18 && Math.abs(b.getZ()) < 9 && b.getY() >= -60 && !all.get(b).defaultBlockState().isAir() && !before.containsKey(b)).toList();
                check("the shelter stands off the base", shut && close.isEmpty(), "closed " + shut + ", too close " + close + ", at " + get(() -> p().blockPosition().toShortString()));
            }
            if (kind.equals("hungry") || kind.equals("grid")) {
                set("heimkehr", "suche", "bread");
                sleep(5);
                List<?> found = get(() -> (List<?>) m("heimkehr").settings.stream().filter(v -> v.key.equals("funde")).findFirst().orElseThrow().value);
                BlockPos box = kind.equals("grid") ? new BlockPos(15, -60, 3) : new BlockPos(14, -60, -2);
                int bread = MC().getSingleplayerServer() == null ? -1 : MC().getSingleplayerServer().submit(() -> ((net.minecraft.world.Container) MC().getSingleplayerServer().overworld().getBlockEntity(box)).countItem(net.minecraft.world.item.Items.BREAD)).join();
                check("finds the bread in the storage", bread == 0 || kind.equals("grid") ? found.isEmpty() : found.size() == 1 && found.get(0).toString().contains(bread < 0 ? " Bread" : " " + bread + " "), found + ", in the chest " + bread);
                if (kind.equals("hungry")) {
                    MenuScreen[] screen = new MenuScreen[1];
                    on(() -> {
                        MC().setScreen(screen[0] = new MenuScreen());
                        screen[0].show(Module.Category.BARITONE, m("heimkehr"));
                    });
                    sleep(6);
                    shot("panel-home");
                    on(() -> MC().setScreen(null));
                }
            }
            turn("afkmining", false);
            turn("heimkehr", false);
        }
        LOG.info("SELFTEST ways home {} of {}, mixins {}", good, rounds, System.getProperty("kyrox.mixins"));
    }

    /** Names of the waypoints at a place. Set by the probe when JourneyMap is there. */
    static java.util.function.Function<BlockPos, List<String>> marks;

    /** Plans for real items of the pack, each played through on paper. */
    private void procure() throws Exception {
        reset();
        cmd("clear @p");
        // Marks of an earlier part would look for machines elsewhere.
        for (String k : List.of("ecke1", "ecke2", "start", "lager1", "lager2")) set("heimkehr", k, "");
        cmd("setblock 3 -60 2 furnace");
        cmd("setblock 3 -60 3 mekanism:enrichment_chamber");
        sleep(10);
        for (String id : List.of("minecraft:enchanting_table", "minecraft:piston", "mekanism:metallurgic_infuser", "mekanism:steel_casing", "mekanism:advanced_control_circuit", "refinedstorage:controller",
                "refinedstorage:grid", "sophisticatedbackpacks:iron_backpack", "ae2:controller", "powah:energy_cell_basic", "fluxnetworks:flux_plug")) {
            if (!get(() -> net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(net.minecraft.resources.ResourceLocation.parse(id)))) {
                LOG.info("SELFTEST no item {}", id);
                continue;
            }
            on(() -> { Modules.PROCURE.choose(id); MenuScreen.open(Modules.PROCURE); });
            boolean there = until(() -> Modules.PROCURE.last() != null, 60);
            var plan = get(() -> Modules.PROCURE.last());
            String wrong = there ? follows(plan, id, 1) : "no plan";
            check("plan for " + id, wrong == null, wrong + "");
            if (plan == null) continue;
            List<String> far = plan.missing().keySet().stream().filter(i -> i.matches("(ad_astra|undergarden|eternal_starlight|reliquary|evilcraft|biomeswevegone):.*")).toList();
            check("only common things for " + id, far.isEmpty(), far.toString());
            LOG.info("SELFTEST plan {} missing {} machines {} taken {}", id, plan.missing(), plan.machines(), plan.taken());
            for (var st : plan.steps()) LOG.info("SELFTEST step {} {} in {} from {}", st.made(), st.result(), st.machine(), st.uses());
        }
        shot("panel-procure");
        // What is there is used first, what is the player's own is not.
        cmd("give @p iron_ingot 64");
        cmd("give @p minecraft:diamond[custom_name='\"Mine\"'] 3");
        on(() -> { Modules.PROCURE.choose("minecraft:diamond_pickaxe"); MenuScreen.open(Modules.PROCURE); });
        check("a named diamond is not used", until(() -> Modules.PROCURE.last() != null, 30) && get(() -> !Modules.PROCURE.last().taken().containsKey("minecraft:diamond")), get(() -> String.valueOf(Modules.PROCURE.last())));
        on(() -> { Modules.PROCURE.choose("minecraft:iron_pickaxe"); MenuScreen.open(Modules.PROCURE); });
        check("the iron in the bag is used", until(() -> Modules.PROCURE.last() != null, 30) && get(() -> Modules.PROCURE.last().taken().getOrDefault("minecraft:iron_ingot", 0L) == 3), get(() -> String.valueOf(Modules.PROCURE.last())));
        set("beschaffen", "suche", "enrichment ch");
        sleep(15);
        List<?> hits = get(() -> (List<?>) m("beschaffen").settings.stream().filter(v -> v.key.equals("treffer")).findFirst().orElseThrow().value);
        check("the search finds it by name", hits.stream().anyMatch(h -> h.toString().endsWith("mekanism:enrichment_chamber")), hits.toString());
        shot("panel-procure-search");
        set("beschaffen", "suche", "");
        fromViewer();
        on(() -> MC().setScreen(null));
    }

    private void press() throws Exception {
        on(() -> ((com.sxwxbxr.kyrox.core.Setting.Press) m("beschaffen").settings.stream().filter(v -> v.key.equals("herstellen")).findFirst().orElseThrow()).run.run());
        sleep(3);
    }

    private static String button() throws Exception {
        return get(() -> String.valueOf(m("beschaffen").settings.stream().filter(v -> v.key.equals("herstellen")).findFirst().orElseThrow().value));
    }

    private static int inBox(BlockPos at, String item) throws Exception {
        var server = MC().getSingleplayerServer();
        return server == null ? -1 : server.submit(() -> server.overworld().getBlockEntity(at) instanceof net.minecraft.world.Container c
                ? c.countItem(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("minecraft:" + item))) : -1).join();
    }

    /** @param clicks 2 to start @return whether it began */
    /** Waits until the marked base was looked through once more. */
    private static void surveyed() throws InterruptedException {
        if (get(() -> Modules.HOME.walls()) == null) return;
        on(() -> Modules.HOME.survey.hurry());
        until(() -> Modules.HOME.survey.complete(), 15);
        sleep(15);
    }

    private boolean order(String id, int n, int clicks) throws Exception {
        surveyed();
        set("beschaffen", "menge", (double) n);
        on(() -> { Modules.PROCURE.choose(id); MenuScreen.open(Modules.PROCURE); });
        until(() -> Modules.PROCURE.last() != null, 60);
        sleep(5);
        var plan = get(() -> Modules.PROCURE.last());
        LOG.info("SELFTEST order {} {}: {}", n, id, plan);
        for (int i = 0; i < clicks; i++) press();
        return get(() -> Modules.PROCURE.running());
    }

    /** @return the notice once it has this text, else the last one */
    private static String told(String part) throws InterruptedException {
        String out = notice();
        for (int i = 0; i < 100 && !out.contains(part); i++) {
            sleep(2);
            out = notice();
        }
        return out;
    }

    private static boolean ovenNear() {
        return net.minecraft.core.BlockPos.betweenClosedStream(p().blockPosition().offset(-6, -1, -6), p().blockPosition().offset(6, 3, 6)).anyMatch(at -> p().level().getBlockState(at).is(net.minecraft.world.level.block.Blocks.FURNACE));
    }

    /** As if the function had thrown. */
    private static void breakDown(Module m) {
        on(() -> {
            try {
                var failed = Modules.class.getDeclaredMethod("failed", Module.class, Throwable.class);
                failed.setAccessible(true);
                failed.invoke(null, m, new IllegalStateException("self test"));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    /** An error, and a lost connection: the work ends, says where the oven stands, and does not go on by itself. */
    private void cutShort() throws Exception {
        for (String kind : SERVER == null ? new String[] {"error", "gone", "dead"} : new String[] {"error", "gone", "dead", "rejoined"}) {
            reset();
            cmd("clear @p");
            cmd("give @p oak_log 4");
            cmd("give @p raw_iron 9");
            cmd("give @p coal 8");
            cmd("give @p cobblestone 20");
            sleep(10);
            if (kind.equals("error")) {
                on(() -> Modules.HOME.broken = "self test");
                boolean began = order("minecraft:iron_pickaxe", 1, 2);
                check("does not start without the guard of the base", !began && told("self test").contains("self test"), notice());
                on(() -> Modules.HOME.broken = null);
            }
            boolean began = order("minecraft:iron_pickaxe", 1, 2), oven = until(() -> ovenNear(), 60);
            sleep(40);
            if (kind.equals("error")) breakDown(Modules.PROCURE);
            else if (kind.equals("gone")) on(() -> Modules.tick(null));
            else if (kind.equals("dead")) cmd("kill @p");
            else {
                on(() -> p().connection.getConnection().disconnect(net.minecraft.network.chat.Component.literal("making test")));
                until(() -> MC().player == null, 10);
                sleep(40);
                join();
                until(() -> MC().player != null && MC().level != null && MC().screen == null, 60);
            }
            String text = told("Craft Item ended");
            sleep(100);
            boolean idle = get(() -> !Modules.PROCURE.running() && !Modules.RESTOCK.running() && !Modules.HOME.running()), stands = get(() -> ovenNear());
            check("ends for good and tells where the oven is, " + kind, began && oven && idle && stands && text.contains("The furnace") && text.contains("still stands at") && (!kind.equals("dead") || text.contains("you died")), began + " " + oven + " " + idle + " " + stands + ", " + text);
            on(() -> Modules.PROCURE.failed = false);
        }
    }

    /** Into another dimension with material in the crafting field: the order ends and nothing stays in the field. */
    private void away() throws Exception {
        reset();
        cmd("clear @p");
        cmd("give @p oak_log 4");
        cmd("give @p raw_iron 9");
        cmd("give @p coal 8");
        cmd("give @p cobblestone 20");
        sleep(10);
        boolean began = order("minecraft:iron_pickaxe", 1, 2), field = until(() -> java.util.stream.IntStream.rangeClosed(1, 4).anyMatch(i -> p().inventoryMenu.getSlot(i).hasItem()), 30);
        cmd("execute in minecraft:the_nether run tp @p 0 100 0");
        until(() -> MC().level.dimension() == net.minecraft.world.level.Level.NETHER, 60);
        String text = told("another dimension");
        sleep(60);
        boolean clean = get(() -> !Modules.PROCURE.running() && !Modules.RESTOCK.running() && java.util.stream.IntStream.rangeClosed(1, 4).noneMatch(i -> p().inventoryMenu.getSlot(i).hasItem()));
        var server = MC().getSingleplayerServer();
        // The server drops the field where the player stood; without the player that chunk may not be loaded.
        cmd("execute in minecraft:overworld run tp @p 0.5 -60 0.5");
        until(() -> MC().level.dimension() == net.minecraft.world.level.Level.OVERWORLD, 60);
        sleep(80);
        Map<net.minecraft.world.item.Item, Integer> worth = Map.of(net.minecraft.world.item.Items.OAK_LOG, 8, net.minecraft.world.item.Items.OAK_PLANKS, 2, net.minecraft.world.item.Items.CRAFTING_TABLE, 8, net.minecraft.world.item.Items.STICK, 1);
        int ground = server == null ? -1 : server.submit(() -> server.overworld().getEntities(net.minecraft.world.entity.EntityType.ITEM, i -> worth.containsKey(i.getItem().getItem())).stream().mapToInt(i -> i.getItem().getCount() * worth.get(i.getItem().getItem())).sum()).get();
        // In halves of a plank.
        int wood = count("oak_log") * 8 + count("oak_planks") * 2 + count("crafting_table") * 8 + count("stick");
        check("ends in another dimension and tells where the crafting field went", began && field && clean && (ground < 0 || wood + ground == 32) && text.contains("on the ground") && !text.contains("in your inventory"), began + " " + field + " " + clean + ", wood " + wood + ", wood on the ground " + ground + ", " + text);
        cmd("execute in minecraft:overworld run tp @p 0.5 -60 0.5");
        until(() -> MC().level.dimension() == net.minecraft.world.level.Level.OVERWORLD, 60);
        sleep(40);
    }

    /** With a wireless grid: the window closes for an enemy, an order that goes on is told and not given twice. */
    private void wireless() throws Exception {
        String grid = "refinedstorage:creative_wireless_grid";
        cmd("setblock 13 -59 3 refinedstorage:wireless_transmitter[direction=down]");
        cmd("give @p " + grid + "[refinedstorage:network_location={dimension:\"minecraft:overworld\",pos:[I;13,-60,3]}]");
        sleep(20);
        boolean began = order("minecraft:iron_pickaxe", 2, 2), open = until(() -> Stores.REFINED.isOpen(p()), 15);
        sleep(60);
        cmd("summon zombie ~ ~ ~4 {NoAI:1b}");
        boolean closed = until(() -> p().containerMenu == p().inventoryMenu, 2);
        boolean waits = get(() -> Modules.PROCURE.running());
        cmd("kill @e[type=zombie]");
        boolean again = until(() -> Stores.REFINED.isOpen(p()), 15);
        check("closes the storage window for an enemy and opens it again", began && open && closed && waits && again, began + " " + open + " " + closed + " " + waits + " " + again);
        cmd("clear @p " + grid);
        on(() -> p().closeContainer());
        boolean over = until(() -> !Modules.PROCURE.running(), 30);
        String text = told("goes on making");
        check("ends when the storage does not open any more and tells the order goes on", over && text.matches("(?s).*goes on making: \\d+ .*"), over + ", " + text);
        boolean twice = order("minecraft:iron_pickaxe", 2, 1);
        text = told("already ordered");
        check("does not order twice", !twice && text.contains("already ordered"), twice + ", " + text);
    }

    /** Of any form; ATM10 smelts whole blocks of raw iron. */
    private static int iron() {
        return count("raw_iron") + count("iron_ingot") + 9 * (count("raw_iron_block") + count("iron_block"));
    }

    /** Fills every free slot. */
    private void stuff() throws Exception {
        int free = get(() -> (int) p().getInventory().items.stream().filter(net.minecraft.world.item.ItemStack::isEmpty).count());
        cmd("give @p dirt " + 64 * free);
        sleep(5);
    }

    /** Nothing of the work stays in the world, and no material lies around. */
    private boolean walks;

    /** The way between field, house and chests again and again. */
    private void trample() throws Exception {
        walks = true;
        try {
            practice();
        } finally {
            walks = false;
        }
    }

    private static String way = "";
    private static boolean landing;
    private static double fell;
    private static java.util.Set<BlockPos> soil = java.util.Set.of();

    /** Every tick: tells who stood where when soil of the field was trampled. */
    private static void watch(BlockPos o) throws Exception {
        on(() -> {
            var l = p().level();
            var now = BlockPos.betweenClosedStream(o.offset(-11, 0, 4), o.offset(-6, 0, 8)).filter(at -> l.getBlockState(at).is(net.minecraft.world.level.block.Blocks.FARMLAND)).map(BlockPos::immutable).collect(java.util.stream.Collectors.toSet());
            way = (way + " | " + String.format(java.util.Locale.ROOT, "%.1f %.2f %.1f %s", p().getX() - o.getX(), p().getY() - o.getY(), p().getZ() - o.getZ(), p().onGround() ? "" : "air"));
            if (way.length() > 900) way = way.substring(way.length() - 900);
            BlockPos under = p().getOnPos();
            if (landing && p().onGround()) LOG.info("SELFTEST landed on {} from {}", l.getBlockState(under).getBlock(), fell);
            landing = !p().onGround();
            fell = landing ? Math.max(fell, p().getY() - o.getY()) : 0;
            for (BlockPos at : soil) if (!now.contains(at)) LOG.info("SELFTEST trampled {} : {} way {} mobs {}", at.subtract(o).toShortString(), BaritoneLink.describe(), way, l.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new net.minecraft.world.phys.AABB(at).inflate(5)).stream().map(m -> m.getType().toShortString()).toList());
            soil = now;
        });
    }

    /** Soil, plants and animals of the field, to see who tramples it. */
    private static String bed(BlockPos o) throws Exception {
        return get(() -> {
            var l = p().level();
            long soil = BlockPos.betweenClosedStream(o.offset(-11, 0, 4), o.offset(-6, 0, 8)).filter(at -> l.getBlockState(at).is(net.minecraft.world.level.block.Blocks.FARMLAND)).count();
            long plants = BlockPos.betweenClosedStream(o.offset(-11, 1, 4), o.offset(-6, 1, 8)).filter(at -> l.getBlockState(at).is(net.minecraft.world.level.block.Blocks.WHEAT)).count();
            var near = l.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, new net.minecraft.world.phys.AABB(o.offset(-8, 1, 6)).inflate(8)).stream().map(m -> m.getType().toShortString()).toList();
            return soil + " soil, " + plants + " plants of 30, animals " + near;
        });
    }

    private String around() throws Exception {
        return tidy() ? "tidy" : get(() -> p().level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p().getBoundingBox().inflate(8)).stream().map(i -> i.getItem() + " at " + i.blockPosition().subtract(p().blockPosition()).toShortString()).toList().toString());
    }

    /** No table, oven or item left behind; what grass and animals of other mods drop is not ours. @param dug what the way through the terrain may leave, when the order does not use it */
    private boolean tidy(String... dug) throws Exception {
        return get(() -> net.minecraft.core.BlockPos.betweenClosedStream(p().blockPosition().offset(-4, -1, -5), p().blockPosition().offset(4, 3, 5))
                .noneMatch(at -> p().level().getBlockState(at).is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE) || p().level().getBlockState(at).is(net.minecraft.world.level.block.Blocks.FURNACE))
                && p().level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p().getBoundingBox().inflate(8)).stream().map(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i.getItem().getItem())).noneMatch(i -> List.of("minecraft", "mekanism", "refinedstorage").contains(i.getNamespace()) && !List.of(dug).contains(i.getPath())));
    }

    /** Written by the block itself after {@link PatternSetup}. */
    private static final String PLANKS = "{patterns:{i0:{components:{\"refinedstorage:crafting_pattern_state\":{fuzzyMode:0b,input:{input:{height:1,items:[{count:1,id:\"minecraft:oak_log\"}],width:1},left:0,top:0}},\"refinedstorage:pattern_state\":{id:[I;531838365,1479557597,-1373225647,-2002099565],type:\"crafting\"}},count:1,id:\"refinedstorage:pattern\"}}}";

    /** Plans that are carried out: from the bag, from the chest room, from the storage network; one click only asks. */
    private void making() throws Exception {
        String[] marks = {"ecke1", "6 -61 -5 overworld", "ecke2", "16 -56 5 overworld", "start", "3 -60 0 overworld", "lager1", "12 -60 -4 overworld", "lager2", "14 -58 4 overworld"};
        reset();
        cmd("clear @p");
        cmd("gamerule doMobSpawning false");
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(() -> { Modules.keep("bestand", new com.sxwxbxr.kyrox.core.Stock().save()); Modules.keep("lager", new com.sxwxbxr.kyrox.core.Stock().save()); Modules.HOME.moved(); Modules.PROCURE.moved(); });
        cmd("give @p oak_log 3");
        cmd("give @p raw_iron 5");
        cmd("give @p cobblestone 20");
        cmd("give @p coal 3");
        sleep(10);
        boolean one = order("minecraft:iron_pickaxe", 1, 1);
        check("one click only asks", !one && button().equals("REALLY?"), button());
        press();
        boolean ran = get(() -> Modules.PROCURE.running());
        boolean over = until(() -> !Modules.PROCURE.running(), 90);
        sleep(10);
        check("makes an iron pickaxe from the bag", ran && over && count("iron_pickaxe") == 1 && count("raw_iron") == 2 && count("cobblestone") == 12 && count("coal") == 2, ran + " " + over + ", iron " + count("raw_iron") + ", cobblestone " + count("cobblestone") + ", coal " + count("coal"));
        check("packs up table and furnace", tidy() && count("crafting_table") == 1 && count("furnace") == 1, count("crafting_table") + " " + count("furnace"));

        cmd("give @p oak_log 4");
        cmd("give @p raw_iron 24");
        cmd("give @p coal 8");
        sleep(10);
        boolean begun = order("minecraft:iron_block", 1, 2);
        boolean burning = until(() -> net.minecraft.core.BlockPos.betweenClosedStream(p().blockPosition().offset(-5, -1, -5), p().blockPosition().offset(5, 3, 5)).anyMatch(at -> p().level().getBlockState(at).is(net.minecraft.world.level.block.Blocks.FURNACE)), 60);
        sleep(100);
        press();
        boolean ended = until(() -> !Modules.PROCURE.running(), 30);
        sleep(20);
        check("stops on the button and loses nothing", begun && burning && ended && tidy() && iron() == 26 && count("furnace") == 1, begun + " " + burning + " " + ended + ", iron " + iron() + ", in blocks " + count("raw_iron_block") + ", furnace " + count("furnace"));

        String told = notice();
        check("tells what it has made so far", count("raw_iron_block") == 0 || told.contains("Already made of it: 1 "), told);
        cmd("clear @p");
        cmd("give @p oak_log 4");
        cmd("give @p raw_iron 9");
        cmd("give @p coal 8");
        cmd("give @p cobblestone 20");
        cmd("give @p stone_pickaxe");
        sleep(10);
        boolean smelts = order("minecraft:iron_block", 1, 2) && until(() -> net.minecraft.core.BlockPos.betweenClosedStream(p().blockPosition().offset(-5, -1, -5), p().blockPosition().offset(5, 3, 5)).anyMatch(at -> p().level().getBlockState(at).is(net.minecraft.world.level.block.Blocks.FURNACE)), 60);
        sleep(60);
        stuff();
        boolean gaveUp = until(() -> !Modules.PROCURE.running(), 120);
        sleep(20);
        boolean stands = get(() -> net.minecraft.core.BlockPos.betweenClosedStream(p().blockPosition().offset(-6, -1, -6), p().blockPosition().offset(6, 3, 6)).anyMatch(at -> p().level().getBlockState(at).is(net.minecraft.world.level.block.Blocks.FURNACE)));
        boolean lies = get(() -> !p().level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p().getBoundingBox().inflate(10)).isEmpty());
        check("a full inventory at the oven loses nothing", smelts && gaveUp && !lies && (stands || iron() == 9), smelts + " " + gaveUp + ", oven stands " + stands + ", on the ground " + lies + ", iron " + iron());

        cutShort();
        away();
        for (String kind : List.of("chests", "full", "stale", "shrunk", "grid", "ordered", "refused", "forgotten", "both", "wireless", "mine", "barehanded")) {
            boolean orders = kind.equals("ordered") || kind.equals("refused") || kind.equals("forgotten") || kind.equals("wireless") || kind.equals("both"), grid = kind.equals("grid") || orders;
            if (grid && !net.neoforged.fml.ModList.get().isLoaded("refinedstorage") || kind.equals("wireless") && MC().getSingleplayerServer() == null) continue;
            reset();
            cmd("clear @p");
            boolean mine = kind.equals("mine"), bare = kind.equals("barehanded");
            if (mine) equip(true);
            // Named ones do not count as mined.
            if (mine) cmd("give @p raw_iron[custom_name='\"Mine\"'] 3");
            if (mine || bare) cmd("fill -12 -60 -3 -12 -60 6 iron_ore");
            cmd("fill 6 -61 -5 16 -56 5 stone_bricks hollow");
            cmd("setblock 6 -60 0 oak_door[half=lower,facing=east]");
            cmd("setblock 6 -59 0 oak_door[half=upper,facing=east]");
            String iron = "{Slot:0b,id:\"minecraft:raw_iron\",count:20},{Slot:1b,id:\"minecraft:coal\",count:20},{Slot:2b,id:\"minecraft:iron_ingot\",count:2,components:{\"minecraft:custom_name\":'\"Mine\"'}}";
            String wood = "{Slot:0b,id:\"minecraft:oak_log\",count:20},{Slot:1b,id:\"minecraft:cobblestone\",count:64}";
            BlockPos first = grid ? new BlockPos(15, -60, 3) : new BlockPos(14, -60, -2);
            if (grid) {
                cmd("setblock 15 -60 3 chest{Items:[" + iron + (kind.equals("refused") ? "" : ",{Slot:3b,id:\"minecraft:oak_log\",count:20}") + ",{Slot:4b,id:\"minecraft:cobblestone\",count:64}]}");
                cmd("setblock 13 -60 3 refinedstorage:creative_controller");
                cmd("setblock 14 -60 3 refinedstorage:external_storage[direction=east]");
                cmd("setblock 12 -60 3 refinedstorage:grid");
                if (kind.equals("both")) cmd("setblock 14 -60 -2 chest[facing=west]{Items:[{Slot:0b,id:\"minecraft:oak_planks\",count:20}]}");
                if (orders) {
                    var server = MC().getSingleplayerServer();
                    // Its front does not connect.
                    cmd("setblock 13 -60 4 refinedstorage:autocrafter[direction=south]" + (server == null && !kind.equals("forgotten") ? PLANKS : ""));
                    sleep(10);
                    if (server != null && !kind.equals("forgotten")) server.submit(() -> {
                        // With nobody in front of it the work is never done.
                        try { if (kind.equals("wireless")) PatternSetup.process(server.overworld(), new BlockPos(13, -60, 4), "minecraft:oak_log", "minecraft:oak_planks", 4); else PatternSetup.planks(server.overworld(), new BlockPos(13, -60, 4)); } catch (ReflectiveOperationException x) { throw new RuntimeException(x); }
                    }).join();
                }
            } else {
                cmd("setblock 14 -60 -2 chest[facing=west]{Items:[" + (kind.equals("stale") ? "" : mine || bare ? "{Slot:1b,id:\"minecraft:coal\",count:20}" : kind.equals("shrunk") ? iron.replaceFirst("count:20", "count:7") : iron) + "]}");
                cmd("setblock 14 -60 2 chest[facing=west]{Items:[" + wood + "]}");
            }
            // Begins inside once and outside once.
            cmd(kind.equals("chests") ? "tp @p 9.5 -60 0.5" : "tp @p 1.5 -60 6.5");
            sleep(20);
            for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
            on(() -> {
                var chests = new com.sxwxbxr.kyrox.core.Stock();
                var network = new com.sxwxbxr.kyrox.core.Stock();
                Map<String, Integer> all = Map.of("minecraft:raw_iron", 20, "minecraft:coal", 20, "minecraft:oak_log", 20, "minecraft:cobblestone", 64);
                if (grid) network.put(Stores.REFINED.label, all);
                if (orders) network.put("Patterns in Refined Storage", Map.of("minecraft:oak_planks", 1));
                if (kind.equals("both")) chests.put("14 -60 -2 overworld", Map.of("minecraft:oak_planks", 20));
                if (!grid) {
                    chests.put("14 -60 -2 overworld", mine || bare ? Map.of("minecraft:coal", 20) : Map.of("minecraft:raw_iron", 20, "minecraft:coal", 20));
                    chests.put("14 -60 2 overworld", Map.of("minecraft:oak_log", 20, "minecraft:cobblestone", 64));
                }
                Modules.keep("lager", chests.save());
                Modules.keep("bestand", network.save());
                Modules.HOME.moved();
                Modules.PROCURE.moved();
            });
            Map<BlockPos, net.minecraft.world.level.block.Block> house = get(SelfTest::house);
            if (mine || bare) turn("heimkehr", true);
            if (kind.equals("chests")) {
                cmd("give @p raw_iron[custom_name='\"Mine\"'] 3");
                cmd("give @p iron_sword[enchantments={levels:{sharpness:1}}]");
                sleep(10);
                order("minecraft:iron_pickaxe", 6, 0);
                var much = get(() -> Modules.PROCURE.last());
                check("leaves a fifth in the storage", much.taken().getOrDefault("minecraft:raw_iron", 0L) == 16 && !much.missing().isEmpty(), much.toString());
            }
            if (kind.equals("both")) {
                // 16 of the 20 planks in the chest and 4 ordered ones; the chest comes first.
                boolean tableBegan = order("minecraft:crafting_table", 5, 2), tableOver = until(() -> !Modules.PROCURE.running(), 120);
                sleep(20);
                int planks = inBox(new BlockPos(14, -60, -2), "oak_planks");
                check("orders the rest instead of taking the part that stays", tableBegan && tableOver && (planks == 4 || planks == -1) && count("crafting_table") == 5, tableBegan + " " + tableOver + ", planks in the chest " + planks + ", tables " + count("crafting_table") + ", " + notice());
                continue;
            }
            if (kind.equals("wireless")) {
                wireless();
                continue;
            }
            boolean started = order("minecraft:iron_pickaxe", 2, 2);
            if (orders) check("plans to order, " + kind, get(() -> Modules.PROCURE.last().steps().stream().anyMatch(s -> s.machine().equals("kyrox:network"))), "");
            if (kind.equals("full")) stuff();
            boolean finished = until(() -> !Modules.PROCURE.running(), 300);
            sleep(20);
            Map<BlockPos, net.minecraft.world.level.block.Block> now = get(SelfTest::house);
            boolean whole = now.keySet().stream().allMatch(at -> now.get(at) == house.get(at));
            String state = started + " " + finished + ", pickaxes " + count("iron_pickaxe") + ", raw iron in the chest " + inBox(first, "raw_iron") + ", base whole " + whole + ", at " + get(() -> p().blockPosition().toShortString());
            if (mine) check("mines what is missing, then makes two pickaxes", started && finished && whole && count("iron_pickaxe") == 2 && count("raw_iron") >= 3 && tidy() && !get(() -> m("afkmining").enabled.value), state + ", named iron " + count("raw_iron"));
            else if (kind.equals("refused") || kind.equals("forgotten")) {
                check("gives up when the network cannot make it, " + kind, started && finished && whole && count("iron_pickaxe") == 0, state);
                if (kind.equals("refused")) check("tells at once that material is missing", notice().contains("ingredients are missing") && !notice().contains("reserve"), notice());
            }
            else if (bare) check("does not mine without equipment", started && finished && whole && count("iron_pickaxe") == 0 && !get(() -> m("afkmining").enabled.value), state);
            else if (kind.equals("full")) check("ends with a full inventory, all stays in the chest", started && finished && whole && count("iron_pickaxe") == 0 && tidy() && (inBox(first, "raw_iron") == 20 || inBox(first, "raw_iron") == -1), state);
            else if (kind.equals("shrunk")) check("leaves a fifth of what is really there", started && finished && whole && count("iron_pickaxe") == 0 && count("raw_iron") == 5 && notice().contains("reserve"), state + ", " + notice());
            else if (kind.equals("stale")) check("tells that the chest is empty by now", started && finished && whole && count("iron_pickaxe") == 0, state);
            else {
                int left = inBox(first, "raw_iron");
                check("fetches and makes two pickaxes, " + kind, started && finished && whole && count("iron_pickaxe") == 2 && (left == 14 || left == -1) && tidy(), state);
                if (kind.equals("chests")) check("named and enchanted things stay", count("raw_iron") == 3 && count("iron_sword") == 1, count("raw_iron") + " " + count("iron_sword"));
                check("leaves the named ingots, " + kind, count("iron_ingot") == 0 && (left == -1 || inBox(first, "iron_ingot") == 2), "");
            }
        }
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(() -> MC().setScreen(null));
    }

    /** Everything in and around the house, sixteen blocks further than its walls. */
    private static Map<BlockPos, net.minecraft.world.level.block.Block> land() {
        Map<BlockPos, net.minecraft.world.level.block.Block> out = new java.util.HashMap<>();
        for (BlockPos at : BlockPos.betweenClosed(-10, -63, -21, 32, -40, 21)) out.put(at.immutable(), MC().level.getBlockState(at).getBlock());
        return out;
    }

    /** A house larger than its marks, and shut: whatever is ordered in it, no block changes. */
    private void indoors() throws Exception {
        if (!net.neoforged.fml.ModList.get().isLoaded("refinedstorage")) return;
        String[] marks = {"ecke1", "8 -60 -3 overworld", "ecke2", "14 -57 3 overworld", "start", "-14 -60 0 overworld", "lager1", "10 -60 -3 overworld", "lager2", "14 -60 1 overworld"};
        for (String kind : List.of("crafting grid", "from the rim", "table", "furnace", "nothing to craft at", "grid walled in")) {
            plain(marks);
            network("4k_storage_disk");
            cmd("clear @p");
            cmd("give @p " + (kind.equals("furnace") ? "raw_iron 20" : "iron_ingot 20"));
            cmd("give @p stick 20");
            if (kind.equals("furnace")) cmd("give @p coal 20");
            if (kind.equals("nothing to craft at")) cmd("give @p oak_log 20");
            // Other parts bury grass here, which turns into dirt by itself.
            cmd("fill -10 -63 -21 32 -62 21 dirt");
            into(GRID, -60);
            boolean bench = !kind.equals("nothing to craft at") && !kind.equals("table") && !kind.equals("furnace");
            if (!bench) cmd("setblock 15 -59 -3 refinedstorage:cable");
            if (kind.equals("table") || kind.equals("furnace")) cmd("setblock 8 -60 -3 crafting_table");
            if (kind.equals("furnace")) cmd("setblock 8 -60 1 furnace[facing=north]");
            cmd("fill 6 -60 0 6 -59 0 stone_bricks");
            for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
            sleep(40);
            shows("minecraft:stick");
            if (kind.equals("grid walled in")) cmd("fill 12 -60 -4 12 -57 1 glass");
            cmd("clear @p");
            cmd("give @p stone_pickaxe");
            cmd("tp @p " + (kind.equals("from the rim") ? "7.5" : "9.5") + " -60 -0.5");
            sleep(20);
            var before = get(SelfTest::land);
            long since = System.currentTimeMillis();
            boolean began = order("minecraft:iron_sword", 1, 2), out = false, over = false;
            for (int i = 0; i < 240 && !over; i++) {
                sleep(10);
                over = !get(() -> Modules.PROCURE.running());
                out |= get(() -> p().getX() < 6);
            }
            long took = (System.currentTimeMillis() - since) / 1000;
            sleep(20);
            var now = get(SelfTest::land);
            var changed = now.keySet().stream().filter(at -> now.get(at) != before.get(at)).toList();
            boolean made = count("iron_sword") == 1, should = bench && !kind.equals("grid walled in") || kind.equals("table") || kind.equals("furnace");
            check("a sword without leaving the shut house, " + kind, (began || !should) && over && !out && changed.isEmpty() && made == should && took < (kind.equals("furnace") ? 90 : 45),
                    "began " + began + ", over " + over + ", left the house " + out + ", changed " + changed.size() + " " + changed.stream().limit(4).map(at -> at.toShortString() + " " + before.get(at) + " to " + now.get(at)).toList() + ", sword " + made + ", " + took + " s, in the bag " + count("iron_ingot") + " " + count("stick") + ", " + notice());
            if (!over) { press(); until(() -> !Modules.PROCURE.running(), 20); }
        }
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(() -> MC().setScreen(null));
        // The orders above worked at what stands in the base and left it there; an own table still has to go.
        cmd("recipe give @p *");
        restock("after an order in the base", true, null, List.of("iron_ingot 3", "stick 2", "crafting_table"), "crafting_table 1", "iron_ingot 0");
    }

    /** A house five blocks larger than its marks: whatever Baritone is told in it, it goes through the door or stays. */
    private void largeHouse() throws Exception {
        String[] marks = {"ecke1", "8 -60 -3 overworld", "ecke2", "14 -57 3 overworld", "start", "-2 -60 0 overworld", "lager1", "10 -60 -3 overworld", "lager2", "14 -60 1 overworld"};
        for (String kind : List.of("mining, door", "mining, shut", "mining, only the start point", "going, door", "going, shut", "own command, shut")) {
            plain(marks);
            equip(true);
            cmd("fill 2 -61 -9 20 -51 9 stone_bricks hollow");
            if (kind.endsWith("door")) {
                cmd("setblock 2 -60 0 oak_door[half=lower,facing=east]");
                cmd("setblock 2 -59 0 oak_door[half=upper,facing=east]");
            }
            // One vein right behind the wall, one farther off than the margin.
            // Grass below them would turn into dirt by itself.
            cmd("fill 22 -61 -1 23 -61 1 dirt");
            cmd("fill 40 -61 -1 42 -61 1 dirt");
            cmd("fill 22 -60 -1 23 -59 1 diamond_ore");
            cmd("fill 40 -60 -1 42 -59 1 diamond_ore");
            cmd("tp @p 11.5 -60 0.5");
            sleep(20);
            boolean only = kind.contains("only"), typed = kind.startsWith("own"), mining = kind.startsWith("mining"), open = kind.endsWith("door");
            for (int i = 0; i < marks.length; i += 2) if (!only || marks[i].equals("start")) set("heimkehr", marks[i], only ? "11 -60 0 overworld" : marks[i + 1]);
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
            set("ziel", "ziel", "36 -60 0");
            sleep(10);
            var before = get(SelfTest::land);
            turn("heimkehr", true);
            if (mining) turn("afkmining", true);
            else if (typed) on(() -> baritone.api.BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().setGoalAndPath(new baritone.api.pathing.goals.GoalXZ(36, 0)));
            else on(() -> Modules.run("ziel", p()));
            boolean out = until(() -> mining ? count0or(net.minecraft.world.item.Items.DIAMOND) > 0 : p().getX() > 34, open || typed ? 90 : 15);
            // Beside the marks it waits in a shelter, which may not cost the house a block.
            boolean safe = !mining || open || until(() -> Modules.SHELTER.closed(), 20);
            String end = parked();
            var now = get(SelfTest::land);
            var changed = now.keySet().stream().filter(at -> now.get(at) != before.get(at) && (!mining || open || !before.get(at).defaultBlockState().isAir()) && (!typed || at.getX() <= 17)).toList();
            boolean fine = out == (open || typed) && safe && changed.isEmpty() && (!mining || open || end.contains("without digging")) && get(() -> p() != null && p().isAlive());
            check("a house larger than its marks, " + kind, fine, "out " + out + ", safe " + safe + ", changed " + changed.size() + " " + changed.stream().limit(4).map(at -> at.toShortString() + " " + before.get(at) + " to " + now.get(at)).toList() + ", at " + get(() -> p() == null ? "gone" : p().blockPosition().toShortString()) + ", end " + end);
            turn("afkmining", false);
            on(() -> Modules.run("stopp", p()));
            sleep(10);
        }
        // Higher than what the other parts clear.
        cmd("fill 2 -60 -9 20 -51 9 air");
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
    }

    /** Only two corners are marked: what is found, which way leads out, and what an order does with chests nobody has opened. */
    private void survey() throws Exception {
        if (!net.neoforged.fml.ModList.get().isLoaded("refinedstorage")) return;
        String[] marks = {"ecke1", "6 -60 -5 overworld", "ecke2", "16 -60 5 overworld"};
        var chests = com.sxwxbxr.kyrox.modules.Survey.Kind.CHESTS;
        for (String kind : List.of("door", "iron door", "no door")) {
            plain(marks);
            network("4k_storage_disk");
            cmd("clear @p");
            cmd("fill 7 -60 -2 8 -60 -2 chest[facing=south]");
            cmd("setblock 7 -60 -2 chest[facing=south,type=right]");
            // A state that is there already takes no content along.
            cmd("setblock 8 -60 -2 chest[facing=south,type=left]");
            cmd("item replace block 8 -60 -2 container.0 with iron_ingot 5");
            cmd("setblock 7 -60 2 barrel{Items:[{Slot:0b,id:\"minecraft:stick\",count:5}]}");
            // The network shows this one already.
            cmd("setblock 11 -60 -4 chest[facing=south]");
            cmd("setblock 12 -60 -4 refinedstorage:external_storage[direction=west]");
            cmd("setblock 9 -60 3 crafting_table");
            cmd("fill 6 -60 0 6 -59 0 " + (kind.equals("no door") ? "stone_bricks" : "air"));
            if (!kind.equals("no door")) {
                String door = (kind.equals("door") ? "oak" : "iron") + "_door[facing=east,half=";
                cmd("setblock 6 -60 0 " + door + "lower]");
                cmd("setblock 6 -59 0 " + door + "upper]");
            }
            cmd("tp @p 9.5 -60 0.5");
            sleep(20);
            for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
            surveyed();
            String found = get(() -> java.util.Arrays.stream(com.sxwxbxr.kyrox.modules.Survey.Kind.values()).map(k -> k + " " + Modules.HOME.survey.all().stream().filter(f -> f.kind() == k).count()).toList().toString());
            int used = get(() -> Modules.HOME.survey.of(chests).size()), shut = get(() -> Modules.HOME.unopened().size());
            BlockPos exit = get(() -> Modules.HOME.survey.exit());
            String trouble = get(() -> String.valueOf(Modules.HOME.trouble()));
            check("finds what stands in the base, " + kind, found.contains("CHESTS 3") && found.contains("TABLE 1") && found.contains("LINK 1") && used == 2 && shut == 2, found + ", used " + used + ", not opened " + shut);
            check("the way out, " + kind, kind.equals("door") ? exit != null && exit.getX() < 5 && trouble.equals("null") : exit == null && trouble.contains("No way out"), exit + ", " + trouble);
            if (!kind.equals("door")) continue;
            var before = get(SelfTest::land);
            boolean began = order("minecraft:iron_sword", 1, 0);
            String plan = get(() -> Modules.PROCURE.lines().toString());
            press();
            press();
            sleep(5);
            began = get(() -> Modules.PROCURE.running());
            // What is chosen meanwhile is for the next time.
            on(() -> Modules.PROCURE.choose("minecraft:chest"));
            set("beschaffen", "menge", 3.0);
            boolean over = until(() -> !Modules.PROCURE.running(), 90);
            check("looks into chests nobody has opened, then makes it", began && over && count("iron_sword") == 1 && get(() -> Modules.HOME.unopened().isEmpty()) && before.equals(get(SelfTest::land)), began + " " + over + ", swords " + count("iron_sword") + ", plan " + plan + ", " + notice());
            check("the plan says so", plan.contains("never opened before"), plan);
            String crossed = get(() -> {
                Setting.Spot two = Modules.HOME.corner(2);
                String kept = two.value;
                try {
                    two.value = "16 -60 5 the_nether";
                    MenuScreen menu = new MenuScreen();
                    menu.init(MC(), 400, 300);
                    menu.show(MenuScreen.Page.BASE);
                    Modules.HOME.survey.all().forEach(f -> Modules.HOME.unopened());
                    return Modules.HOME.survey.all().size() + " found, " + Modules.HOME.unopened().size() + " not opened";
                } catch (RuntimeException e) {
                    return "failed: " + e;
                } finally {
                    two.value = kept;
                }
            });
            check("a corner in another dimension breaks nothing", crossed.startsWith("7 found"), crossed);
            // One step behind the wall it is somebody else's, in front of it the own one.
            cmd("fill 17 -60 -5 17 -58 5 air");
            cmd("fill 16 -60 2 16 -59 2 stone_bricks");
            cmd("setblock 17 -60 2 barrel");
            cmd("setblock 16 -60 4 air");
            cmd("setblock 17 -60 4 barrel");
            sleep(5);
            surveyed();
            check("a barrel behind the wall is not ours, one that lines it is", get(() -> Modules.HOME.survey.all().stream().noneMatch(f -> f.at().equals(new BlockPos(17, -60, 2))) && Modules.HOME.survey.all().stream().anyMatch(f -> f.at().equals(new BlockPos(17, -60, 4)))), get(() -> Modules.HOME.survey.all().toString()));
            cmd("setblock 17 -60 2 air");
            cmd("setblock 17 -60 4 air");
            set("heimkehr", "ecke2", "300 -60 5 overworld");
            sleep(3);
            check("corners too far apart say so, and nothing is dug all the same", get(() -> Modules.HOME.trouble().contains("too far apart") && Modules.HOME.walls() != null && Modules.HOME.survey.all().isEmpty()), get(() -> Modules.HOME.trouble()));
            set("heimkehr", "ecke2", marks[3]);
            set("heimkehr", "unten", 3.0);
            set("heimkehr", "oben", -10.0);
            sleep(3);
            check("top and bottom move the limits", get(() -> Modules.HOME.base().y1() == -71 && Modules.HOME.base().y2() == -46), get(() -> Modules.HOME.base()));
            set("heimkehr", "unten", 0.0);
            set("heimkehr", "oben", 0.0);
        }
        cmd("fill 6 -60 0 6 -59 0 air");
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(() -> MC().setScreen(null));
    }

    /** What the other parts leave out: material from a backpack and AE2, more ores, more machines of a kind and more than a stack. */
    private void sources() throws Exception {
        var server = MC().getSingleplayerServer();
        String[] marks = {"ecke1", "6 -61 -5 overworld", "ecke2", "16 -56 5 overworld", "start", "3 -60 0 overworld", "lager1", "12 -60 -4 overworld", "lager2", "14 -58 -1 overworld"};
        for (String kind : List.of("backpack", "ae2")) {
            Stores store = kind.equals("ae2") ? Stores.APPLIED : Stores.BACKPACK;
            if (!net.neoforged.fml.ModList.get().isLoaded(kind.equals("ae2") ? "ae2" : "sophisticatedbackpacks") || kind.equals("ae2") && server == null) continue;
            plain(marks);
            if (kind.equals("ae2")) {
                cmd("setblock 4 -48 6 ae2:creative_energy_cell");
                cmd("setblock 5 -48 6 ae2:drive");
                cmd("setblock 4 -47 6 ae2:wireless_access_point[facing=up]");
                sleep(100);
                LOG.info("SELFTEST AE2: {}", server.submit(() -> AppliedNet.fill(server.overworld().getBlockEntity(new BlockPos(4, -47, 6)), Map.of(net.minecraft.world.item.Items.RAW_IRON, 20L, net.minecraft.world.item.Items.COAL, 20L,
                        net.minecraft.world.item.Items.OAK_LOG, 20L, net.minecraft.world.item.Items.COBBLESTONE, 64L))).join());
                cmd("give @p ae2:wireless_crafting_terminal[ae2:wireless_link_target={dimension:\"minecraft:overworld\",pos:[I;4,-47,6]},ae2:stored_energy=1000000d]");
            } else {
                cmd("item replace entity @p hotbar.6 with sophisticatedbackpacks:backpack");
                for (String s : List.of("raw_iron 20", "coal 20", "oak_log 20", "cobblestone 64")) cmd("give @p " + s);
            }
            sleep(20);
            on(() -> store.open(p()));
            boolean open = until(() -> store.isOpen(p()), 10);
            sleep(20);
            if (kind.equals("backpack")) {
                on(() -> {
                    for (var s : p().containerMenu.slots) if (s.container == p().getInventory() && s.hasItem() && !store.device(s.getItem()))
                        MC().gameMode.handleInventoryMouseClick(p().containerMenu.containerId, s.index, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, p());
                });
                sleep(20);
            }
            int own = count("raw_iron");
            on(() -> p().closeContainer());
            sleep(10);
            boolean started = order("minecraft:iron_pickaxe", 1, 2), finished = until(() -> !Modules.PROCURE.running(), 120);
            sleep(20);
            on(() -> store.open(p()));
            until(() -> store.isOpen(p()), 10);
            sleep(20);
            int left = get(() -> store.isOpen(p()) ? store.read(p()).getOrDefault("minecraft:raw_iron", 0) : -1);
            on(() -> p().closeContainer());
            check("takes the material from " + kind, open && own == 0 && started && finished && count("iron_pickaxe") == 1 && left == 17 && tidy(), open + ", carried before " + own + ", " + started + " " + finished + ", pickaxes " + count("iron_pickaxe") + ", raw iron left " + left + ", " + notice());
            if (kind.equals("ae2")) cmd("fill 3 -48 6 6 -47 6 air");
        }
        for (String ore : List.of("gold", "diamond")) {
            plain(marks);
            equip(true);
            base(marks, Map.of("minecraft:coal", 20, "minecraft:oak_log", 20, "minecraft:cobblestone", 64));
            cmd("fill -12 -60 -3 -12 -60 6 " + ore + "_ore");
            turn("heimkehr", true);
            sleep(20);
            String wanted = ore.equals("gold") ? "gold_ingot" : "diamond_shovel";
            int n = ore.equals("gold") ? 3 : 1;
            boolean started = order("minecraft:" + wanted, n, 2), finished = until(() -> !Modules.PROCURE.running(), 300);
            sleep(20);
            check("mines " + ore + " and makes " + wanted, started && finished && count(wanted) >= n && !get(() -> m("afkmining").enabled.value), started + " " + finished + ", made " + count(wanted) + ", " + notice());
            turn("heimkehr", false);
        }
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) for (String kind : List.of("occupied", "twins", "factory", "three each", "80 at one")) {
            boolean one = kind.equals("80 at one"), three = kind.equals("three each"), factory = three || kind.equals("factory"), occupied = kind.equals("occupied");
            if ((one || occupied) && server == null) continue;
            plain(marks);
            base(marks, Map.of("minecraft:coal", 1));
            cmd("setblock 9 -60 4 mekanism:" + (factory ? "ultimate_enriching_factory" : "enrichment_chamber"));
            if (!one && !factory) cmd("setblock 11 -60 4 mekanism:enrichment_chamber");
            sleep(20);
            if (one) server.submit(() -> MachinePower.speed(server.overworld(), new BlockPos(9, -60, 4))).join();
            if (occupied) server.submit(() -> MachinePower.put(server.overworld(), new BlockPos(9, -60, 4), new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT))).join();
            int n = three ? 6 : factory ? 96 : one ? 80 : 3, used = three ? 18 : n;
            String from = three ? "mekanism:hdpe_pellet" : "redstone", to = three ? "mekanism:hdpe_sheet" : "mekanism:enriched_redstone";
            cmd("give @p " + from + " " + used);
            cmd("tp @p 1.5 -60 6.5");
            sleep(20);
            boolean started = order(to, n, 2), finished = worked(one ? 700 : 240);
            int made = count(to);
            check("enriches " + n + ", " + kind, started && finished && made == n && count(from) == 0 && count("dirt") == 0, started + " " + finished + ", made " + made + ", redstone " + count(from) + ", dirt " + count("dirt") + ", " + notice());
        }
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(() -> MC().setScreen(null));
    }

    /** What Baritone may do to the land, as it is set now. */
    private static String digging() {
        return get(() -> {
            var s = baritone.api.BaritoneAPI.getSettings();
            return "break " + s.allowBreak.value + ", place " + s.allowPlace.value + ", anyway " + s.allowBreakAnyway.value.size()
                    + ", guards " + java.util.stream.Stream.of("autofight", "autoeat", "autototem", "nofall").map(id -> String.valueOf(m(id).enabled.value)).toList();
        });
    }

    /** Drops of monsters from a marked place: alone, together with ore, and the reasons not to go. */
    /** What goes on around an order, and what an order that went outside leaves behind. */
    private void orders(List<String> kinds) throws Exception {
        String[] marks = {"ecke1", "6 -61 -5 overworld", "ecke2", "16 -56 5 overworld", "start", "3 -60 0 overworld", "lager1", "12 -60 -4 overworld", "lager2", "14 -58 -1 overworld", "jagd1", "-20 -60 0 overworld", "jagd2", "-32 -60 12 overworld"};
        if (SERVER == null) world = MC().getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
        for (String kind : kinds) {
            if (kind.equals("shooter") && MC().getSingleplayerServer() == null) continue;
            plain(marks);
            base(marks, Map.of("minecraft:oak_log", 20, "minecraft:coal", 8, "minecraft:cobblestone", 32));
            equip(true);
            cmd("time set midnight");
            if (kind.equals("totem")) cmd("give @p totem_of_undying");
            turn("heimkehr", true);
            cmd("tp @p 1.5 -60 6.5");
            sleep(40);
            long since = System.currentTimeMillis();
            boolean started;
            if (kind.equals("player") || kind.equals("wall")) {
                boolean wall = kind.equals("wall");
                net.minecraft.client.player.RemotePlayer other = null;
                if (wall) {
                    turn("autofight", true);
                    cmd("summon spider 3 -54 3 {NoAI:1b,NoGravity:1b}");
                } else other = get(() -> {
                    var o = new net.minecraft.client.player.RemotePlayer(MC().level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Mitspieler"));
                    o.setPos(1.5, -60, -2.5);
                    MC().level.addEntity(o);
                    return o;
                });
                sleep(10);
                started = order("minecraft:chest", 1, 2);
                until(() -> !Modules.PROCURE.running(), 300);
                sleep(10);
                check("an order is done beside " + (wall ? "a spider up on the wall" : "another player"), started && count("minecraft:chest") == 1 && (!wall || alive("spider") == 1), (System.currentTimeMillis() - since) / 1000 + " s, " + notice());
                var gone = other;
                if (gone != null) on(() -> gone.discard());
                continue;
            }
            // Health that falls without a blow.
            String frail = "attribute @p minecraft:generic.max_health base set ";
            if (kind.equals("weak start")) {
                cmd(frail + 3);
                sleep(10);
                started = order("minecraft:bone_block", 1, 2);
                sleep(60);
                check("takes no order with too little health", !started && get(() -> p() != null) && notice().contains("ealth"), started + ", " + notice());
                if (get(() -> p() == null)) rejoin();
                cmd(frail + 20);
                continue;
            }
            if (kind.equals("own choice")) turn("nofall", true);
            started = order("minecraft:bone_block", 1, 2);
            boolean out = until(() -> p().getX() < -14, 60);
            if (kind.equals("own choice")) {
                boolean helped = get(() -> m("autofight").enabled.value);
                click("nofall", "on.nofall");
                on(() -> MC().setScreen(null));
                sleep(10);
                var stored = Modules.read(Modules.profile("x").resolveSibling("kyrox.properties"));
                var profile = get(Modules::store);
                check("stores what was chosen and not what is lent", out && helped && stored.getProperty("autofight.an").equals("false") && profile.getProperty("autofight.an").equals("false"), helped + ", " + stored.getProperty("autofight.an") + ", " + profile.getProperty("autofight.an"));
                check("a switch turned during the order counts at once", !get(() -> m("nofall").enabled.value) && get(() -> Modules.PROCURE.running()), "");
                boolean eats = !profile.getProperty("autoeat.an").equals("true");
                var other = new java.util.Properties();
                other.setProperty("autoeat.an", "" + eats);
                on(() -> Modules.apply(other));
                press();
                until(() -> !Modules.PROCURE.running(), 10);
                sleep(10);
                check("a profile loaded during the order counts after it", get(() -> m("autoeat").enabled.value) == eats, "autoeat " + !eats + " before");
                turn("autoeat", !eats);
                check("and after it", !get(() -> m("nofall").enabled.value) && !get(() -> m("autofight").enabled.value), "nofall " + get(() -> m("nofall").enabled.value));
                continue;
            }
            cmd("give @p bone 3");
            boolean way = kind.equals("on the way"), shooter = kind.equals("shooter");
            boolean home = until(() -> Modules.PROCURE.running() && !Modules.AFK_MINING.enabled.value && p().getX() > -5, 60);
            if (way) cmd("tp @p -10 -60 0");
            sleep(way ? 5 : 20);
            if (get(() -> p() == null)) {
                check("is still there before " + kind, false, leftBecause());
                rejoin();
                continue;
            }
            if (kind.equals("totem")) cmd("clear @p totem_of_undying");
            else cmd(frail + 3);
            if (kind.equals("danger") || way || shooter) {
                sleep(way ? 0 : 10);
                home &= way || get(() -> p() != null);
                if (shooter) {
                    // Further away than others are looked for, and nothing between them.
                    cmd("fill 6 -60 -4 6 -57 4 air");
                    cmd("summon skeleton -12 -60 0 {NoAI:1b,PersistenceRequired:1b,Rotation:[-90f,0f]}");
                    cmd("execute as @e[type=skeleton] at @s run tp @s ~ ~ ~ facing entity @p eyes");
                    MC().getSingleplayerServer().submit(() -> MC().getSingleplayerServer().overworld().getAllEntities().forEach(e -> { if (e instanceof net.minecraft.world.entity.monster.Skeleton s) s.setAggressive(true); })).join();
                } else if (home && !way) cmd("summon zombie 1 -60 -6 {NoAI:1b}");
                long came = System.currentTimeMillis();
                boolean left = until(() -> MC().player == null, 60);
                // At once, not only after digging in.
                if (shooter) left &= System.currentTimeMillis() - came < 4000;
                sleep(20);
                String screen = leftBecause();
                check("leaves with little health, " + kind, started && home && left && screen.contains("Craft Item ended"), left + ", " + screen);
            } else {
                until(() -> MC().player == null || !Modules.PROCURE.running(), 120);
                sleep(20);
                boolean here = get(() -> p() != null);
                check("stays at home without an enemy, " + kind, started && home && here && count("minecraft:bone_block") == 1, home + ", " + (here ? notice() : leftBecause()));
            }
            if (get(() -> p() == null)) rejoin();
            cmd(frail + 20);
            cmd("effect give @p instant_health 1 5 true");
        }
        plain(marks);
    }

    private void hunt(List<String> kinds) throws Exception {
        String[] marks = {"ecke1", "6 -61 -5 overworld", "ecke2", "16 -56 5 overworld", "start", "3 -60 0 overworld", "lager1", "12 -60 -4 overworld", "lager2", "14 -58 -1 overworld"};
        // A value of its own shows whether the list comes back too.
        on(() -> baritone.api.BaritoneAPI.getSettings().allowBreakAnyway.value = new java.util.ArrayList<>(List.of(net.minecraft.world.level.block.Blocks.DIRT)));
        // Whoever has it off gets it only for the order.
        turn("autofight", false);
        String rights = digging();
        if (SERVER == null) world = MC().getSingleplayerServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
        for (String kind : kinds) {
            plain(marks);
            base(marks, Map.of("minecraft:oak_log", 20, "minecraft:coal", 8, "minecraft:cobblestone", 32));
            equip(true);
            cmd("time set midnight");
            boolean night = kind.equals("night");
            cmd("difficulty " + (night && Boolean.getBoolean("kyrox.selftest.hard") ? "hard" : "normal"));
            boolean both = kind.equals("string and iron"), base = kind.equals("in the base"), walled = kind.equals("walled off");
            // A server remembers the marks of the run before.
            for (String m : List.of("jagd1", "jagd2")) set("heimkehr", m, "");
            if (!kind.equals("unmarked")) {
                set("heimkehr", "jagd1", (base ? "9 -60 0" : "-20 -60 0") + " overworld");
                set("heimkehr", "jagd2", (base ? "12 -60 3" : "-32 -60 12") + " overworld");
            }
            if (both) cmd("fill -4 -60 -30 2 -60 -30 iron_ore");
            // A closed room with a spawner and one way in, the player waits inside.
            boolean den = kind.startsWith("den");
            if (den) {
                cmd("fill -33 -61 -1 -20 -56 11 stone_bricks hollow");
                cmd("fill -20 -60 5 -20 -59 5 air");
                cmd("setblock -28 -60 5 spawner{SpawnData:{entity:{id:\"minecraft:skeleton\"}}}");
                set("heimkehr", "jagd1", "-22 -60 5 overworld");
                set("heimkehr", "jagd2", "-32 -60 10 overworld");
            }
            if (walled) cmd("fill -22 -61 -2 -18 -57 2 obsidian hollow");
            turn("heimkehr", true);
            cmd("tp @p 1.5 -60 6.5");
            sleep(40);
            Map<BlockPos, net.minecraft.world.level.block.Block> house = get(SelfTest::house);
            String wanted = both ? "crossbow" : "bone_block";
            if (night) cmd("gamerule doMobSpawning true");
            int before = deaths;
            long since = System.currentTimeMillis();
            boolean started = order("minecraft:" + wanted, 1, 2), over = false, gone = false, calm = false, met = false, chased = false;
            if (kind.equals("moved into the base")) {
                set("heimkehr", "jagd1", "9 -60 0 overworld");
                set("heimkehr", "jagd2", "12 -60 3 overworld");
            }
            float low = 20;
            for (int i = 0; i < (night || den ? 9000 : 2400) && !over; i++) {
                sleep(2);
                if (get(() -> p() == null)) {
                    // In the night leaving in time is what it is meant to do.
                    gone = true;
                    break;
                }
                low = Math.min(low, get(() -> p().getHealth()));
                // An order waits while an enemy is about; who is it?
                if (both && i % 200 == 0) LOG.info("SELFTEST near: at {}, {}, {}", get(() -> p().blockPosition().toShortString()), get(() -> Modules.AUTO_FIGHT.status()), get(() -> Targets.near(p(), 16, false, false, false).stream()
                        .map(e -> e.getType().toShortString() + " " + e.blockPosition().toShortString() + (p().hasLineOfSight(e) ? " seen" : "")).toList()));
                over = !get(() -> Modules.PROCURE.running());
                boolean there = get(() -> p().getX() < -14);
                // They come after the player when the hunt itself is over.
                if (kind.startsWith("followed") && !chased && count("bone") >= 3 && get(() -> p().getX() > 0 && !Modules.AFK_MINING.active())) {
                    chased = true;
                    for (int z : new int[] {-3, 0, 3}) cmd("summon zombie -3 -60 " + z);
                }
                if (night && i % 600 == 0) LOG.info("SELFTEST night: health {}, bones {}, enemies {}, at {}, {}", get(() -> p().getHealth()), count("bone"), get(() -> Targets.near(p(), 32, false, false, false).size()), get(() -> p().blockPosition().toShortString()), get(() -> Modules.AUTO_FIGHT.status()));
                if (over || !there || night || den || i % 40 != 0) continue;
                if (kind.equals("stopped")) press();
                else if (kind.equals("dead")) cmd("kill @p");
                // The world is left when something that protects has failed.
                else if (kind.equals("left")) breakDown(Modules.AUTO_FIGHT);
                else if (kind.equals("only the right ones")) {
                    until(() -> p().blockPosition().closerThan(new BlockPos(-20, -60, 0), 3), 20);
                    cmd("summon creeper -31 -60 11 {NoAI:1b}");
                    sleep(200);
                    calm = get(() -> p().blockPosition().closerThan(new BlockPos(-20, -60, 0), 4));
                    cmd("summon skeleton -31 -60 0 {NoAI:1b}");
                    sleep(20);
                    met = until(() -> alive0("skeleton") == 0, 60);
                    calm &= alive("creeper") == 1;
                    press();
                }
                else if (!walled && (both || count("bone") < 3) && alive(both ? "spider" : "skeleton") < 2) cmd("summon " + (both ? "spider" : "skeleton") + " -28 -60 " + (3 + i / 40 % 8));
            }
            sleep(20);
            // What happens on coming back among the monsters is not the order's doing and is told on its own.
            int died = deaths - before;
            if (gone) {
                on(() -> Modules.AUTO_FIGHT.failed = false);
                if (night) {
                    // As it is for everyone who has not changed it.
                    turn("ladeschutz", true);
                    LOG.info("SELFTEST night: left alive {}, {}", died == 0, leftBecause());
                    sleep(40);
                    join();
                    until(() -> MC().player != null && MC().screen == null || MC().screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen || deaths > before, 90);
                    sleep(40);
                    LOG.info("SELFTEST night: back among the monsters: died {}, in the world {}, {}", deaths > before, get(() -> p() != null), leftBecause());
                }
                if (get(() -> p() == null)) rejoin();
                turn("ladeschutz", false);
            }
            cmd("gamerule doMobSpawning false");
            check("Baritone may do what it could before, " + kind, digging().equals(rights), rights + " -> " + digging());
            String told = notice();
            var now = get(SelfTest::house);
            boolean whole = now.keySet().stream().allMatch(at -> now.get(at) == house.get(at)), off = !get(() -> m("afkmining").enabled.value);
            String state = started + " " + over + " in " + (System.currentTimeMillis() - since) / 1000 + " s, has " + count(wanted) + ", bones " + count("bone") + ", string " + count("string") + ", lowest health " + low + ", base whole " + whole + ", mining off " + off + ", at " + get(() -> p().blockPosition().toShortString()) + ", " + told;
            boolean fine = over && whole && deaths == before;
            switch (kind) {
                case "unmarked" -> check("hunts nothing without marks", fine && !started && told.contains("unting area"), state);
                case "in the base" -> check("does not hunt in the base", fine && !started && told.contains("in the base"), state);
                case "walled off" -> check("no way to the place for hunting", fine && started && off && count(wanted) == 0 && told.contains("No way to the hunting area"), state);
                case "stopped" -> check("the button ends the hunt", fine && started && off && told.contains("cancelled"), state);
                case "moved into the base" -> check("does not hunt where the marks are moved into the base", fine && started && off && told.contains("in the base"), state);
                case "only the right ones" -> check("walks only to what gives the item", fine && started && off && calm && met, "calm " + calm + ", met " + met + ", " + state);
                case "followed 1", "followed 2" -> check("defends itself when it is followed home", fine && started && off && chased && count(wanted) >= 1 && alive("zombie") == 0, "chased " + chased + ", zombies " + alive("zombie") + ", " + state);
                case "dead" -> check("dying ends the hunt", over && started && off && deaths == before + 1, state);
                case "left" -> check("leaving the world ends the hunt", gone && off && deaths == before && !get(() -> Modules.PROCURE.running()), state);
                case "night" -> check("gets through the night alive", off && died == 0 && (gone || over), "left " + gone + ", " + state);
                default -> check("hunts for " + kind, fine && started && off && count(wanted) >= 1, state);
            }
            turn("heimkehr", false);
            for (String m : List.of("jagd1", "jagd2")) set("heimkehr", m, "");
            cmd("kill @e[type=!player]");
        }
        on(() -> baritone.api.BaritoneAPI.getSettings().allowBreakAnyway.reset());
        cmd("time set noon");
        cmd("difficulty normal");
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(() -> MC().setScreen(null));
    }

    /** Wheat for bread from a marked field, outside the base and in it, one that is not ripe, and a storage without a chest. */
    private void fields() throws Exception {
        String[] marks = {"ecke1", "6 -61 -5 overworld", "ecke2", "16 -56 5 overworld"};
        for (String kind : List.of("nook", "shut", "outside", "inside", "far", "unripe", "full", "stopped")) {
            boolean inside = kind.equals("inside"), far = kind.equals("far"), ripe = !kind.equals("unripe");
            plain(marks);
            base(marks, Map.of("minecraft:oak_log", 20));
            int x = inside ? 8 : far ? -60 : -8, z = inside ? 0 : -6, wide = inside ? 5 : 6, deep = inside ? 3 : 5;
            String area = " " + z + " " + (x + wide - 1) + " ", end = " " + (z + deep - 1) + " ";
            // Wheat does not hold in the dark.
            if (inside) {
                cmd("setblock 10 -57 1 sea_lantern");
                sleep(20);
            }
            if (far) cmd("forceload add " + x + " " + z + " " + (x + wide) + " " + (z + deep));
            cmd("fill " + x + " -61" + area + "-61" + end + "farmland[moisture=7]");
            cmd("fill " + x + " -60" + area + "-60" + end + "wheat[age=" + (ripe ? 7 : 3) + "]");
            // One block of water, as nobody may trample or dry the field in the meantime.
            cmd("tp @p " + (x + 2) + ".5 -60 " + (z + deep) + ".5");
            sleep(40);
            // The field belongs to the base.
            if (!inside) set("heimkehr", "ecke1", (x - 1) + " -61 -10 overworld");
            if (!ripe) cmd("gamerule randomTickSpeed 0");
            if (kind.equals("full")) cmd("give @p dirt " + 64 * 27);
            // A wheat that lies there already: where nobody can stand, or where nobody gets at it.
            if (kind.equals("nook")) cmd("setblock " + (x + 2) + " -60 " + (z - 1) + " oak_fence");
            if (kind.equals("shut")) {
                cmd("fill " + (x + 1) + " -60 " + (z - 3) + " " + (x + 3) + " -59 " + (z - 1) + " glass");
                cmd("setblock " + (x + 2) + " -60 " + (z - 2) + " air");
            }
            if (kind.equals("nook") || kind.equals("shut")) cmd("summon item " + (x + 2.5) + " " + (kind.equals("nook") ? -58.4 : -59.9) + " " + (z + (kind.equals("nook") ? -.5 : -1.5)) + " {Item:{id:\"minecraft:wheat\",count:1},Motion:[0d,0d,0d]}");
            Map<BlockPos, net.minecraft.world.level.block.Block> house = get(SelfTest::house);
            sleep(10);
            int sown = get(() -> (int) BlockPos.betweenClosedStream(x, -60, z, x + wide - 1, -60, z + deep - 1).filter(at -> MC().level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.WHEAT)).count());
            var world = MC().getSingleplayerServer();
            BlockPos spot = new BlockPos(x, -60, z);
            if (world != null) LOG.info("SELFTEST field {}: sown {}, sky {}, raw {}, at {}, surface {}, time {}", kind, sown, world.submit(() -> world.overworld().getBrightness(net.minecraft.world.level.LightLayer.SKY, spot)).join(),
                    world.submit(() -> world.overworld().getRawBrightness(spot, 0)).join(), world.overworld().getBlockState(spot), world.overworld().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z), world.overworld().getDayTime());
            // Seen from near once; it is remembered.
            order("minecraft:bread", 2, 0);
            cmd("tp @p 1.5 -60 6.5");
            sleep(20);
            boolean started = order("minecraft:bread", 2, 2);
            if (kind.equals("stopped")) {
                until(() -> count0or(net.minecraft.world.item.Items.WHEAT) > 0, 60);
                cmd("tp @p " + (x + 2) + ".5 -60 " + (z + 2) + ".5");
                sleep(5);
                check("the ground is told early only for a short fall", get(() -> {
                    p().fallDistance = 2;
                    boolean small = BaseGuard.landsOnField(p());
                    p().fallDistance = 3;
                    boolean high = BaseGuard.landsOnField(p());
                    p().fallDistance = 0;
                    return small && !high;
                }), "");
                press();
            }
            boolean over = until(() -> !Modules.PROCURE.running(), 180);
            sleep(20);
            String told = notice();
            if (far) {
                cmd("tp @p " + (x + 2) + ".5 -60 " + (z + deep) + ".5");
                sleep(60);
            }
            int fx = x, fz = z, w = wide, d = deep;
            int[] left = get(() -> {
                int plants = 0, soil = 0;
                for (int i = 0; i < w; i++) for (int k = 0; k < d; k++) {
                    if (MC().level.getBlockState(new BlockPos(fx + i, -60, fz + k)).is(net.minecraft.world.level.block.Blocks.WHEAT)) plants++;
                    if (MC().level.getBlockState(new BlockPos(fx + i, -61, fz + k)).is(net.minecraft.world.level.block.Blocks.FARMLAND)) soil++;
                }
                return new int[] {plants, soil};
            });
            Map<BlockPos, net.minecraft.world.level.block.Block> now = far ? house : get(SelfTest::house);
            boolean whole = now.keySet().stream().allMatch(at -> now.get(at) == house.get(at));
            String state = started + " " + over + ", bread " + count("bread") + ", wheat " + count("wheat") + ", plants " + left[0] + " of " + sown + ", farmland " + left[1] + " of " + w * d + ", base whole " + whole + ", " + told;
            if (kind.equals("stopped")) check("the button ends the harvest", started && over && count("bread") == 0 && count("wheat") > 0 && left[1] == w * d && whole, state);
            else check("bread from the field, " + kind, started && over && whole && left[1] == w * d && (ripe ? count("bread") == 2 && count("wheat") <= 2 && left[0] == w * d : count("bread") == 0 && left[0] == w * d && told.contains("nothing in the field is ripe")), state);
            cmd("gamerule randomTickSpeed 3");
            cmd("fill " + x + " -61" + area + "-61" + end + "grass_block");
            cmd("fill " + x + " -60" + area + "-60" + end + "air");
            cmd("fill " + (x + 1) + " -60 " + (z - 3) + " " + (x + 3) + " -59 " + (z - 1) + " air");
            cmd("kill @e[type=item]");
            if (far) cmd("forceload remove all");
        }
        // What lies in the base stays there, the same ore is mined outside.
        plain(marks);
        base(marks, Map.of("minecraft:oak_log", 20));
        cmd("fill -8 -61 -6 -3 -61 -2 farmland[moisture=7]");
        cmd("fill -8 -60 -6 -3 -60 -2 wheat[age=7]");
        cmd("fill -7 -62 -5 -4 -62 -3 emerald_ore");
        cmd("fill 1 -63 -40 4 -63 -38 emerald_ore");
        set("heimkehr", "ecke1", "-9 -61 -10 overworld");
        turn("heimkehr", true);
        equip(true);
        cmd("tp @p 1.5 -60 -3.5");
        sleep(40);
        boolean began = order("minecraft:emerald_block", 1, 2), ended = until(() -> !Modules.PROCURE.running(), 240);
        sleep(20);
        String dug = notice() + ", at " + get(() -> p().blockPosition().toShortString()) + ", emeralds " + count("emerald") + ", lying " + get(() -> MC().level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, p().getBoundingBox().inflate(40)).stream().map(e -> e.getItem() + " " + e.blockPosition().toShortString()).toList());
        // The field is counted from beside it, or it may not even be loaded.
        if (!ended) press();
        cmd("tp @p 1.5 -60 -3.5");
        sleep(60);
        long soil = get(() -> BlockPos.betweenClosedStream(-8, -61, -6, -3, -61, -2).filter(at -> MC().level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.FARMLAND)).count());
        long plants = get(() -> BlockPos.betweenClosedStream(-8, -60, -6, -3, -60, -2).filter(at -> MC().level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.WHEAT)).count());
        long ore = get(() -> BlockPos.betweenClosedStream(-7, -62, -5, -4, -62, -3).filter(at -> MC().level.getBlockState(at).is(net.minecraft.world.level.block.Blocks.EMERALD_ORE)).count());
        check("ore in the base stays, the same outside is mined", began && ended && ore == 12 && count("emerald_block") == 1 && soil == 30 && plants == 30, began + " " + ended + ", has " + count("emerald_block") + ", farmland " + soil + ", plants " + plants + " of 30, " + dug);
        turn("heimkehr", false);
        cmd("fill -7 -62 -5 -4 -62 -3 dirt");
        cmd("fill 1 -60 -40 4 -60 -38 air");
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(() -> MC().setScreen(null));
    }

    /** Presses a button on the page of a function, as a player does. */
    private static void click(String id, String button) throws Exception {
        var screen = new MenuScreen[1];
        on(() -> {
            MC().setScreen(screen[0] = new MenuScreen());
            // The switch is on the card, which an open panel covers.
            screen[0].show(m(id).category, button.startsWith("on.") ? null : m(id));
        });
        sleep(6);
        on(() -> {
            try {
                var zones = MenuScreen.class.getDeclaredField("zones");
                zones.setAccessible(true);
                for (Object z : List.copyOf((List<?>) zones.get(screen[0]))) {
                    var name = z.getClass().getDeclaredMethod("id");
                    var run = z.getClass().getDeclaredMethod("click");
                    name.setAccessible(true);
                    run.setAccessible(true);
                    if (!name.invoke(z).equals(button.startsWith("on.") ? button : "set." + button)) continue;
                    ((Runnable) run.invoke(z)).run();
                    return;
                }
                throw new IllegalStateException("no button " + button);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            } finally {
                MC().setScreen(null);
            }
        });
        sleep(4);
    }

    private static void menu(String name, String id) throws Exception {
        on(() -> {
            size(1920, 1080);
            var screen = new MenuScreen();
            MC().setScreen(screen);
            screen.show(m(id).category, m(id));
        });
        sleep(20);
        shot("bild-" + name);
        on(() -> { MC().setScreen(null); size(1600, 900); });
        sleep(6);
    }

    /** Goes there and presses the button of the mark. */
    private static void mark(String which, double x, int y, double z) throws Exception {
        cmd("tp @p " + x + " " + y + " " + z);
        until(() -> p().onGround(), 5);
        sleep(10);
        set("heimkehr", which, "");
        if (which.equals("start")) {
            on(() -> Modules.HOME.settings.stream().filter(v -> v.key.equals(which)).forEach(v -> ((com.sxwxbxr.kyrox.core.Setting.Spot) v).value = p().getBlockX() + " " + p().getBlockY() + " " + p().getBlockZ() + " " + p().level().dimension().location().getPath()));
            return;
        }
        on(() -> {
            var screen = new MenuScreen();
            MC().setScreen(screen);
            screen.show(MenuScreen.Page.BASE);
        });
        sleep(6);
        click(which.replace("ecke", "corner").replace("jagd", "hunt"));
        on(() -> MC().setScreen(null));
    }

    private static Map<BlockPos, net.minecraft.world.level.block.Block> blocks(BlockPos a, BlockPos b) {
        Map<BlockPos, net.minecraft.world.level.block.Block> out = new java.util.HashMap<>();
        for (BlockPos at : BlockPos.betweenClosed(a, b)) out.put(at.immutable(), MC().level.getBlockState(at).getBlock());
        return out;
    }

    /** Of an item in every storage between two places, -1 at a server. */
    private static int stored(BlockPos a, BlockPos b, String id) throws Exception {
        var server = MC().getSingleplayerServer();
        if (server == null) return -1;
        return server.submit(() -> {
            int n = 0;
            for (BlockPos at : BlockPos.betweenClosed(a, b)) {
                var h = server.overworld().getBlockEntity(at) == null ? null : server.overworld().getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, at.immutable(), null);
                if (h != null) for (int i = 0; i < h.getSlots(); i++) if (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(h.getStackInSlot(i).getItem()).toString().equals(id)) n += h.getStackInSlot(i).getCount();
            }
            return n;
        }).join();
    }

    /** A free place of this size in the natural land, at its usual height. */
    private static BlockPos land(int wide, int deep) throws Exception {
        for (int k = 0; k < 12; k++) {
            BlockPos found = get(() -> {
                int px = p().getBlockX(), pz = p().getBlockZ();
                BlockPos best = null;
                int least = 5;
                for (int x = px - 50; x < px + 50 - wide; x += 4) for (int z = pz - 50; z < pz + 50 - deep; z += 4) {
                    int low = 999, high = -999;
                    boolean dry = true;
                    for (int i = 0; i <= wide && dry; i += 2) for (int d = 0; d <= deep; d += 2) {
                        int y = MC().level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x + i, z + d);
                        low = Math.min(low, y);
                        high = Math.max(high, y);
                        dry &= y > 55 && MC().level.getFluidState(new BlockPos(x + i, y - 1, z + d)).isEmpty();
                    }
                    if (dry && high - low < least) {
                        least = high - low;
                        best = new BlockPos(x, (low + high) / 2, z);
                    }
                }
                return best;
            });
            if (found != null) return found;
            cmd("tp @p ~160 200 ~40");
            sleep(200);
        }
        throw new IllegalStateException("no land");
    }

    /** A house in natural land, claimed and marked by standing there and pressing the buttons, and orders one after the other. */
    private void practice() throws Exception {
        for (String c : List.of("gamerule doMobSpawning false", "gamerule doDaylightCycle false", "gamerule keepInventory true", "clear @p", "effect give @p resistance 5 4 true")) cmd(c);
        for (String m : List.of("ecke1", "ecke2", "start", "lager1", "lager2", "feld1", "feld2")) set("heimkehr", m, "");
        cmd("gamemode creative @p");
        sleep(60);
        BlockPos o = land(30, 14).offset(12, -1, 1);
        int x = o.getX(), y = o.getY(), z = o.getZ();
        BlockPos a = o, b = o.offset(14, 6, 12);
        LOG.info("SELFTEST house at {}, ground {} to {}", o.toShortString(), get(() -> MC().level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x - 1, z + 6)), get(() -> MC().level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x + 15, z + 6)));
        cmd("tp @p " + (x - 4) + " " + (y + 12) + " " + (z + 6));
        cmd("fill " + x + " " + (y - 3) + " " + z + " " + (x + 14) + " " + (y - 1) + " " + (z + 12) + " dirt");
        cmd("fill " + x + " " + y + " " + z + " " + (x + 14) + " " + (y + 6) + " " + (z + 12) + " stone_bricks hollow");
        cmd("fill " + (x - 5) + " " + (y + 1) + " " + (z + 4) + " " + (x - 1) + " " + (y + 5) + " " + (z + 8) + " air");
        cmd("fill " + (x - 5) + " " + (y - 1) + " " + (z + 4) + " " + (x - 1) + " " + y + " " + (z + 8) + " grass_block");
        cmd("fill " + (x + 7) + " " + (y + 1) + " " + (z + 1) + " " + (x + 7) + " " + (y + 5) + " " + (z + 11) + " oak_planks");
        door(x, y, z + 6);
        door(x + 7, y, z + 3);
        // What stands and hangs around in a base.
        for (String c : List.of("1 1 1 bookshelf", "2 1 1 oak_slab", "3 1 9 crafting_table", "4 1 7 oak_fence", "4 2 7 lantern", "2 1 6 red_carpet", "3 1 6 red_carpet", "9 1 10 oak_stairs[facing=north]", "10 1 6 oak_fence", "5 1 1 furnace[facing=south]")) put(o, c);
        for (String c : List.of("3 5 4", "3 5 9", "10 5 4", "10 5 9")) put(o, c + " sea_lantern");
        // One circuit: a charged cube, a cable over all machines and through the wall to the storage.
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            machines(o);
            sleep(20);
            long empty = energy(o.offset(2, 1, 11));
            for (int i = 1; i <= 13; i++) put(o, i + " 2 11 mekanism:basic_universal_cable");
            cube(o.offset(1, 1, 11));
            sleep(100);
            long[] now = {energy(o.offset(2, 1, 11)), energy(o.offset(3, 1, 11)), energy(o.offset(4, 1, 11)), energy(o.offset(1, 1, 11))};
            check("the cables charge every machine", SERVER != null || empty == 0 && now[0] > 0 && now[1] > 0 && now[2] > 0 && now[3] < CHARGE, empty + " -> " + java.util.Arrays.toString(now));
        }
        // The field beside the house, a bit lower or higher than its floor.
        cmd("fill " + (x - 11) + " " + (y + 1) + " " + (z + 4) + " " + (x - 6) + " " + (y + 5) + " " + (z + 8) + " air");
        cmd("fill " + (x - 11) + " " + (y - 1) + " " + (z + 4) + " " + (x - 6) + " " + (y - 1) + " " + (z + 8) + " dirt");
        cmd("fill " + (x - 11) + " " + y + " " + (z + 4) + " " + (x - 6) + " " + y + " " + (z + 8) + " farmland[moisture=7]");
        cmd("fill " + (x - 11) + " " + (y + 1) + " " + (z + 4) + " " + (x - 6) + " " + (y + 1) + " " + (z + 8) + " wheat[age=7]");
        cmd("kill @e[type=item]");
        cmd("gamemode survival @p");
        for (int cx = x - 12 >> 4; cx <= x + 15 >> 4; cx++) for (int cz = z - 1 >> 4; cz <= z + 13 >> 4; cz++) {
            cmd("tp @p " + (cx * 16 + 8) + " " + (y + 12) + " " + (cz * 16 + 8));
            sleep(10);
            cmd("ftbchunks claim");
            sleep(10);
        }
        // Around the house on the ground, and as near to the walls inside as the chests let a player stand.
        mark("ecke1", x - 11.5, ground(x - 12, z - 1), z - .5);
        String one = said("minecraft:chest", 1);
        check("one corner is told", one.contains("corner 2 of the base is missing"), one);
        mark("ecke2", x + 15.5, ground(x + 15, z + 13), z + 13.5);
        cmd("fill " + (x - 11) + " " + y + " " + (z + 4) + " " + (x - 6) + " " + y + " " + (z + 8) + " farmland[moisture=7]");
        cmd("fill " + (x - 11) + " " + (y + 1) + " " + (z + 4) + " " + (x - 6) + " " + (y + 1) + " " + (z + 8) + " wheat[age=7]");
        cmd("gamerule randomTickSpeed 0");
        String marks = get(() -> m("heimkehr").settings.stream().filter(v -> v instanceof com.sxwxbxr.kyrox.core.Setting.Spot).map(v -> v.key + "=" + v.value).toList().toString());
        LOG.info("SELFTEST marks {}", marks);
        String start = get(() -> String.valueOf(m("heimkehr").settings.stream().filter(v -> v.key.equals("start")).findFirst().orElseThrow().value));
        mark("start", x + 3.5, y + 1, z + 6.5);
        String two = said("minecraft:chest", 1);
        check("a start point in the base is told", two.contains("The exit lies inside the base"), two);
        set("heimkehr", "start", start);
        for (String kind : List.of("chests", "terminal")) {
            boolean terminal = kind.equals("terminal");
            if (terminal && !net.neoforged.fml.ModList.get().isLoaded("refinedstorage")) continue;
            cmd("clear @p");
            String goods = "";
            int slot = 0;
            for (String g : List.of("oak_log 40", "raw_iron 40", "coal 40", "cobblestone 64", "redstone 40")) goods += (goods.isEmpty() ? "" : ",") + "{Slot:" + slot++ + "b,id:\"minecraft:" + g.split(" ")[0] + "\",count:" + g.split(" ")[1] + "}";
            for (String c : List.of("13 1 2", "13 3 5", "13 1 8", "13 1 10", "13 2 10", "13 3 10")) put(o, c + " air");
            if (terminal) {
                put(o, "13 1 10 refinedstorage:controller");
                put(o, "13 2 10 refinedstorage:disk_drive");
                put(o, "13 3 10 refinedstorage:cable");
                put(o, "13 3 9 refinedstorage:cable");
                put(o, "13 3 8 refinedstorage:grid");
                put(o, "13 1 11 mekanism:basic_universal_cable");
                BlockPos drive = o.offset(13, 2, 10), grid = o.offset(13, 3, 8);
                cmd("give @p refinedstorage:4k_storage_disk");
                boolean disk = into(drive, y + 1), item = true;
                for (String g : List.of("oak_log 40", "raw_iron 40", "coal 40", "cobblestone 64", "redstone 40")) cmd("give @p " + g);
                item = into(grid, y + 1);
                check("controller with power, disk drive with a disk, items on the disk", disk && item, disk + " " + item);
            } else {
                put(o, "13 1 2 chest[facing=west]{Items:[" + goods + "]}");
                put(o, "13 3 5 barrel[facing=west]");
                put(o, "13 1 8 " + (net.neoforged.fml.ModList.get().isLoaded("sophisticatedstorage") ? "sophisticatedstorage:chest[facing=west]" : "chest[facing=west]"));
            }
            equip(true);
            // The player looks into it once, or knows nothing of it.
            on(() -> { Modules.keep("bestand", new com.sxwxbxr.kyrox.core.Stock().save()); Modules.keep("lager", new com.sxwxbxr.kyrox.core.Stock().save()); Modules.HOME.moved(); Modules.PROCURE.moved(); });
            BlockPos box = o.offset(13, terminal ? 3 : 1, terminal ? 8 : 2);
            cmd("tp @p " + (box.getX() - 1.5) + " " + (y + 1) + " " + (box.getZ() + .5));
            sleep(30);
            surveyed();
            int shut = get(() -> Modules.HOME.unopened().size());
            check("knows that nobody has opened the chests", terminal ? shut == 0 : shut == 3, shut);
            on(() -> p().closeContainer());
            face(box);
            on(() -> MC().gameMode.useItemOn(p(), net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(box), net.minecraft.core.Direction.WEST, box, false)));
            boolean opened = until(() -> p().containerMenu != p().inventoryMenu, 10);
            sleep(60);
            on(() -> p().closeContainer());
            sleep(20);
            String known = get(() -> Modules.kept("lager") + " / " + Modules.kept("bestand"));
            check("the storage is noted when opened, " + kind, opened && known.contains("raw_iron"), opened + " " + known);
            turn("heimkehr", true);
            on(() -> MC().gui.getChat().clearMessages(true));
            if (terminal) picture("netz", x + 9.4, y + 2.8, z + 6.4, x + 12.8, y + 1.9, z + 10.6);
            else {
                put(o, "-4 1 7 oak_sign[rotation=4]{front_text:{messages:['\"\"','\"Startpunkt\"','\"\"','\"\"']}}");
                picture("aussen", x - 15, y + 8, z - 7, x + 3, y + 2, z + 6);
                picture("lager", x + 9, y + 1.8, z + 10.8, x + 13, y + 1.8, z + 4);
                picture("maschinen", x + 5.6, y + 2.6, z + 7.6, x + 2.6, y + 1.5, z + 11.5);
                picture("feld-vorher", x - 4.5, y + 4, z + 1, x - 8.5, y + 1, z + 6.5);
                menu("menu-heimkehren", "heimkehr");
            }
            var house = get(() -> blocks(a, b));
            String[][] orders = {{"minecraft:chest", "2"}, {"minecraft:iron_pickaxe", "2"}, {"mekanism:enriched_redstone", "8"}, {"minecraft:bread", "3"}, {"minecraft:copper_block", "1"}};
            if (walks) orders = java.util.Collections.nCopies(6, orders[0]).toArray(String[][]::new);
            for (String[] want : orders) {
                String id = want[0], name = id.replaceAll(".*:", "");
                if (id.startsWith("mekanism") && !net.neoforged.fml.ModList.get().isLoaded("mekanism")) continue;
                if (name.equals("copper_block")) cmd("fill " + (x - 20) + " " + (y - 1) + " " + (z + 4) + " " + (x - 17) + " " + (y + 1) + " " + (z + 7) + " copper_ore");
                cmd("tp @p " + (x - 6.5) + " " + (y + 1) + " " + (z + 2.5));
                sleep(40);
                if (walks) {
                    cmd("clear @p " + id);
                    // Two blocks high with walls on the other sides: the only way goes down onto the soil.
                    cmd("fill " + (x - 11) + " " + (y + 1) + " " + (z + 2) + " " + (x - 7) + " " + (y + 6) + " " + (z + 3) + " stone");
                    cmd("fill " + (x - 10) + " " + (y + 3) + " " + (z + 3) + " " + (x - 8) + " " + (y + 6) + " " + (z + 3) + " air");
                    cmd("tp @p " + (x - 8.5) + " " + (y + 3) + " " + (z + 3.5));
                }
                sleep(10);
                int had = count(id);
                if (!terminal && name.equals("bread")) {
                    order(id, Integer.parseInt(want[1]), 0);
                    menu("menu-beschaffen", "beschaffen");
                }
                long since = System.currentTimeMillis();
                boolean started = order(id, Integer.parseInt(want[1]), 2);
                boolean over = false;
                for (int i = 0; i < 8400 && !over; i++) {
                    sleep(1);
                    watch(o);
                    over = !get(() -> Modules.PROCURE.running());
                }
                if (!over) press();
                sleep(20);
                if (!terminal && name.equals("bread")) picture("feld-nachher", x - 4.5, y + 4, z + 1, x - 8.5, y + 1, z + 6.5);
                var now = get(() -> blocks(a, b));
                List<String> changed = now.keySet().stream().filter(at -> now.get(at) != house.get(at)).map(at -> at.subtract(a).toShortString() + " " + now.get(at)).toList();
                check(kind + ": " + want[1] + " " + name, started && over && bed(o).startsWith("30 soil, 30") && count(id) - had >= Integer.parseInt(want[1]) && changed.isEmpty() && (name.equals("chest") || name.equals("copper_block") ? tidy("wheat_seeds", "cobblestone") : tidy()), started + " " + over + " in " + (System.currentTimeMillis() - since) / 1000 + " s, has " + (count(id) - had) + ", changed " + changed + ", around " + around() + ", at " + get(() -> p().blockPosition().subtract(a).toShortString()) + ", " + notice() + ", field " + bed(o));
            }
            if (walks) {
                String kept = bed(o);
                // The same fall with nothing at work has to break it, or the ways above prove nothing.
                cmd("tp @p " + (x - 8.5) + " " + (y + 3) + " " + (z + 6.5));
                sleep(60);
                check("the soil holds under Kyrox and only there", kept.startsWith("30 soil, 30") && bed(o).startsWith("29 soil"), kept + " / " + bed(o));
                break;
            }
            if (!terminal && net.neoforged.fml.ModList.get().isLoaded("mekanism")) outage(o);
            // The way home of AFK mining with everything full.
            cmd("clear @p copper_block");
            int before = terminal ? looked(box, "minecraft:raw_iron") : stored(a, b, "minecraft:raw_iron"), carried = count("raw_iron");
            cmd("tp @p " + (x - 14.5) + " " + ground(x - 15, z + 6) + " " + (z + 6.5));
            sleep(20);
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:copper_ore")));
            cmd("fill " + (x - 20) + " " + (y - 1) + " " + (z + 4) + " " + (x - 17) + " " + (y + 1) + " " + (z + 7) + " copper_ore");
            sleep(10);
            int given = 0;
            turn("afkmining", true);
            sleep(60);
            for (int i = 0; i < 34; i++) cmd("give @p raw_iron 64");
            sleep(10);
            given = count("raw_iron") - carried;
            boolean left = until(() -> Modules.HOME.running(), 60);
            boolean back = false;
            for (int i = 0; i < 36 && !back; i++) {
                back = until(() -> !Modules.HOME.running(), 5);
            }
            sleep(20);
            String end = parked();
            turn("afkmining", false);
            sleep(20);
            int after = stored(a, b, "minecraft:raw_iron");
            var now = get(() -> blocks(a, b));
            List<String> changed = now.keySet().stream().filter(at -> now.get(at) != house.get(at)).map(at -> at.subtract(a).toShortString() + " " + now.get(at)).toList();
            // Disks are no container of the block: what the terminal shows.
            if (terminal) after = looked(box, "minecraft:raw_iron");
            check(kind + ": goes home full and stores all", left && back && end.equals("null") && count("raw_iron") == 0 && changed.isEmpty() && (after < 0 || after == before + carried + given), left + " " + back + ", raw iron stored " + before + " -> " + after + ", given " + given + ", carried before " + carried + " after " + count("raw_iron") + ", changed " + changed + ", end " + end + ", " + notice());
        }
        turn("heimkehr", false);
        for (String s : List.of("ecke1", "ecke2", "start", "lager1", "lager2", "feld1", "feld2")) set("heimkehr", s, "");
        cmd("gamerule randomTickSpeed 3");
        on(() -> MC().setScreen(null));
    }

    /** A team of somebody else, as a server knows it. */
    private static String neighbour() throws Exception {
        for (int i = 0; i < 2; i++) {
            String name = get(() -> {
                try {
                    Object api = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI").getMethod("api").invoke(null);
                    Object manager = Class.forName("dev.ftb.mods.ftbteams.api.FTBTeamsAPI$API").getMethod("getClientManager").invoke(api);
                    for (Object team : (java.util.Collection<?>) Class.forName("dev.ftb.mods.ftbteams.api.client.ClientTeamManager").getMethod("getTeams").invoke(manager)) {
                        String n = (String) Class.forName("dev.ftb.mods.ftbteams.api.Team").getMethod("getShortName").invoke(team);
                        if (n.startsWith("Nachbar")) return n;
                    }
                    return "";
                } catch (ReflectiveOperationException x) {
                    throw new IllegalStateException(x);
                }
            });
            if (!name.isEmpty()) return name;
            cmd("ftbteams server create Nachbar");
            sleep(60);
        }
        return "";
    }

    /** The land of somebody else beside the own base: ore there, then the chests there, then the start point there. */
    private void foreign() throws Exception {
        if (!net.neoforged.fml.ModList.get().isLoaded("ftbchunks")) return;
        for (String c : List.of("gamerule doMobSpawning false", "gamerule doDaylightCycle false", "gamerule keepInventory true", "clear @p", "effect give @p resistance 5 4 true")) cmd(c);
        cmd("gamemode creative @p");
        sleep(60);
        BlockPos o = land(40, 14);
        int x = o.getX() >> 4 << 4, y = o.getY(), z = o.getZ() >> 4 << 4;
        cmd("tp @p " + (x + 24) + " " + (y + 3) + " " + (z + 8));
        sleep(60);
        cmd("fill " + x + " " + (y - 3) + " " + z + " " + (x + 47) + " " + (y - 1) + " " + (z + 15) + " stone");
        cmd("fill " + x + " " + y + " " + z + " " + (x + 47) + " " + y + " " + (z + 15) + " stone");
        cmd("fill " + x + " " + (y + 1) + " " + z + " " + (x + 47) + " " + (y + 8) + " " + (z + 15) + " air");
        String team = neighbour();
        cmd("ftbchunks unclaim");
        sleep(10);
        cmd("ftbchunks admin claim_as " + team + " 0");
        cmd("tp @p " + (x + 8) + " " + (y + 1) + " " + (z + 8));
        sleep(20);
        cmd("ftbchunks claim");
        // Without a refusal the rest would prove nothing.
        BlockPos probe = new BlockPos(x + 17, y + 1, z + 8);
        cmd("setblock " + probe.getX() + " " + probe.getY() + " " + probe.getZ() + " dirt");
        cmd("gamemode survival @p");
        cmd("tp @p " + (x + 15.3) + " " + (y + 1) + " " + (z + 8.5));
        sleep(40);
        face(probe);
        for (int i = 0; i < 40; i++) {
            on(() -> MC().gameMode.continueDestroyBlock(probe, net.minecraft.core.Direction.WEST));
            sleep(1);
        }
        sleep(40);
        check("the server keeps the land of " + team, get(() -> MC().level.getBlockState(probe).is(net.minecraft.world.level.block.Blocks.DIRT)) && count("dirt") == 0, count("dirt"));
        cmd("setblock " + probe.getX() + " " + probe.getY() + " " + probe.getZ() + " air");
        for (String kind : List.of("ore", "chests", "bench")) {
            cmd("clear @p");
            on(() -> { Modules.keep("bestand", new com.sxwxbxr.kyrox.core.Stock().save()); Modules.keep("lager", new com.sxwxbxr.kyrox.core.Stock().save()); Modules.HOME.moved(); Modules.PROCURE.moved(); });
            int room = kind.equals("chests") ? x + 26 : x + 5, start = kind.equals("bench") ? x + 20 : x + 12;
            BlockPos box = new BlockPos(room, y + 1, z + 3);
            cmd("fill " + (x + 1) + " " + (y + 1) + " " + z + " " + (x + 47) + " " + (y + 3) + " " + (z + 15) + " air");
            cmd("setblock " + room + " " + (y + 1) + " " + (z + 3) + " chest[facing=south]{Items:[{Slot:0b,id:\"minecraft:oak_log\",count:40},{Slot:1b,id:\"minecraft:raw_copper\",count:2}]}");
            String at = " " + get(() -> MC().level.dimension().location().getPath());
            set("heimkehr", "ecke1", (room - 2) + " " + (y - 1) + " " + (z + 1) + at);
            set("heimkehr", "ecke2", (room + 3) + " " + (y + 4) + " " + (z + 6) + at);
            set("heimkehr", "lager1", (room - 1) + " " + (y + 1) + " " + (z + 2) + at);
            set("heimkehr", "lager2", (room + 2) + " " + (y + 1) + " " + (z + 5) + at);
            set("heimkehr", "start", start + " " + (y + 1) + " " + (z + 10) + at);
            turn("heimkehr", true);
            equip(true);
            // What was seen there before the land was taken.
            on(() -> { var s = new com.sxwxbxr.kyrox.core.Stock(); s.put(box.getX() + " " + box.getY() + " " + box.getZ() + at, Map.of("minecraft:oak_log", 40, "minecraft:raw_copper", 2)); Modules.keep("lager", s.save()); Modules.keep("bestand", s.save()); Modules.HOME.moved(); Modules.PROCURE.moved(); });
            BlockPos near = new BlockPos(x + 18, y + 1, z + 6), far = new BlockPos(x + 40, y + 1, z + 6);
            if (kind.equals("ore")) for (BlockPos ore : List.of(near, far)) cmd("fill " + ore.getX() + " " + ore.getY() + " " + ore.getZ() + " " + (ore.getX() + 2) + " " + (ore.getY() + 1) + " " + (ore.getZ() + 2) + " emerald_ore");
            cmd("tp @p " + (x + 12.5) + " " + (y + 1) + " " + (z + 12.5));
            sleep(60);
            var land = get(() -> blocks(new BlockPos(x + 16, y - 3, z), new BlockPos(x + 31, y + 6, z + 15)));
            String id = kind.equals("ore") ? "minecraft:emerald_block" : "minecraft:chest";
            int had = count(id);
            long since = System.currentTimeMillis();
            boolean started = order(id, 1, 2);
            if (kind.equals("ore")) {
                until(() -> BaseGuard.leftOut() || !Modules.PROCURE.running(), 120);
                check("foreign land steers the way but leaves the hand free", get(() -> BaseGuard.avoided(near.getX(), near.getY(), near.getZ()) && !BaseGuard.refusesDigging(near)), "");
            }
            boolean over = until(() -> !Modules.PROCURE.running(), 300);
            long took = (System.currentTimeMillis() - since) / 1000;
            String end = notice();
            if (!over) press();
            sleep(40);
            var now = get(() -> blocks(new BlockPos(x + 16, y - 3, z), new BlockPos(x + 31, y + 6, z + 15)));
            List<String> changed = now.keySet().stream().filter(b -> now.get(b) != land.get(b)).map(b -> b.toShortString() + " " + now.get(b)).toList();
            check("foreign land, " + kind, started && over && changed.isEmpty() && (kind.equals("ore") ? count(id) - had == 1 : end.contains("claimed land")), started + " " + over + " in " + took + " s, has " + (count(id) - had) + ", changed " + changed + ", around " + around() + ", " + end);
        }
        turn("heimkehr", false);
        for (String m : List.of("ecke1", "ecke2", "start", "lager1", "lager2")) set("heimkehr", m, "");
        on(() -> MC().setScreen(null));
    }

    /** Stands before it, opens it and moves everything carried into it. @return whether all went in */
    private static boolean into(BlockPos at, int feet) throws Exception {
        return into(at, feet, -1.5, .5);
    }

    private static boolean into(BlockPos at, int feet, double dx, double dz) throws Exception {
        cmd("tp @p " + (at.getX() + dx) + " " + feet + " " + (at.getZ() + dz));
        sleep(30);
        face(at);
        on(() -> MC().gameMode.useItemOn(p(), net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(at), net.minecraft.core.Direction.WEST, at, false)));
        if (!until(() -> p().containerMenu != p().inventoryMenu, 10)) return false;
        sleep(40);
        on(() -> {
            var menu = p().containerMenu;
            for (var s : List.copyOf(menu.slots)) if (s.container == p().getInventory() && s.hasItem()) MC().gameMode.handleInventoryMouseClick(menu.containerId, s.index, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, p());
        });
        sleep(30);
        on(() -> p().closeContainer());
        sleep(10);
        return get(() -> p().getInventory().isEmpty());
    }

    /** Which sides give or take power, in the order front, left, right, back, top, bottom; a command leaves them all closed, a player's hand does not. */
    private static final String GIVES = "component_config:{config0:[I;0,0,0,0,4,0],eject0:1b}", TAKES = "component_config:{config0:[I;1,1,1,1,1,1],eject0:0b}";
    private static final long CHARGE = 256_000_000;

    /** A charged cube beside the controller. */
    private static void current(BlockPos at) {
        BlockPos c = at.west();
        cmd("setblock " + c.getX() + " " + c.getY() + " " + c.getZ() + " mekanism:ultimate_energy_cube[facing=north]{component_config:{config0:[I;4,4,4,4,4,4],eject0:1b},energy_containers:[{container:0b,stored:" + CHARGE + "L}]}");
    }

    private static void cube(BlockPos at) {
        cmd("setblock " + at.getX() + " " + at.getY() + " " + at.getZ() + " mekanism:ultimate_energy_cube[facing=north]{" + GIVES + ",energy_containers:[{container:0b,stored:" + CHARGE + "L}]}");
    }

    private static final String[] MACHINES = {"2 1 11 mekanism:enrichment_chamber[facing=north]", "3 1 11 mekanism:energized_smelter[facing=north]", "4 1 11 mekanism:metallurgic_infuser[facing=north]"};

    private static void machines(BlockPos o) {
        for (String m : MACHINES) {
            put(o, m.replaceAll(" [a-z].*", "") + " air");
            put(o, m + "{" + TAKES + "}");
        }
    }

    private static long energy(BlockPos at) {
        var server = MC().getSingleplayerServer();
        return server == null ? -1 : server.submit(() -> MachinePower.energy(server.overworld(), at)).join();
    }

    /** The machines without power, before the order and in the middle of it. */
    private void outage(BlockPos o) throws Exception {
        for (String fault : List.of("cable cut before", "cable cut midway", "cube empty")) {
            cmd("clear @p redstone");
            cmd("clear @p mekanism:enriched_redstone");
            put(o, "2 2 11 air");
            machines(o);
            boolean midway = fault.equals("cable cut midway");
            if (fault.equals("cube empty")) {
                put(o, "1 1 11 air");
                put(o, "1 1 11 mekanism:ultimate_energy_cube[facing=north]{" + GIVES + "}");
            }
            if (!fault.equals("cable cut before")) put(o, "2 2 11 mekanism:basic_universal_cable");
            cmd("give @p redstone 40");
            cmd("tp @p " + (o.getX() - 6.5) + " " + (o.getY() + 1) + " " + (o.getZ() + 2.5));
            sleep(60);
            long since = System.currentTimeMillis();
            boolean started = order("mekanism:enriched_redstone", 40, 2);
            if (midway) {
                until(() -> MC().level.getBlockState(o.offset(2, 1, 11)).toString().contains("active=true"), 60);
                sleep(100);
                put(o, "2 2 11 air");
            }
            boolean over = until(() -> !Modules.PROCURE.running(), 480);
            String end = notice();
            if (!over) press();
            sleep(20);
            int raw = count("redstone"), made = count("mekanism:enriched_redstone");
            check("no power for a machine, " + fault, started && over && raw + made == 40 && made < 40 && (!fault.equals("cable cut before") || made == 0) && end.contains("no power"), started + " " + over + " in " + (System.currentTimeMillis() - since) / 1000 + " s, redstone " + raw + " + enriched " + made + ", " + end);
        }
        put(o, "1 1 11 air");
        cube(o.offset(1, 1, 11));
        put(o, "2 2 11 mekanism:basic_universal_cable");
        machines(o);
    }

    /** Looks at a block, as a player who clicks on it does. */
    private static void face(BlockPos at) throws Exception {
        on(() -> Control.look(p(), net.minecraft.world.phys.Vec3.atCenterOf(at)));
        sleep(6);
    }

    /** Seen from a place without the own body and the screen texts. */
    private static void picture(String name, double x, double y, double z, double tx, double ty, double tz) throws Exception {
        String back = get(() -> p().getX() + " " + p().getY() + " " + p().getZ());
        cmd("gamemode spectator @p");
        cmd("tp @p " + x + " " + y + " " + z + " facing " + tx + " " + ty + " " + tz);
        on(() -> { MC().setScreen(null); MC().options.hideGui = true; size(1920, 1080); });
        sleep(80);
        shot("bild-" + name);
        on(() -> { MC().options.hideGui = false; size(1600, 900); });
        cmd("tp @p " + back);
        cmd("gamemode survival @p");
        sleep(10);
    }


    private static final BlockPos CONTROLLER = new BlockPos(8, -60, 4), DRIVE = new BlockPos(9, -60, 4), GRID = new BlockPos(15, -59, -1), CRAFTING = new BlockPos(15, -59, -3);

    /** A storage network of its own parts only: controller with power, disks in another room, cable through the wall, grid and crafting grid at eye height. */
    private void network(String... disks) throws Exception {
        cmd("fill 6 -61 -5 16 -56 5 stone_bricks hollow");
        door(6, -61, 0);
        cmd("fill 7 -60 2 15 -57 2 stone_bricks");
        cmd("setblock 12 -60 2 oak_door[half=lower,facing=south]");
        cmd("setblock 12 -59 2 oak_door[half=upper,facing=south]");
        cmd("setblock 8 -60 4 refinedstorage:controller");
        cmd("setblock 9 -60 4 refinedstorage:disk_drive");
        cmd("fill 9 -59 4 9 -57 4 refinedstorage:cable");
        cmd("fill 9 -57 1 9 -57 3 refinedstorage:cable");
        cmd("fill 9 -57 1 15 -57 1 refinedstorage:cable");
        cmd("fill 15 -57 -3 15 -57 1 refinedstorage:cable");
        cmd("fill 15 -58 -3 15 -58 1 refinedstorage:cable");
        cmd("setblock 15 -59 -1 refinedstorage:grid[direction=west]");
        cmd("setblock 15 -59 -3 refinedstorage:crafting_grid[direction=west]");
        current(CONTROLLER);
        cmd("clear @p");
        for (String d : disks) cmd("give @p refinedstorage:" + d);
        check("disks go into the drive", into(DRIVE, -60, .5, -.5), disks.length);
        sleep(20);
        String lit = get(() -> MC().level.getBlockState(CONTROLLER) + " " + MC().level.getBlockState(GRID));
        check("the network has power", lit.contains("energy_type=on") && lit.contains("active=true"), lit);
    }

    /** What the grid shows of an item, -1 when it does not open. */
    private int shows(String id) throws Exception {
        return looked(GRID, id);
    }

    private static int looked(BlockPos grid, String id) throws Exception {
        cmd("tp @p " + (grid.getX() - 1.5) + " " + (grid.getY() - (grid.equals(GRID) ? 1 : 2)) + " " + (grid.getZ() + .5));
        sleep(20);
        face(grid);
        on(() -> MC().gameMode.useItemOn(p(), net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(grid), net.minecraft.core.Direction.WEST, grid, false)));
        if (!until(() -> p().containerMenu != p().inventoryMenu, 10)) return -1;
        sleep(40);
        int n = get(() -> Stores.REFINED.read(p()).getOrDefault(id, 0));
        on(() -> p().closeContainer());
        sleep(10);
        return n;
    }

    /** Storage only on disks: found, more than a stack fetched, stored, ordered, and what happens when the network fails. */
    private void disks() throws Exception {
        if (!net.neoforged.fml.ModList.get().isLoaded("refinedstorage")) return;
        String[] marks = {"ecke1", "6 -61 -5 overworld", "ecke2", "16 -56 5 overworld", "start", "3 -60 0 overworld", "lager1", "10 -60 -4 overworld", "lager2", "14 -60 1 overworld"};
        plain(marks);
        network("1k_storage_disk", "1k_storage_disk", "4k_storage_disk");
        List<String> many = get(() -> net.minecraft.core.registries.BuiltInRegistries.ITEM.stream().filter(i -> i instanceof net.minecraft.world.item.BlockItem && i.getDefaultMaxStackSize() == 64)
                .map(i -> net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(i).toString()).filter(i -> i.matches("minecraft:.*(concrete|wool|terracotta|_dye|carpet)")).limit(60).toList());
        boolean in = true;
        for (int i = 0; i < many.size(); i += 30) {
            for (String id : many.subList(i, Math.min(many.size(), i + 30))) cmd("give @p " + id + " 5");
            in &= into(GRID, -60);
        }
        for (String g : List.of("oak_log 600", "raw_iron 300", "coal 300", "cobblestone 640", "redstone 200")) cmd("give @p " + g);
        in &= into(CRAFTING, -60);
        int logs = shows("minecraft:oak_log");
        check("items lie on the disks", in && logs == 600, in + ", oak logs " + logs + ", kinds " + many.size());
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
        shot("network");
        var house = get(SelfTest::house);
        // Only what was opened within the marks is known: once by the player.
        shows("minecraft:oak_log");
        boolean ran = ordered("minecraft:oak_planks", 400);
        check("fetches more than a stack from the disks", ran && count("oak_planks") == 400 && shows("minecraft:oak_log") == 500, ran + ", planks " + count("oak_planks") + ", logs left " + shows("minecraft:oak_log") + ", " + notice());
        // A terminal does not tell the client that it has a window; only blocks are carried, also in the hand.
        cmd("clear @p");
        cmd("give @p cobblestone " + 64 * 24);
        on(() -> p().getInventory().selected = 0);
        ran = ordered("minecraft:oak_planks", 8);
        check("opens a terminal with a block in the hand", ran && count("oak_planks") == 8 && house.equals(get(SelfTest::house)), ran + ", planks " + count("oak_planks") + ", " + notice());
        cmd("setblock 15 -59 -1 refinedstorage:cable");
        cmd("clear @p");
        ran = ordered("minecraft:iron_pickaxe", 2);
        check("a crafting grid alone is enough", ran && count("iron_pickaxe") == 2 && tidy(), ran + ", pickaxes " + count("iron_pickaxe") + ", " + notice());
        cmd("setblock 15 -59 -1 refinedstorage:grid[direction=west]");
        cmd("setblock 10 -60 4 refinedstorage:autocrafter[direction=east]" + (MC().getSingleplayerServer() == null ? PLANKS : ""));
        sleep(20);
        if (MC().getSingleplayerServer() != null) MC().getSingleplayerServer().submit(() -> {
            try { PatternSetup.planks(MC().getSingleplayerServer().overworld(), new BlockPos(10, -60, 4)); } catch (ReflectiveOperationException x) { throw new RuntimeException(x); }
        }).join();
        house = get(SelfTest::house);
        shows("minecraft:oak_log");
        cmd("clear @p");
        ran = ordered("minecraft:oak_planks", 100);
        boolean asked = get(() -> Modules.PROCURE.last() != null && Modules.PROCURE.last().steps().stream().anyMatch(v -> v.machine().equals("kyrox:network")));
        check("orders in a network with disks", ran && asked && count("oak_planks") == 100, ran + ", asked the network " + asked + ", planks " + count("oak_planks") + ", " + notice());
        stores(house, "with room", null);
        for (String fault : List.of("no power", "cable gone", "disks full")) {
            plain(marks);
            boolean full = fault.equals("disks full");
            network(full ? "1k_storage_disk" : "4k_storage_disk");
            for (String g : List.of("oak_log 100", "raw_iron 60", "coal 40", "cobblestone 64")) cmd("give @p " + g);
            if (full) cmd("give @p dirt 1100");
            into(GRID, -60);
            for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
            int there = shows("minecraft:raw_iron");
            cmd("clear @p");
            if (fault.equals("no power")) { cmd("fill 7 -60 4 8 -60 4 air"); cmd("setblock 8 -60 4 refinedstorage:controller"); }
            if (fault.equals("cable gone")) cmd("fill 12 -57 1 13 -57 1 air");
            sleep(40);
            house = get(SelfTest::house);
            if (!full) {
                long since = System.currentTimeMillis();
                ran = ordered("minecraft:iron_pickaxe", 2);
                check("an order ends and tells it: " + fault, ran && count("iron_pickaxe") == 0 && tidy() && notice().contains("check power and cables"), ran + " in " + (System.currentTimeMillis() - since) / 1000 + " s, known " + there + ", " + notice());
            }
            stores(house, fault, fault);
        }
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(() -> MC().setScreen(null));
    }

    /** What the network has made in a machine, and what comes into it from a mob farm. */
    private void patterns() throws Exception {
        var server = MC().getSingleplayerServer();
        if (server == null || !net.neoforged.fml.ModList.get().isLoaded("refinedstorage") || !net.neoforged.fml.ModList.get().isLoaded("mekanism")) return;
        // The chests of the farm are outside the chest room.
        String[] marks = {"ecke1", "6 -61 -5 overworld", "ecke2", "16 -56 5 overworld", "start", "3 -60 0 overworld", "lager1", "14 -60 -4 overworld", "lager2", "15 -60 1 overworld", "jagd1", "-20 -60 0 overworld", "jagd2", "-32 -60 12 overworld"};
        BlockPos cube = new BlockPos(11, -60, 3), smelter = new BlockPos(11, -60, 4), farm = new BlockPos(10, -57, -1);
        String power = "mekanism:ultimate_energy_cube[facing=north]{component_config:{config0:[I;4,4,4,4,4,4],eject0:1b},energy_containers:[{container:0b,stored:" + CHARGE + "L}]}";
        for (String kind : List.of("in a machine", "slowly", "without material", "importer", "external storage", "never")) {
            boolean farmed = kind.equals("importer") || kind.equals("external storage");
            plain(marks);
            network("4k_storage_disk");
            cmd("give @p " + (kind.equals("without material") ? "raw_iron 2" : "raw_iron 20"));
            cmd("give @p cobblestone 64");
            cmd("give @p oak_log 20");
            into(GRID, -60);
            if (farmed) {
                cmd("setblock 10 -57 -1 chest{Items:[{Slot:0b,id:\"minecraft:bone\",count:20},{Slot:1b,id:\"minecraft:rotten_flesh\",count:30}]}");
                cmd("setblock 10 -57 0 refinedstorage:" + (kind.equals("importer") ? "importer" : "external_storage") + "[direction=north]");
            } else {
                cmd("fill 10 -59 4 12 -59 4 refinedstorage:cable");
                cmd("setblock 10 -60 4 refinedstorage:autocrafter[direction=east]");
                // Seen from the front, to the north: in from the west, out to the east.
                cmd("setblock 11 -60 4 mekanism:energized_smelter[facing=north]{component_config:{config0:[I;1,1,1,1,1,1],eject0:0b,config3:[I;0,4,1,0,0,0],eject3:0b}}");
                cmd("setblock 12 -60 4 refinedstorage:importer[direction=west]");
                if (kind.equals("in a machine")) cmd("setblock 11 -60 3 " + power);
                sleep(20);
                server.submit(() -> {
                    try { PatternSetup.process(server.overworld(), new BlockPos(10, -60, 4), "minecraft:raw_iron", "minecraft:iron_ingot", 1); } catch (ReflectiveOperationException x) { throw new RuntimeException(x); }
                }).join();
            }
            for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
            turn("heimkehr", true);
            sleep(100);
            int bones = shows("minecraft:bone");
            cmd("clear @p");
            cmd("tp @p 1.5 -60 6.5");
            sleep(20);
            long since = System.currentTimeMillis();
            if (farmed) {
                boolean began = order("minecraft:bone_block", 1, 2), hunted = false;
                var plan = get(() -> Modules.PROCURE.last());
                for (int i = 0; i < 120 && get(() -> Modules.PROCURE.running()); i++) {
                    hunted |= get(() -> Modules.AFK_MINING.enabled.value);
                    sleep(20);
                }
                check("takes the drops of a farm from the network, " + kind, began && !hunted && count("minecraft:bone_block") == 1, began + ", hunted " + hunted + ", bones shown " + bones + ", " + plan + ", " + notice());
                check("and leaves the rest there", shows("minecraft:bone") == 17, shows("minecraft:bone"));
                continue;
            }
            boolean began = order("minecraft:bucket", 1, 2);
            boolean asked = get(() -> Modules.PROCURE.last().steps().stream().anyMatch(v -> v.machine().equals("kyrox:network")));
            if (kind.equals("slowly")) {
                sleep(1700);
                check("waits for a machine that needs its time", get(() -> Modules.PROCURE.running()), notice());
                cmd("setblock 11 -60 3 " + power);
            }
            for (int i = 0; i < 480 && get(() -> Modules.PROCURE.running()); i++) sleep(20);
            long took = (System.currentTimeMillis() - since) / 1000;
            String text = notice();
            int left = shows("minecraft:raw_iron"), made = shows("minecraft:iron_ingot");
            String state = began + ", asked " + asked + ", " + took + " s, buckets " + count("minecraft:bucket") + ", raw iron " + left + ", ingots " + made + ", " + text;
            if (kind.equals("without material")) check("ends at once when the network lacks material", began && asked && took < 50 && count("minecraft:bucket") == 0 && left == 2 && text.contains("ingredients are missing"), state);
            else if (kind.equals("never")) {
                check("gives up on a machine that never works", began && asked && count("minecraft:bucket") == 0 && took > 280, state);
                cmd("tp @p 1.5 -60 6.5");
                sleep(20);
                boolean twice = order("minecraft:bucket", 1, 1);
                check("and does not order it twice", text.contains("still be open") && !twice && told("already ordered").contains("already ordered"), twice + ", " + notice());
                var kept = get(() -> { Modules.PROCURE.moved(); return Modules.kept("bestellt"); });
                sleep(60);
                twice = order("minecraft:bucket", 1, 1);
                check("nor after coming back into the world", !twice && told("already ordered").contains("already ordered"), twice + ", " + kept + ", " + notice());
            } else check("goes on with what the network has made, " + kind, get(() -> Modules.kept("bestellt").isEmpty()) && began && asked && count("minecraft:bucket") == 1 && left == 17 && made == 0, state);
        }
        plain(marks);
    }

    private boolean ordered(String id, int n) throws Exception {
        cmd("tp @p 1.5 -60 6.5");
        sleep(20);
        boolean started = order(id, n, 2), over = false;
        for (int i = 0; i < 240 && !over; i++) {
            sleep(20);
            over = !get(() -> Modules.PROCURE.running());
        }
        if (!over) press();
        sleep(20);
        return started && over;
    }

    /** AFK mining comes home with a full bag. @param fault null when all of it has to go in */
    private void stores(Map<BlockPos, net.minecraft.world.level.block.Block> house, String name, String fault) throws Exception {
        cmd("clear @p");
        equip(true);
        cmd("fill 0 -60 -9 3 -58 -7 diamond_ore");
        cmd("tp @p 1.5 -60 6.5");
        set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
        sleep(20);
        turn("heimkehr", true);
        turn("afkmining", true);
        sleep(60);
        cmd("give @p emerald 2112");
        sleep(10);
        int given = count("emerald");
        boolean left = until(() -> Modules.HOME.running(), 60), back = until(() -> !Modules.HOME.running(), 180);
        String end = parked();
        // It may start again at once, but not come back again and again with the same.
        int trips = 0;
        for (int i = 0; fault != null && i < 60; i++) {
            sleep(20);
            if (get(() -> Modules.HOME.running())) {
                trips++;
                until(() -> !Modules.HOME.running(), 60);
            }
        }
        end += " then " + parked();
        turn("afkmining", false);
        turn("heimkehr", false);
        sleep(10);
        int kept = count("emerald"), inside = fault != null && !fault.equals("disks full") ? 0 : shows("minecraft:emerald");
        var now = get(SelfTest::house);
        List<String> changed = now.keySet().stream().filter(at -> now.get(at) != house.get(at)).map(at -> at.toShortString() + " " + house.get(at) + " -> " + now.get(at)).toList();
        boolean whole = changed.isEmpty();
        String state = left + " " + back + ", given " + given + ", carried " + kept + ", stored " + inside + ", further ways " + trips + ", changed " + changed + ", end " + end + ", " + notice();
        check("stores on the disks: " + name, left && back && whole && (fault == null ? kept == 0 && inside == given : kept + inside == given && trips == 0 && !end.endsWith("null")), state);
        cmd("fill 0 -60 -9 3 -58 -7 air");
    }

    /** What the first click on an order tells, nothing may start. */
    private String said(String id, int n) throws Exception {
        cmd("give @p oak_log 20");
        sleep(10);
        boolean ran = order(id, n, 2);
        String told = get(() -> String.valueOf(Modules.HOME.incomplete())) + " | " + notice();
        if (ran) press();
        on(() -> MC().setScreen(null));
        cmd("clear @p oak_log");
        return told;
    }

    private static int ground(int x, int z) throws Exception {
        return get(() -> MC().level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x, z));
    }

    private static void door(int x, int y, int z) {
        cmd("setblock " + x + " " + (y + 1) + " " + z + " oak_door[half=lower,facing=east]");
        cmd("setblock " + x + " " + (y + 2) + " " + z + " oak_door[half=upper,facing=east]");
    }

    /** @param what offset and block, "x y z block" */
    private static void put(BlockPos o, String what) {
        String[] n = what.split(" ", 4);
        cmd("setblock " + (o.getX() + Integer.parseInt(n[0])) + " " + (o.getY() + Integer.parseInt(n[1])) + " " + (o.getZ() + Integer.parseInt(n[2])) + " " + n[3]);
    }

    private static void power(BlockPos at) {
        var server = MC().getSingleplayerServer();
        if (!net.neoforged.fml.ModList.get().isLoaded("mekanism")) return;
        if (server == null) cmd("data merge block " + at.getX() + " " + at.getY() + " " + at.getZ() + " {energy_containers:[{container:0b,stored:20000L}]}");
        else server.submit(() -> MachinePower.fill(server.overworld(), at)).join();
    }

    /** Nothing carried, marked or known. */
    private void plain(String[] marks) throws Exception {
        reset();
        cmd("clear @p");
        cmd("gamerule doMobSpawning false");
        cmd("kill @e[type=!player]");
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(() -> { Modules.keep("bestand", new com.sxwxbxr.kyrox.core.Stock().save()); Modules.keep("lager", new com.sxwxbxr.kyrox.core.Stock().save()); Modules.keep("bestellt", new java.util.Properties()); Modules.HOME.moved(); Modules.PROCURE.moved(); });
        sleep(10);
    }

    /** A small house with one chest, marked, and what is in the chest known. */
    private static void base(String[] marks, Map<String, Integer> stock) throws Exception {
        cmd("fill 6 -61 -5 16 -56 5 stone_bricks hollow");
        cmd("setblock 6 -60 0 oak_door[half=lower,facing=east]");
        cmd("setblock 6 -59 0 oak_door[half=upper,facing=east]");
        StringBuilder items = new StringBuilder();
        for (var e : stock.entrySet()) items.append(items.isEmpty() ? "" : ",").append("{Slot:").append(items.toString().split("Slot").length - 1).append("b,id:\"").append(e.getKey()).append("\",count:").append(e.getValue()).append('}');
        cmd("setblock 14 -60 -2 chest[facing=west]{Items:[" + items + "]}");
        sleep(20);
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
        on(() -> {
            var chests = new com.sxwxbxr.kyrox.core.Stock();
            chests.put("14 -60 -2 overworld", stock);
            Modules.keep("lager", chests.save());
            Modules.HOME.moved();
            Modules.PROCURE.moved();
        });
    }

    /** Items made by machines in the base, and one machine without power. */
    private void machines() throws Exception {
        var server = MC().getSingleplayerServer();
        if (server == null && SERVER == null || !net.neoforged.fml.ModList.get().isLoaded("mekanism")) return;
        String[] marks = {"ecke1", "6 -61 -5 overworld", "ecke2", "16 -56 5 overworld", "start", "3 -60 0 overworld", "lager1", "12 -60 -4 overworld", "lager2", "14 -58 -1 overworld"};
        reset();
        cmd("clear @p");
        cmd("gamerule doMobSpawning false");
        cmd("fill 6 -61 -5 16 -56 5 stone_bricks hollow");
        cmd("setblock 6 -60 0 oak_door[half=lower,facing=east]");
        cmd("setblock 6 -59 0 oak_door[half=upper,facing=east]");
        cmd("setblock 14 -60 -2 chest[facing=west]{Items:[{Slot:0b,id:\"minecraft:redstone\",count:64},{Slot:1b,id:\"minecraft:raw_iron\",count:64},{Slot:2b,id:\"minecraft:gold_ingot\",count:64},{Slot:3b,id:\"minecraft:copper_ingot\",count:64}]}");
        cmd("setblock 9 -60 4 mekanism:enrichment_chamber");
        cmd("setblock 11 -60 4 mekanism:crusher");
        cmd("setblock 13 -60 4 mekanism:energized_smelter");
        cmd("setblock 15 -60 4 mekanism:metallurgic_infuser");
        cmd("tp @p 1.5 -60 6.5");
        sleep(20);
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
        on(() -> {
            var chests = new com.sxwxbxr.kyrox.core.Stock();
            chests.put("14 -60 -2 overworld", Map.of("minecraft:redstone", 64, "minecraft:raw_iron", 64, "minecraft:gold_ingot", 64, "minecraft:copper_ingot", 64));
            Modules.keep("lager", chests.save());
            Modules.keep("bestand", new com.sxwxbxr.kyrox.core.Stock().save());
            Modules.HOME.moved();
            Modules.PROCURE.moved();
        });
        // ATM10 lets every crusher make the dust of All The Ores.
        String dust = net.neoforged.fml.ModList.get().isLoaded("alltheores") ? "alltheores:gold_dust" : "mekanism:dust_gold";
        String[][] all = {{"mekanism:enriched_redstone", "redstone"}, {dust, "gold_ingot"}, {"mekanism:alloy_infused", "copper_ingot"}, {"mekanism:alloy_infused", "full"}, {"minecraft:iron_ingot", "raw_iron"}, {"mekanism:enriched_redstone", null}};
        // Neither a block in the hand nor what works on a machine may change it or keep it from opening.
        String[] hands = {"mekanism:configurator", "mekanism:upgrade_speed", "mekanism:basic_tier_installer", "mekanism:basic_tier_installer", "mekanism:basic_tier_installer", "minecraft:cobblestone"};
        for (int k = 0; k < all.length; k++) {
            String[] one = all[k];
            String hand = hands[k];
            boolean tank = "full".equals(one[1]);
            if (tank && server == null) continue;
            cmd("clear @p");
            cmd("item replace entity @p hotbar.0 with " + hand);
            if (tank) {
                cmd("give @p mekanism:enriched_redstone 2");
                server.submit(() -> MachinePower.infuse(server.overworld(), new BlockPos(15, -60, 4))).join();
            }
            on(() -> p().getInventory().selected = 0);
            boolean power = one[1] != null;
            var house = get(SelfTest::house);
            boolean started = order(one[0], 6, 2);
            boolean finished = false;
            long since = System.currentTimeMillis();
            for (int i = 0; i < 240 && !finished; i++) {
                if (power) charge();
                sleep(20);
                finished = !get(() -> Modules.PROCURE.running());
            }
            var now = get(SelfTest::house);
            boolean whole = now.keySet().stream().allMatch(at -> now.get(at) == house.get(at));
            String state = started + " " + finished + ", made " + count(one[0]) + ", redstone " + count("redstone") + ", furnace " + count("furnace") + ", " + hand + " " + count(hand) + ", base whole " + whole + ", at " + get(() -> p().blockPosition().toShortString());
            whole &= count(hand) == 1;
            if (tank) check("what a full infuser does not take comes back", count("mekanism:enriched_redstone") == 2, "" + count("mekanism:enriched_redstone"));
            if (power) check("makes six by machine: " + one[0], started && finished && whole && count(one[0]) == 6 && count("furnace") == 0, state);
            else check("takes the material back from a machine without power", started && finished && whole && System.currentTimeMillis() - since > 60000 && count(one[0]) + count("redstone") == 6, state);
            // What is left of the power is gone with a new block.
            if (one[0].equals("minecraft:iron_ingot")) cmd("setblock 9 -60 4 air");
            if (one[0].equals("minecraft:iron_ingot")) cmd("setblock 9 -60 4 mekanism:enrichment_chamber");
        }
        infusers();
        for (String kind : List.of("full", "dead", "foreign", "window", "refuses")) jammed(kind);
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(() -> MC().setScreen(null));
    }

    /** Shows the miniature in a rectangle and looks after the state of OpenGL around every draw. */
    private static final class MiniatureScreen extends net.minecraft.client.gui.screens.Screen {
        final Miniature mini = new Miniature();
        Zone zone;
        List<Miniature.Mark> marks = List.of();
        BlockPos c1, c2, exit;
        double mx, my;
        String wrong = "";
        int draws;
        long nanos;

        MiniatureScreen() {
            super(net.minecraft.network.chat.Component.literal("miniature"));
        }

        @Override public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int x, int y, float t) {}

        private static String state() {
            var gl = new StringBuilder();
            for (int i : new int[] {0x8CA6, 0x8CAA, 0x0B74}) gl.append(org.lwjgl.opengl.GL11.glGetInteger(i)).append(' ');
            int[] v = new int[4];
            org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_VIEWPORT, v);
            gl.append(java.util.Arrays.toString(v));
            for (int i : new int[] {0x0B71, 0x0BE2, 0x0B44, 0x0C11, 0x0B72}) gl.append(' ').append(org.lwjgl.opengl.GL11.glGetBoolean(i));
            var s = com.mojang.blaze3d.systems.RenderSystem.class;
            return gl.append(' ').append(java.util.Arrays.toString(com.mojang.blaze3d.systems.RenderSystem.getShaderColor())).append(' ')
                    .append(com.mojang.blaze3d.systems.RenderSystem.getShaderFogStart()).append(' ').append(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix())
                    .append(com.mojang.blaze3d.systems.RenderSystem.getProjectionMatrix()).toString();
        }

        @Override public void render(net.minecraft.client.gui.GuiGraphics g, int x, int y, float t) {
            Ui ui = new Ui(g, 0.016f);
            ui.fill(0, 0, ui.width, ui.height, Ui.BG);
            int left = 60, top = 40, w = ui.width - 120, h = ui.height - 80;
            ui.border(left - 1, top - 1, w + 2, h + 2, Ui.BORDER_STRONG);
            g.flush();
            while (org.lwjgl.opengl.GL11.glGetError() != 0) {}
            String before = state();
            org.lwjgl.opengl.GL11.glFinish();
            long since = System.nanoTime();
            mini.show(zone, marks, c1, c2, exit);
            mini.draw(ui, left, top, w, h, mx, my);
            org.lwjgl.opengl.GL11.glFinish();
            nanos += System.nanoTime() - since;
            draws++;
            int error = org.lwjgl.opengl.GL11.glGetError();
            String after = state();
            if (error != 0) wrong = "GL error " + error;
            else if (!before.equals(after)) wrong = "state " + before + " -> " + after;
            ui.end();
        }
    }

    private static int[] live() {
        return get(() -> {
            int buffers = 0, frames = 0;
            for (int i = 1; i < 100_000; i++) {
                if (org.lwjgl.opengl.GL15.glIsBuffer(i)) buffers++;
                if (org.lwjgl.opengl.GL30.glIsFramebuffer(i)) frames++;
            }
            return new int[] {buffers, frames};
        });
    }

    private void built(MiniatureScreen s) throws InterruptedException {
        sleep(3);
        until(() -> !s.mini.building(), 120);
        sleep(10);
    }

    private double frame(MiniatureScreen s) throws InterruptedException {
        on(() -> { s.draws = 0; s.nanos = 0; });
        sleep(20);
        return get(() -> s.nanos / 1e6 / Math.max(1, s.draws));
    }

    /** Every cable, pipe and conduit of the pack in the miniature: which ones show only as an outline, and how it looks beside the game. */
    private void cables() throws Exception {
        List<String> ids = get(() -> net.minecraft.core.registries.BuiltInRegistries.BLOCK.keySet().stream()
                .filter(k -> !k.getNamespace().equals("minecraft") && k.getPath().matches(".*(cable|pipe|conduit|transporter|tube|conductor).*")).map(Object::toString).sorted().limit(200).toList());
        List<String> put = new java.util.ArrayList<>(ids);
        put.remove("ae2:cable_bus");
        if (ids.contains("ae2:cable_bus")) for (String kind : List.of("glass", "covered", "smart", "covered_dense", "smart_dense")) put.add("ae2:cable_bus{cable:{id:\"ae2:fluix_" + kind + "_cable\"}}");
        LOG.info("SELFTEST cables of {} kinds: {}", put.size(), put);
        cmd("gamemode spectator @p");
        cmd("fill -24 -60 -24 24 -50 24 air");
        for (int i = 0; i < put.size(); i++) {
            int x = -20 + i % 10 * 4, z = -20 + i / 10 * 2;
            for (int k = 0; k < 3; k++) cmd("setblock " + (x + k) + " -60 " + z + " " + put.get(i));
        }
        sleep(60);
        int stand = get(() -> (int) BlockPos.betweenClosedStream(-20, -60, -20, 24, -60, 24).filter(at -> !MC().level.getBlockState(at).isAir()).count());
        cmd("tp @p -24 -44 24 -135 45");
        on(() -> MC().options.hideGui = true);
        sleep(40);
        shot("cables-game");
        on(() -> MC().options.hideGui = false);
        MiniatureScreen s = new MiniatureScreen();
        s.zone = new Zone(-21, -61, -21, 21, -57, 21, "overworld");
        s.marks = List.of();
        on(() -> MC().setScreen(s));
        built(s);
        LOG.info("SELFTEST cables outline only: {}", get(() -> s.mini.simplified().toString()));
        LOG.info("SELFTEST cables frame: {} ms", frame(s));
        on(() -> s.mini.xray = false);
        shot("cables-mini");
        on(() -> { s.mini.turn(0, 20); s.mini.zoom(6); });
        shot("cables-mini-near");
        check("every cable of the pack stands and shows", stand > 0 && get(() -> s.wrong).isEmpty() && !get(() -> s.mini.building()), stand + " blocks, " + get(() -> s.wrong));
        on(() -> { MC().setScreen(null); s.mini.close(); });
        cmd("fill -24 -60 -24 24 -50 24 air");
        cmd("gamemode survival @p");
    }

    /** Takes the single pictures of the README as well. */
    private boolean film;

    private void frame(MiniatureScreen s, String name, int i, Runnable before) throws Exception {
        on(before);
        int drawn = get(() -> s.draws);
        while (get(() -> s.draws) < drawn + 2) Thread.sleep(5);
        on(() -> Screenshot.grab(MC().gameDirectory, String.format("film-%s-%03d.png", name, i), MC().getMainRenderTarget(), c -> {}));
    }

    private void film(MiniatureScreen s) throws Exception {
        var yaw = Miniature.class.getDeclaredField("yaw");
        yaw.setAccessible(true);
        float from = get(() -> { try { return (Float) yaw.get(s.mini); } catch (IllegalAccessException e) { throw new IllegalStateException(e); } });
        for (int i = 0; i < 120; i++) {
            float at = from + i * 3;
            boolean through = i >= 60;
            frame(s, "turn", i, () -> {
                s.mini.xray = through;
                try { yaw.set(s.mini, at); } catch (IllegalAccessException e) { throw new IllegalStateException(e); }
            });
        }
        int i = 0;
        for (int floor : new int[] {-61, -60, -59, -58, -57, -56, -55, -54, -52, -50, -48}) {
            on(() -> { s.mini.xray = false; s.mini.reset(); s.mini.floor(floor); });
            sleep(15);
            frame(s, "floor", i++, () -> {});
        }
        on(() -> s.mini.floor(null));
        sleep(15);
        frame(s, "floor", i, () -> {});
        sleep(60);
        on(() -> { s.mini.xray = true; s.mini.reset(); });
    }

    private void miniature() throws Exception {
        if (!net.neoforged.fml.ModList.get().isLoaded("refinedstorage") || !net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            check("miniature needs Refined Storage and Mekanism", false, "");
            return;
        }
        var server = MC().getSingleplayerServer();
        cmd("gamemode spectator @p");
        cmd("fill -10 -60 -10 12 -44 10 air");
        cmd("fill -4 -61 -4 6 -61 4 oak_planks");
        for (String wall : List.of("-4 -60 -4 6 -58 -4", "-4 -60 4 6 -58 4", "-4 -60 -3 -4 -58 3", "6 -60 -3 6 -58 3")) cmd("fill " + wall + " stone_bricks");
        cmd("fill -4 -57 -4 6 -57 4 spruce_planks");
        for (String wall : List.of("-4 -56 -4 6 -54 -4", "-4 -56 4 6 -54 4", "-4 -56 -3 -4 -54 3", "6 -56 -3 6 -54 3")) cmd("fill " + wall + " oak_planks");
        for (String corner : List.of("-4 -4", "6 -4", "-4 4", "6 4")) {
            String[] n = corner.split(" ");
            cmd("fill " + n[0] + " -60 " + n[1] + " " + n[0] + " -54 " + n[1] + " oak_log");
        }
        for (int i = 0; i < 5; i++) {
            cmd("fill -5 " + (-53 + i) + " " + (-5 + i) + " 7 " + (-53 + i) + " " + (-5 + i) + " spruce_stairs[facing=south]");
            cmd("fill -5 " + (-53 + i) + " " + (5 - i) + " 7 " + (-53 + i) + " " + (5 - i) + " spruce_stairs[facing=north]");
            for (int x : new int[] {-4, 6}) if (i < 4) cmd("fill " + x + " " + (-53 + i) + " " + (-4 + i) + " " + x + " " + (-53 + i) + " " + (4 - i) + " oak_planks");
        }
        cmd("fill -5 -48 0 7 -48 0 spruce_slab");
        cmd("setblock 1 -60 4 oak_door[half=lower,facing=north]");
        cmd("setblock 1 -59 4 oak_door[half=upper,facing=north]");
        cmd("fill -2 -59 4 -1 -59 4 glass");
        cmd("fill 3 -59 4 4 -59 4 glass");
        cmd("fill -2 -55 4 -1 -55 4 glass_pane[east=true,west=true]");
        cmd("fill 3 -55 4 4 -55 4 glass_pane[east=true,west=true]");
        cmd("fill 6 -59 -1 6 -59 1 glass");
        // Stairs up at the east wall.
        cmd("fill 5 -57 -2 5 -57 0 air");
        for (int i = 0; i < 4; i++) cmd("setblock 5 " + (-60 + i) + " " + (-2 + i) + " oak_stairs[facing=south]");
        cmd("setblock -3 -60 -3 refinedstorage:creative_controller");
        cmd("setblock -2 -60 -3 refinedstorage:cable");
        cmd("setblock -1 -60 -3 refinedstorage:disk_drive");
        cmd("setblock 0 -60 -3 refinedstorage:cable");
        cmd("setblock 1 -60 -3 refinedstorage:crafting_grid[direction=south]");
        cmd("setblock 2 -60 -3 refinedstorage:cable");
        cmd("setblock 3 -60 -3 refinedstorage:external_storage[direction=east]");
        cmd("setblock 4 -60 -3 chest[facing=south]");
        cmd("fill -2 -59 -3 -2 -56 -3 refinedstorage:cable");
        cmd("fill -1 -56 -3 3 -56 -3 refinedstorage:cable");
        cmd("setblock -3 -60 2 mekanism:ultimate_energy_cube[facing=east]");
        cmd("fill -2 -60 2 3 -60 2 mekanism:basic_universal_cable");
        cmd("fill 3 -59 2 3 -56 2 mekanism:basic_universal_cable");
        cmd("fill 0 -56 2 2 -56 2 mekanism:basic_universal_cable");
        cmd("setblock -1 -60 1 mekanism:enrichment_chamber[facing=north]");
        cmd("setblock 1 -60 1 mekanism:crusher[facing=north]");
        cmd("setblock 3 -60 1 mekanism:energized_smelter[facing=north]");
        cmd("setblock 5 -60 3 barrel[facing=up]");
        cmd("setblock -3 -60 0 crafting_table");
        cmd("setblock -3 -60 -1 furnace[facing=east]");
        cmd("setblock -3 -56 3 chest[facing=north]");
        cmd("setblock 2 -56 3 chest[facing=north,type=left]");
        cmd("setblock 1 -56 3 chest[facing=north,type=right]");
        cmd("fill 3 -56 -3 5 -55 -3 bookshelf");
        cmd("setblock -3 -56 -1 red_bed[facing=west,part=foot]");
        cmd("setblock -4 -56 -1 oak_planks");
        cmd("setblock 0 -58 0 lantern[hanging=true]");
        cmd("setblock 5 -56 3 lantern");
        cmd("fill -8 -61 -3 -6 -61 3 farmland[moisture=7]");
        cmd("setblock -7 -61 0 water");
        for (int x = -8; x <= -6; x++) for (int z = -3; z <= 3; z++) if (x != -7 || z != 0) cmd("setblock " + x + " -60 " + z + " wheat[age=" + (z < 0 ? 7 : 4) + "]");
        cmd("setblock 8 -60 5 oak_leaves[persistent=true]");
        cmd("setblock 8 -60 3 poppy");
        sleep(40);
        server.submit(() -> {
            for (BlockPos at : List.of(new BlockPos(-3, -60, 2), new BlockPos(-1, -60, 1), new BlockPos(1, -60, 1), new BlockPos(3, -60, 1))) MachinePower.fill(server.overworld(), at);
        }).join();
        check("the energy cube has real power", server.submit(() -> MachinePower.energy(server.overworld(), new BlockPos(-3, -60, 2))).join() > 0, "");
        sleep(40);

        cmd("tp @p -12 -53 17 -142 18");
        on(() -> MC().options.hideGui = true);
        sleep(40);
        shot("mini-game-outside");
        cmd("tp @p 5.3 -58.6 3.4 130 25");
        sleep(20);
        shot("mini-game-inside");
        cmd("tp @p 2.5 -60 6.5 180 10");
        on(() -> MC().options.hideGui = false);
        sleep(20);

        MiniatureScreen s = new MiniatureScreen();
        s.zone = new Zone(-9, -63, -7, 9, -45, 7, "overworld");
        s.marks = List.of(new Miniature.Mark(new BlockPos(4, -60, -3), 0xFFFFC14D, "Storage chest", true, false),
                new Miniature.Mark(new BlockPos(5, -60, 3), 0xFF3EA6E8, "Barrel", true, false),
                new Miniature.Mark(new BlockPos(-3, -60, 2), 0xFFFF6259, "Energy Cube", true, false),
                new Miniature.Mark(new BlockPos(1, -60, -3), 0xFF3FD6B8, "Crafting Grid", true, false),
                new Miniature.Mark(new BlockPos(-3, -56, 3), 0xFFFF7AB8, "Unused chest", false, false));
        s.c1 = new BlockPos(-9, -61, -7);
        s.c2 = new BlockPos(9, -61, 7);
        s.exit = new BlockPos(1, -60, 5);
        int[] none = live();
        on(() -> MC().setScreen(s));
        built(s);
        int[] held = live();
        check("miniature builds without gaps", !get(() -> s.mini.building() || s.mini.gaps()), "");
        if (film) film(s);
        LOG.info("SELFTEST miniature outline only: {}", get(() -> s.mini.simplified().toString()));
        LOG.info("SELFTEST miniature frame x-ray: {} ms", frame(s));
        shot("mini-xray");
        on(() -> s.mini.xray = false);
        LOG.info("SELFTEST miniature frame normal: {} ms", frame(s));
        shot("mini-normal");
        on(() -> s.mini.floor(-58));
        sleep(10);
        shot("mini-floor-normal");
        on(() -> s.mini.xray = true);
        shot("mini-floor-xray");
        on(() -> {
            s.mini.turn(0, 200);
            s.mini.zoom(3);
        });
        shot("mini-floor-top");
        on(() -> {
            s.mini.floor(null);
            s.mini.reset();
            s.mini.lookAt(new BlockPos(1, -60, -3));
            s.mini.zoom(5);
        });
        sleep(30);
        shot("mini-cables");
        on(() -> s.mini.xray = false);
        on(() -> s.mini.floor(-58));
        shot("mini-cables-normal");
        on(() -> {
            s.mini.floor(null);
            s.mini.xray = true;
            s.mini.reset();
            s.mini.turn(-200, 0);
        });
        sleep(10);
        shot("mini-turned");
        // The mouse over the first mark: found by trying, the view has no other way to tell where it is.
        on(() -> s.mini.reset());
        sleep(5);
        boolean[] found = {false};
        for (int y = 200; y < 800 && !found[0]; y += 25) for (int x = 400; x < 1200 && !found[0]; x += 25) {
            int mx = x, my = y;
            on(() -> { s.mx = mx; s.my = my; });
            Thread.sleep(20);
            found[0] = get(() -> s.mini.hovered() != null);
        }
        check("a mark is found under the mouse", found[0], get(() -> String.valueOf(s.mini.hovered())));
        shot("mini-hover");
        on(() -> { s.mx = 0; s.my = 0; s.mini.refresh(); });
        built(s);
        check("GL state the same around every draw and no error", get(() -> s.wrong).isEmpty(), get(() -> s.wrong));
        on(() -> {
            MC().setScreen(null);
            s.mini.close();
        });
        pages();
        sleep(5);
        int[] freed = live();
        check("close frees the buffers", freed[0] <= none[0] + 12 && freed[1] <= none[1] && held[0] > freed[0] + 20,
                "buffers " + none[0] + " -> " + held[0] + " -> " + freed[0] + ", framebuffers " + none[1] + " -> " + held[1] + " -> " + freed[1]);

        // A large base: two halls, a wood of leaves, a pool, over eight layers of ground.
        cmd("tp @p 0.5 -30 0.5");
        sleep(100);
        cmd("fill 12 -60 12 40 -50 40 stone_bricks hollow");
        cmd("fill -44 -60 10 -16 -52 40 oak_planks hollow");
        cmd("fill -40 -60 -40 -20 -52 -20 oak_leaves[persistent=true]");
        cmd("fill 14 -61 -40 40 -61 -14 water");
        sleep(60);
        MiniatureScreen big = new MiniatureScreen();
        big.zone = new Zone(-48, -63, -48, 47, -24, 47, "overworld");
        on(() -> MC().setScreen(big));
        long since = System.currentTimeMillis();
        built(big);
        check("large zone 96x40x96 builds", !get(() -> big.mini.building()), (System.currentTimeMillis() - since) + " ms wall time, gaps " + get(() -> big.mini.gaps()));
        LOG.info("SELFTEST miniature large frame x-ray: {} ms", frame(big));
        shot("mini-large-xray");
        on(() -> big.mini.xray = false);
        LOG.info("SELFTEST miniature large frame normal: {} ms", frame(big));
        shot("mini-large-normal");
        check("GL state with the large zone", get(() -> big.wrong).isEmpty(), get(() -> big.wrong));
        on(() -> {
            MC().setScreen(null);
            big.mini.close();
        });
    }

    /** Both pages with a real base and a plan, in every size of the interface. */
    private void pages() throws Exception {
        cmd("gamemode survival @p");
        cmd("item replace block 4 -60 -3 container.0 with iron_ingot 32");
        cmd("item replace block 5 -60 3 container.0 with stick 16");
        set("heimkehr", "ecke1", "-9 -61 -7 overworld");
        set("heimkehr", "ecke2", "9 -45 7 overworld");
        surveyed();
        order("minecraft:iron_sword", 1, 0);
        MenuScreen[] screen = new MenuScreen[1];
        int gui = get(() -> MC().options.guiScale().get());
        for (int scale : new int[] {2, 3, 4}) {
            on(() -> {
                MC().options.guiScale().set(scale);
                size(scale == 4 ? 2560 : 1600, scale == 4 ? 1440 : 900);
                MC().setScreen(screen[0] = new MenuScreen());
                screen[0].show(MenuScreen.Page.BASE);
            });
            sleep(20);
            until(() -> !screen[0].base().mini.building(), 60);
            shot("page-base-filled-" + scale);
            if (scale == 2) {
                on(() -> screen[0].base().mini.xray = false);
                shot("page-base-walls");
                click("found.NETWORK");
                on(() -> screen[0].base().mini.xray = true);
                sleep(30);
                shot("page-base-grid");
            }
            on(() -> screen[0].show(MenuScreen.Page.CRAFT));
            shot("page-craft-filled-" + scale);
        }
        on(() -> {
            MC().setScreen(null);
            MC().options.guiScale().set(gui);
            size(1600, 900);
        });
        set("heimkehr", "ecke1", "");
        set("heimkehr", "ecke2", "");
        cmd("gamemode spectator @p");
    }

    /** Two steps that share one item for the chemical stay at one of two infusers, the other holds something else; then a factory. */
    private void infusers() throws Exception {
        var server = MC().getSingleplayerServer();
        BlockPos other = new BlockPos(14, -60, 4);
        cmd("clear @p");
        cmd("setblock 15 -60 4 air");
        cmd("setblock 15 -60 4 mekanism:metallurgic_infuser");
        // Without the chemical of someone else there would be two free ones, which says less; only the own world can fill it.
        cmd("setblock 14 -60 4 mekanism:metallurgic_infuser");
        if (server != null) server.submit(() -> MachinePower.infuse(server.overworld(), other)).join();
        cmd("give @p mekanism:enriched_carbon 2");
        cmd("give @p iron_ingot 8");
        cmd("tp @p 1.5 -60 6.5");
        sleep(20);
        String steel = net.neoforged.fml.ModList.get().isLoaded("alltheores") ? "alltheores:steel_dust" : "mekanism:dust_steel";
        boolean started = order(steel, 4, 2), finished = worked(240);
        int made = count(steel), left = count("mekanism:enriched_carbon"), iron = count("iron_ingot");
        boolean kept = server == null || server.submit(() -> MachinePower.full(server.overworld(), other)).join();
        check("two steps share one item for the chemical at the same infuser", started && finished && made == 4 && left == 1 && iron == 4 && kept, started + " " + finished + ", made " + made + ", carbon " + left + ", iron " + iron + ", the other one untouched " + kept + ", " + notice());
        cmd("clear @p");
        cmd("setblock 14 -60 4 air");
        cmd("setblock 15 -60 4 air");
        cmd("setblock 15 -60 4 mekanism:basic_infusing_factory");
        cmd("give @p redstone 12");
        cmd("give @p copper_ingot 12");
        cmd("tp @p 1.5 -60 6.5");
        sleep(60);
        started = order("mekanism:alloy_infused", 12, 2);
        finished = worked(240);
        made = count("mekanism:alloy_infused");
        check("makes twelve in a factory", started && finished && made == 12, started + " " + finished + ", made " + made + ", redstone " + count("redstone") + ", copper " + count("copper_ingot") + ", " + notice());
    }

    /** @param seconds at most */
    private static boolean worked(int seconds) throws Exception {
        for (int i = 0; i < seconds; i++) {
            charge();
            sleep(20);
            if (!get(() -> Modules.PROCURE.running())) return true;
        }
        return false;
    }

    private static void charge() {
        var server = MC().getSingleplayerServer();
        if (server == null) for (int x : new int[] {9, 11, 13, 14, 15}) cmd("data merge block " + x + " -60 4 {energy_containers:[{container:0b,stored:20000L}]}");
        else server.submit(() -> {
            for (int x : new int[] {9, 11, 13, 14, 15}) MachinePower.fill(server.overworld(), new BlockPos(x, -60, 4));
        }).join();
    }

    /** Something goes wrong while the material lies in the chamber: the work ends soon and says where it is, and nothing is lost. */
    private void jammed(String kind) throws Exception {
        var server = MC().getSingleplayerServer();
        BlockPos at = new BlockPos(9, -60, 4);
        if (server == null && !kind.equals("full") && !kind.equals("dead")) return;
        cmd("clear @p");
        cmd("setblock 9 -60 4 air");
        cmd("kill @e[type=item]");
        cmd("setblock 9 -60 4 mekanism:enrichment_chamber");
        cmd("tp @p 1.5 -60 6.5");
        sleep(20);
        charge();
        String want;
        boolean loaded = true;
        if (kind.equals("refuses")) {
            // No plan asks for this, so the step is put in from outside.
            cmd("give @p dirt 4");
            sleep(10);
            on(() -> MachinePower.refused());
            want = "does not accept the material";
        } else {
            boolean began = order("mekanism:enriched_redstone", 6, 2);
            loaded = began && until(() -> p().containerMenu != p().inventoryMenu && !com.sxwxbxr.kyrox.Machines.inputs(p().containerMenu).isEmpty() && com.sxwxbxr.kyrox.Machines.inputs(p().containerMenu).get(0).getItem().getCount() == 6, 60);
            want = switch (kind) {
                case "full" -> "The inventory is full";
                case "dead" -> "you died";
                case "foreign" -> "there is something else";
                default -> "Another window";
            };
            if (kind.equals("full")) stuff();
            if (kind.equals("dead")) cmd("kill @p");
            if (kind.equals("foreign")) server.submit(() -> MachinePower.put(server.overworld(), at, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT))).join();
            if (kind.equals("window")) server.submit(() -> server.getPlayerList().getPlayers().get(0).openMenu(new net.minecraft.world.SimpleMenuProvider((id, inv, who) -> net.minecraft.world.inventory.ChestMenu.threeRows(id, inv), net.minecraft.network.chat.Component.literal("test")))).join();
        }
        boolean over = until(() -> !Modules.PROCURE.running(), 40);
        String text = told(want);
        sleep(20);
        int in = server == null ? -1 : server.submit(() -> MachinePower.count(server.overworld(), at)).join();
        int own = count("redstone") + count("mekanism:enriched_redstone"), dirt = count("dirt");
        boolean kept = switch (kind) {
            case "foreign" -> in == 0 && own == 6 && dirt == 0;
            case "refuses" -> in == 0 && dirt == 4 && text.contains("The material is in your inventory");
            default -> (server == null || in + own == 6 && in > 0) && text.contains("In the machine at 9, -60, 4 there is still material") && !text.contains("The material is in your inventory");
        };
        check("a machine that goes wrong loses nothing, " + kind, loaded && over && kept && text.contains(want), loaded + " " + over + ", in the machine " + in + ", own " + own + ", dirt " + dirt + ", " + text);
        until(() -> p().isAlive(), 10);
        on(() -> { if (p().containerMenu != p().inventoryMenu) p().closeContainer(); });
    }

    /** The key over an item in the list of JEI; the mouse only moves inside the game. */
    private void fromViewer() throws Exception {
        var key = get(() -> m("beschaffen").key);
        on(() -> {
            key.setKey(com.mojang.blaze3d.platform.InputConstants.getKey(org.lwjgl.glfw.GLFW.GLFW_KEY_P, 0));
            Modules.PROCURE.choose(null);
            MC().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(p()));
        });
        sleep(60);
        var x = net.minecraft.client.MouseHandler.class.getDeclaredField("xpos");
        var y = net.minecraft.client.MouseHandler.class.getDeclaredField("ypos");
        x.setAccessible(true);
        y.setAccessible(true);
        int w = get(() -> MC().getWindow().getScreenWidth()), h = get(() -> MC().getWindow().getScreenHeight());
        boolean opened = false;
        for (int i = 1; i < 24 && !opened; i++) {
            double at = w * (0.70 + 0.0125 * i), down = h * 0.35;
            on(() -> { try { x.setDouble(MC().mouseHandler, at); y.setDouble(MC().mouseHandler, down); } catch (IllegalAccessException e) { throw new IllegalStateException(e); } });
            sleep(4);
            opened = get(() -> net.neoforged.neoforge.client.ClientHooks.onScreenKeyPressedPre(MC().screen, org.lwjgl.glfw.GLFW.GLFW_KEY_P, 0, 0) && MC().screen instanceof MenuScreen);
        }
        check("the key over an item in JEI opens the plan", opened, get(() -> String.valueOf(m("beschaffen").settings.stream().filter(v -> v.key.equals("wunsch")).findFirst().orElseThrow().value)));
        on(() -> key.setKey(com.mojang.blaze3d.platform.InputConstants.UNKNOWN));
    }

    /** @return the first step that lacks something, null when all of them can be done in this order */
    private static String follows(com.sxwxbxr.kyrox.core.Order.Plan plan, String target, long amount) {
        Map<String, Long> bag = new java.util.HashMap<>(plan.taken());
        plan.missing().forEach((k, n) -> bag.merge(k, n, Long::sum));
        for (var s : plan.steps()) {
            for (var u : s.uses().entrySet()) if (bag.merge(u.getKey(), -u.getValue(), Long::sum) < 0) return s.result() + " lacks " + u.getKey();
            bag.merge(s.result(), s.made(), Long::sum);
        }
        return bag.getOrDefault(target, 0L) >= amount ? null : "ends without " + target;
    }

    /** Marks of one world must not lead anywhere in another one. */
    private void worlds() throws Exception {
        reset();
        String here = get(() -> Worlds.id(MC()));
        check("tells the world apart", here != null && here.length() == 16, here);
        String[] marks = {"ecke1", "6 -61 -5 overworld", "ecke2", "16 -56 5 overworld", "start", "3 -60 0 overworld", "lager1", "12 -60 -4 overworld", "lager2", "14 -58 4 overworld"};
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
        turn("heimkehr", true);
        sleep(5);
        boolean ready = get(() -> Modules.HOME.incomplete() == null);
        on(Modules::save);
        on(() -> Modules.enter("0123456789abcdef"));
        check("another world has no marks", ready && get(() -> Modules.HOME.base() == null && Modules.HOME.incomplete() != null), get(() -> String.valueOf(Modules.HOME.incomplete())));
        on(() -> Modules.enter(null));
        check("an unknown world is none", get(() -> Modules.HOME.incomplete() != null && !Modules.known()), get(() -> Modules.HOME.incomplete()));
        on(() -> Modules.enter(here));
        check("back again they are there", get(() -> Modules.HOME.incomplete() == null && Modules.HOME.base().x2() == 16), "");
        cmd("execute in minecraft:the_nether run tp @p 0 100 0");
        until(() -> MC().level.dimension() == net.minecraft.world.level.Level.NETHER, 60);
        check("another dimension is the same world", here.equals(get(() -> Worlds.id(MC()))), get(() -> MC().level.dimension().location().toString()));
        cmd("execute in minecraft:overworld run tp @p 0.5 -60 0.5");
        until(() -> MC().level.dimension() == net.minecraft.world.level.Level.OVERWORLD, 60);
        turn("heimkehr", false);
        String kept = java.nio.file.Files.readString(Modules.FILE);
        check("the common file has no marks", !kept.contains("heimkehr.ecke1") && kept.contains("heimkehr.essen"), "");
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
        on(Modules::save);
        // The list of ore chests was one for all worlds before 0.3.
        on(() -> {
            Modules.enter(null);
            Modules.save();
        });
        java.nio.file.Files.writeString(Modules.FILE, "\nafkmining.kistenorte=1 2 3 overworld\n", java.nio.file.StandardOpenOption.APPEND);
        on(Modules::load);
        on(Modules::save);
        check("the old list of chests waits for a world", java.nio.file.Files.readString(Modules.FILE).contains("afkmining.kistenorte=1 2 3 overworld"), "");
        // A folder in its place, so the file of this world cannot be written.
        java.nio.file.Path blocked = Modules.FILE.resolveSibling("kyrox-welt-00000000000000a0.properties");
        java.nio.file.Files.createDirectories(blocked.resolve("x"));
        on(() -> Modules.enter("00000000000000a0"));
        check("a world that cannot be written does not take it", java.nio.file.Files.readString(Modules.FILE).contains("afkmining.kistenorte=1 2 3 overworld"), get(() -> oreChests()));
        on(() -> Modules.enter(null));
        java.nio.file.Files.delete(blocked.resolve("x"));
        java.nio.file.Files.delete(blocked);
        java.nio.file.Files.deleteIfExists(blocked.resolveSibling(blocked.getFileName() + ".bak"));
        on(() -> Modules.enter("00000000000000a1"));
        String first = get(() -> oreChests());
        on(() -> Modules.enter("00000000000000a2"));
        String second = get(() -> oreChests());
        on(() -> Modules.enter("00000000000000a1"));
        check("the first world gets it, the next one does not", first.equals("[1 2 3 overworld]") && second.equals("[]") && first.equals(get(() -> oreChests())) && !java.nio.file.Files.readString(Modules.FILE).contains("kistenorte"), first + second);
        on(() -> Modules.enter(here));
        for (String id : new String[] {"00000000000000a1", "00000000000000a2", "0123456789abcdef"}) java.nio.file.Files.deleteIfExists(Modules.FILE.resolveSibling("kyrox-welt-" + id + ".properties"));
    }

    private static String oreChests() {
        return m("afkmining").settings.stream().filter(s -> s.key.equals("kistenorte")).findFirst().orElseThrow().value.toString();
    }

    private static String notice() {
        return get(() -> {
            try {
                var field = Hud.class.getDeclaredField("notice");
                field.setAccessible(true);
                return String.valueOf(field.get(null));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        });
    }

    private static Object value(String id, String key) {
        return get(() -> m(id).settings.stream().filter(s -> s.key.equals(key)).findFirst().orElseThrow().value);
    }

    private static void write(String text) throws InterruptedException {
        on(() -> { for (char c : text.toCharArray()) MC().screen.charTyped(c, 0); });
        sleep(6);
    }

    /** With JourneyMap, which can mark deaths itself. */
    private void deathmap() throws Exception {
        check("JourneyMap is there", marks != null, "");
        if (marks == null) return;
        turn("todespunkt", true);
        BlockPos made = new BlockPos(40, -60, 40);
        on(() -> p().setLastDeathLocation(java.util.Optional.of(net.minecraft.core.GlobalPos.of(MC().level.dimension(), made))));
        sleep(20);
        check("sets one waypoint", get(() -> marks.apply(made)).size() == 1 && get(() -> marks.apply(made)).get(0).startsWith("Death Point "), get(() -> marks.apply(made)).toString());
        // Not where another part has died: JourneyMap keeps those marks.
        cmd("tp @p -11.5 -60 9.5");
        sleep(10);
        int before = deaths;
        cmd("kill @p");
        until(() -> deaths > before, 20);
        sleep(40);
        BlockPos real = new BlockPos(-12, -60, 9);
        check("a real death has exactly one", get(() -> marks.apply(real)).size() == 1, get(() -> marks.apply(real)).toString());
        turn("todespunkt", false);
    }

    /** Death point, warnings, search of the menu and profiles. */
    private void helpers() throws Exception {
        reset();
        for (String n : new String[] {"1", "2", "3", "vorher"}) java.nio.file.Files.deleteIfExists(Modules.profile(n));
        Hud.notice("-");
        // The profiles of an earlier run may have saved another one.
        set("warnungen", "nutzungen", 30.0);
        turn("warnungen", true);
        cmd("item replace entity @p hotbar.0 with diamond_pickaxe[damage=1500]");
        cmd("item replace entity @p hotbar.1 with golden_pickaxe");
        on(() -> p().getInventory().selected = 1);
        sleep(10);
        on(() -> p().getInventory().selected = 0);
        sleep(10);
        check("61 uses left are enough", notice().equals("-"), notice());
        cmd("item replace entity @p hotbar.0 with diamond_pickaxe[damage=1531]");
        sleep(10);
        check("warns at 30 uses", notice().endsWith(": 30 uses"), notice());
        shot("helpers-tool");
        Hud.notice("-");
        cmd("item replace entity @p armor.head with iron_helmet[damage=134]");
        cmd("item replace entity @p armor.legs with iron_leggings[damage=100]");
        cmd("item replace entity @p armor.chest with elytra[damage=431]");
        sleep(10);
        check("31 uses left of armour are enough, a spent Elytra has none", notice().endsWith(": 0 uses") && !notice().contains(", "), notice());
        shot("helpers-elytra");
        turn("warnungen", false);
        cmd("item replace entity @p armor.legs with iron_leggings[damage=195]");
        cmd("item replace entity @p armor.feet with iron_boots[damage=194]");
        sleep(10);
        Hud.notice("-");
        turn("warnungen", true);
        sleep(10);
        check("one notice for all worn", notice().split(": \\d+ use").length == 3 && notice().contains(": 1 use, ") && notice().endsWith(": 30 uses"), notice());
        shot("helpers-armour");
        set("warnungen", "ruestung", false);
        Hud.notice("-");
        cmd("item replace entity @p armor.head with iron_helmet[damage=160]");
        sleep(10);
        check("nothing about armour when switched off", notice().equals("-"), notice());
        cmd("item replace entity @p armor.head with air");
        sleep(10);
        set("warnungen", "ruestung", true);
        on(() -> p().getInventory().selected = 1);
        Hud.notice("-");
        for (int i = 0; i < 36; i++) if (i > 1) cmd("item replace entity @p " + (i < 9 ? "hotbar." + i : "inventory." + (i - 9)) + " with dirt");
        sleep(10);
        check("warns about a full inventory", notice().equals("Inventory full"), notice());
        Hud.notice("-");
        sleep(20);
        check("only once", notice().equals("-"), notice());
        turn("warnungen", false);

        cmd("clear @p");
        turn("todespunkt", true);
        cmd("tp @p 7.5 -60 -5.5");
        sleep(10);
        int before = deaths;
        cmd("kill @p");
        until(() -> deaths > before, 20);
        sleep(20);
        check("remembers the death", String.valueOf(value("todespunkt", "orte")).startsWith("[7 -60 -6 overworld"), value("todespunkt", "orte") + " " + notice());
        cmd("tp @p 0.5 -60 0.5");
        sleep(10);
        on(() -> ((Setting.Places) m("todespunkt").settings.stream().filter(x -> x.key.equals("orte")).findFirst().orElseThrow()).go.accept("7 -60 -6 overworld"));
        check("walks back to it", until(() -> p().blockPosition().closerThan(new BlockPos(7, -60, -6), 1.5), 30), notice() + " " + get(() -> p().blockPosition().toShortString()));
        String here = get(() -> Worlds.id(MC()));
        check("in the file of the world", Modules.kept("welt").getProperty("todespunkt.orte", "").startsWith("7 -60 -6 overworld"), "");
        turn("todespunkt", false);
        on(() -> Modules.enter("0123456789abcdef"));
        check("not in another world", value("todespunkt", "orte").equals(List.of()), "");
        on(() -> Modules.enter(here));
        check("back again it is there", value("todespunkt", "orte").toString().startsWith("[7 -60 -6"), "");
        java.nio.file.Files.deleteIfExists(Modules.FILE.resolveSibling("kyrox-welt-0123456789abcdef.properties"));

        MenuScreen[] screen = new MenuScreen[1];
        on(() -> MC().setScreen(screen[0] = new MenuScreen()));
        sleep(6);
        write("nutzungen uebrig");
        check("the search finds a setting", shown("card.warnungen") && shown("card.nachschub") && !shown("card.xray"), "");
        shot("helpers-search");
        click("card.warnungen");
        sleep(6);
        check("opens its panel", shown("set.nutzungen"), "");
        shot("helpers-found");
        on(() -> MC().setScreen(screen[0] = new MenuScreen()));
        sleep(6);
        write("treffer heben");
        click("card.autofight");
        sleep(6);
        check("unfolds a rare setting it found", shown("set.schildvorlauf"), "");

        set("handy", "adresse", "https://example.org/a");
        set("handy", "ort", true);
        set("warnungen", "nutzungen", 50.0);
        on(() -> m("fullbright").enabled.value = true);
        on(() -> screen[0].show(Module.Category.ALLTAG, m("profile")));
        sleep(8);
        shot("helpers-profiles");
        click("set.speichern1");
        check("stored", value("profile", "speichern1").equals("SAVED"), "" + value("profile", "speichern1"));
        String kept = java.nio.file.Files.readString(Modules.profile("1"));
        check("without texts, places and AFK mining", !kept.contains("example.org") && !kept.contains("todespunkt.orte") && !kept.contains("afkmining.an") && kept.contains("fullbright.an=true"), "");
        check("without what a phone message tells", !kept.contains("handy.ort") && !kept.contains("handy.server") && kept.contains("handy.tod"), "");
Setting<?> spot = m("heimkehr").settings.stream().filter(v -> v instanceof Setting.Spot).findFirst().orElseThrow();
        check("without a place, also one for all worlds", get(() -> {
            spot.perWorld = false;
            boolean in = Modules.store().containsKey("heimkehr." + spot.key);
            spot.perWorld = true;
            return !in;
        }), spot.key);
        set("warnungen", "nutzungen", 100.0);
        on(() -> m("fullbright").enabled.value = false);
        click("set.speichern1");
        check("asks before it overwrites", value("profile", "speichern1").equals("OVERWRITE?") && java.nio.file.Files.readString(Modules.profile("1")).equals(kept), "");
        click("set.laden1");
        check("loads", value("warnungen", "nutzungen").equals(50.0) && get(() -> m("fullbright").active()) && value("handy", "adresse").equals("https://example.org/a"), notice());
        click("set.zurueck");
        check("takes the loading back", value("warnungen", "nutzungen").equals(100.0) && !get(() -> m("fullbright").active()), notice());
        // All in one tick, so the mining does not begin.
        on(() -> {
            Modules.AFK_MINING.enabled.value = true;
            Modules.run("profile", p());
            Modules.AFK_MINING.enabled.value = false;
        });
        check("loads nothing while AFK mining is on", value("warnungen", "nutzungen").equals(100.0) && notice().startsWith("Profiles can only be loaded"), notice());
        set("handy", "ort", false);
        click("set.speichern2");
        click("set.laden3");
        check("an empty one changes nothing", value("warnungen", "nutzungen").equals(100.0) && notice().equals("Profile 3 is still empty"), notice());
        on(() -> MC().setScreen(null));
        on(() -> Modules.run("profile", p()));
        check("the key goes on to the next stored one", value("warnungen", "nutzungen").equals(50.0) && notice().equals("Profile 1 loaded"), notice());
        for (String n : new String[] {"1", "2", "3", "vorher"}) java.nio.file.Files.deleteIfExists(Modules.profile(n));
        set("handy", "adresse", "");
        set("warnungen", "nutzungen", 30.0);
    }

    private static Map<BlockPos, net.minecraft.world.level.block.Block> house() {
        Map<BlockPos, net.minecraft.world.level.block.Block> out = new java.util.HashMap<>();
        for (BlockPos at : BlockPos.betweenClosed(6, -61, -5, 16, -56, 5)) out.put(at.immutable(), MC().level.getBlockState(at).getBlock());
        return out;
    }

    private static String parked() {
        try {
            var f = com.sxwxbxr.kyrox.modules.AfkMining.class.getDeclaredField("parked");
            f.setAccessible(true);
            return String.valueOf(f.get(Modules.AFK_MINING));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String leftBecause() {
        return get(() -> MC().screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen d ? d.getNarrationMessage().getString().replaceAll("\\s+", " ") : String.valueOf(MC().screen));
    }

    /** Counted with Fortune, compared with what the server itself has counted, and the picture of it. */
    private void haul() throws Exception {
        for (int round = 0; round < (net.neoforged.fml.ModList.get().isLoaded("sophisticatedbackpacks") ? 3 : 2); round++) {
            boolean window = round == 1, bag = round == 2;
            int before = pickedUp();
            String[] changes = new String[bag ? 18 : 17];
            changes[0] = "item replace entity @p hotbar.1 with diamond_pickaxe[enchantments={levels:{\"minecraft:fortune\":3}}]";
            for (int i = 0; i < 16; i++) changes[i + 1] = "setblock " + (i % 4 - 2) + " " + (i < 8 ? -60 : -59) + " " + (i / 4 % 2 == 0 ? 4 : 5) + " diamond_ore";
            if (bag) changes[17] = "item replace entity @p hotbar.6 with sophisticatedbackpacks:backpack";
            mineNothing(changes);
            if (bag) {
                sleep(5);
                var server = MC().getSingleplayerServer();
                server.submit(() -> {
                    var s = server.getPlayerList().getPlayers().get(0).getInventory().getItem(6);
                    var bagged = net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper.fromStack(s);
                    // One that was never opened has no contents yet, and so no place for an upgrade.
                    bagged.setContentsUuid(java.util.UUID.randomUUID());
                    bagged.getUpgradeHandler().setStackInSlot(0, net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse("sophisticatedbackpacks:pickup_upgrade")).getDefaultInstance());
                }).join();
            }
            if (window) on(() -> MC().setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(p())));
            until(() -> !MC().level.getBlockState(new BlockPos(1, -59, 5)).isAir(), 10);
            until(() -> java.util.stream.IntStream.range(0, 16).allMatch(i -> MC().level.getBlockState(new BlockPos(i % 4 - 2, i < 8 ? -60 : -59, i / 4 % 2 == 0 ? 4 : 5)).isAir()), 90);
            sleep(60);
            int server = pickedUp() - before;
            String said = get(() -> reading(Modules.MESSAGE, "gathered").toString());
            if (bag) {
                turn("afkmining", false);
                sleep(20);
                on(() -> Stores.openBackpack(p(), 0));
                until(() -> Stores.BACKPACK.isOpen(p()), 5);
                sleep(15);
                int inside = get(() -> Stores.BACKPACK.isOpen(p()) ? Stores.BACKPACK.read(p()).getOrDefault("minecraft:diamond", 0) : -1);
                on(() -> p().closeContainer());
                check("the haul counts what went straight into the backpack", inside > 16 && said.startsWith(inside + count("diamond") + " Diamond"), "backpack " + inside + ", carried " + count("diamond") + ", message: " + said);
            } else check("the haul is what the server has handed over" + (window ? ", with a window open" : ""), server > 16 && count("diamond") == server && said.startsWith(server + " Diamond"), "server " + server + ", carried " + count("diamond") + ", message: " + said);
            on(() -> MC().setScreen(null));
            turn("afkmining", false);
            sleep(20);
        }
        var example = new com.sxwxbxr.kyrox.core.Haul();
        Map<String, Integer> all = new java.util.HashMap<>(Map.of("minecraft:diamond", 96, "minecraft:emerald", 7, "minecraft:raw_iron", 1412, "minecraft:raw_gold", 318, "minecraft:raw_copper", 902, "minecraft:redstone", 640, "minecraft:lapis_lazuli", 211, "minecraft:coal", 755, "minecraft:cobbled_deepslate", 2380));
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) all.putAll(Map.of("mekanism:raw_osmium", 388, "mekanism:raw_tin", 274, "mekanism:fluorite_gem", 41));
        example.look(Map.of(), false);
        example.look(all, false);
        on(() -> {
            var tags = List.of(net.neoforged.neoforge.common.Tags.Items.RAW_MATERIALS, net.neoforged.neoforge.common.Tags.Items.GEMS, net.minecraft.tags.ItemTags.COALS, net.neoforged.neoforge.common.Tags.Items.DUSTS);
            byte[] png = HaulCard.draw("AFK Mining done", com.sxwxbxr.kyrox.core.Phone.GREEN, "30 minutes", example.lines(id -> tags.stream().anyMatch(t -> CraftPage.stack(id).is(t)), id -> id.contains("cobbled")), new java.util.LinkedHashMap<>(Map.of("Health", "18 of 20")) {{ put("Best pickaxe", "74 %"); put("Inventory", "31 of 36 slots"); }}, "");
            check("draws the picture", png != null && png.length > 1000, png == null ? 0 : png.length);
            try { if (png != null) java.nio.file.Files.write(MC().gameDirectory.toPath().resolve("screenshots/hc-discord.png"), png); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        });
        shot("after-discord");
    }

    private static int pickedUp() {
        var server = MC().getSingleplayerServer();
        return server.submit(() -> server.getPlayerList().getPlayers().get(0).getStats().getValue(net.minecraft.stats.Stats.ITEM_PICKED_UP.get(net.minecraft.world.item.Items.DIAMOND))).join();
    }

    private static Object reading(Object of, String method) {
        return handler(of, method, new Class<?>[0]);
    }

    /** Nothing leaves this computer: the address has no topic, so it is refused before anything is sent. */
    private void phone() throws Exception {
        set("handy", "adresse", "https://geheim.invalid/");
        MenuScreen[] screen = new MenuScreen[1];
        on(() -> {
            MC().setScreen(screen[0] = new MenuScreen());
            screen[0].show(Module.Category.BARITONE, m("handy"));
        });
        sleep(6);
        click("set.test");
        sleep(6);
        shot("panel-phone");
        check("the button tells what is wrong", "ADDRESS WRONG".equals(get(() -> m("handy").settings.stream().filter(v -> v.key.equals("test")).findFirst().orElseThrow().value)), "");
        on(() -> MC().setScreen(null));
        set("afkmining", "verlassen", false);
        for (String event : List.of("STOPPED", "DONE", "FULL", "LOW", "TIME", "DEATH", "DISCONNECTED")) {
            String[] fill = new String[36];
            java.util.Arrays.fill(fill, "give @p raw_iron 64");
            set("afkmining", "minuten", event.equals("TIME") ? 0.05 : 0.0);
            mineNothing(event.equals("FULL") ? fill : event.equals("STOPPED") ? new String[] {"clear @p diamond_pickaxe"}
                    : event.equals("DONE") ? new String[] {"setblock 3 -60 0 diamond_ore", "setblock 3 -60 2 diamond_ore"} : new String[0]);
            // Everything was switched off for the new round.
            turn("handy", true);
            told().clear();
            // Not reduced by the armour, which left 9 of 20 in ATM10.
            if (event.equals("LOW")) cmd("damage @p 15 minecraft:generic_kill");
            if (event.equals("DEATH")) {
                cmd("summon zombie ~ ~ ~3 {PersistenceRequired:1b,Health:1f}");
                sleep(5);
                until(() -> alive0("zombie") == 0, 15);
                cmd("summon witch ~ ~ ~6 {NoAI:1b,PersistenceRequired:1b}");
                sleep(5);
                cmd("damage @p 500 minecraft:mob_attack by @e[type=witch,limit=1]");
            }
            if (event.equals("DISCONNECTED")) on(() -> p().connection.getConnection().disconnect(net.minecraft.network.chat.Component.literal("phone test")));
            boolean told = until(() -> told0().keySet().stream().anyMatch(e -> e.toString().equals(event.equals("TIME") ? "DONE" : event)), 60);
            check("tells the phone: " + event, told, told().keySet().toString());
            if (event.equals("DISCONNECTED")) {
                // The own world cannot be joined again from here: without a server this part has to be the last one.
                if (SERVER == null) return;
                sleep(40);
                rejoin();
            }
            turn("afkmining", false);
            sleep(20);
            if (get(() -> p() != null && !p().isAlive())) { on(() -> p().respawn()); sleep(40); }
        }
        set("afkmining", "verlassen", true);
        turn("handy", false);
        set("handy", "adresse", "");
    }

    private static Object field(Object of, String name) {
        try {
            var f = of.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(of);
        } catch (ReflectiveOperationException x) {
            throw new RuntimeException(x);
        }
    }

    private static java.util.Map<?, ?> told() throws Exception {
        return get(SelfTest::told0);
    }

    private static java.util.Map<?, ?> told0() {
        try {
            var phone = com.sxwxbxr.kyrox.modules.Message.class.getDeclaredField("phone");
            phone.setAccessible(true);
            var last = com.sxwxbxr.kyrox.core.Phone.class.getDeclaredField("last");
            last.setAccessible(true);
            return (java.util.Map<?, ?>) last.get(phone.get(Modules.MESSAGE));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private void park() throws Exception {
        set("afkmining", "verlassen", true);
        String[][] full = {new String[36]};
        java.util.Arrays.fill(full[0], "give @p raw_iron 64");
        String[][] cases = {{"is stuck"}, {"Inventory full"}, {"Werkzeug", "clear @p diamond_pickaxe"}};
        for (String[] c : cases) {
            mineNothing(c[0].startsWith("nventory") ? full[0] : java.util.Arrays.copyOfRange(c, 1, c.length));
            boolean shut = until(() -> MC().player == null || Modules.SHELTER.closed(), 60) && get(() -> p() != null);
            check("parks: " + c[0], shut && get(SelfTest::parked).contains(c[0]) && !get(BaritoneLink::working), get(SelfTest::parked));
            if (!shut) { if (get(() -> p() == null)) rejoin(); continue; }
            if (!c[0].startsWith("Baritone") && !c[0].startsWith("kommt")) continue;
            shot("park");
            // Longer than any other shelter stays shut, with AntiAFK hopping inside.
            set("antiafk", "sekunden", 10.0);
            turn("antiafk", true);
            boolean opened = until(() -> !Modules.SHELTER.closed(), 75);
            check("stays shut without a reason to stay, AntiAFK on", !opened, "");
            turn("antiafk", false);
            BlockPos wall = get(() -> p().blockPosition().offset(1, 0, 0));
            cmd("setblock " + wall.getX() + " " + wall.getY() + " " + wall.getZ() + " air");
            sleep(5);
            check("mends a hole", until(() -> Modules.SHELTER.closed() && !MC().level.getBlockState(wall).isAir(), 5), "");
            on(() -> MC().options.keyUp.setDown(true));
            sleep(4);
            on(() -> MC().options.keyUp.setDown(false));
            check("moving ends it", !get(() -> m("afkmining").enabled.value) && until(() -> !Modules.SHELTER.running(), 20), "");
            check("the blocks are back", count("cobblestone") >= 62, count("cobblestone") + " of 64");
        }
        mineNothing();
        until(() -> Modules.SHELTER.closed(), 60);
        on(() -> m("bunker").run(p()));
        sleep(5);
        check("its key ends it", !get(() -> m("afkmining").enabled.value) && until(() -> !Modules.SHELTER.running(), 20), "");

        set("afkmining", "verlassen", false);
        mineNothing("clear @p cobblestone");
        boolean gone = until(() -> MC().player == null, 60);
        check("switched off: stays without blocks and keeps watching", !gone && get(() -> m("afkmining").enabled.value && m("autofight").enabled.value && !"null".equals(parked())), gone ? leftBecause() : parked());
        if (gone) rejoin();
        cmd("damage @p 17.5 minecraft:magic");
        gone = until(() -> MC().player == null, 6);
        check("switched off: stays with little health", !gone, "health " + (gone ? "" : get(() -> p().getHealth())));
        if (gone) rejoin();
        cmd("give @p cobblestone 64");
        check("switched off: walls itself in as soon as it can", until(() -> Modules.SHELTER.closed(), 15), "");
        turn("afkmining", false);
        check("switching off opens it", until(() -> !Modules.SHELTER.running(), 25), "");
        set("afkmining", "verlassen", true);

        mineNothing("clear @p cobblestone");
        gone = until(() -> MC().player == null, 60);
        check("leaves without blocks", gone && leftBecause().contains("no Emergency Shelter"), leftBecause());
        set("afkmining", "kisten", true);
        // The own world cannot be joined again from here.
        if (gone && SERVER != null) rejoin();
    }

    /** The pickaxe wears out during unattended mining and something for the next one is missing. */
    private void fetch() throws Exception {
        fetching("worn at once", 200, true, false, List.of("raw_iron 3", "coal 2", "stick 2"), List.of(), true, false);
        fetching("raw iron and coal", 40, true, false, List.of("raw_iron 3", "coal 2", "stick 2"), List.of(), true, false);
        fetching("coal has to be found, a zombie comes", 95, true, true, List.of("raw_iron 3", "stick 2"), List.of("coal_ore"), true, true);
        fetching("iron and coal have to be found", 95, true, false, List.of("stick 2"), List.of("coal_ore", "iron_ore"), true, true);
        fetching("only logs", 95, true, false, List.of("raw_iron 3", "oak_log 12"), List.of(), true, false);
        fetching("no coal in reach", 60, true, false, List.of("raw_iron 3", "stick 2"), List.of(), false, true);
        fetching("too few uses left", 22, true, false, List.of("raw_iron 3", "stick 2"), List.of("coal_ore"), false, false);
        fetching("switched off", 60, false, false, List.of("raw_iron 3", "stick 2"), List.of("coal_ore"), false, false);
        turn("nachschub", false);
    }

    private void fetching(String name, int uses, boolean search, boolean zombie, List<String> items, List<String> ores, boolean makes, boolean looks) throws Exception {
        reset();
        equip(true);
        cmd("gamerule doMobSpawning false");
        cmd("item replace entity @p hotbar.1 with iron_pickaxe[damage=" + (250 - uses) + "]");
        cmd("give @p crafting_table");
        cmd("give @p furnace");
        for (String i : items) cmd("give @p " + i);
        cmd("fill -10 -61 -10 10 -55 10 bedrock outline");
        // The way leads through stone, what is wanted lies on the one side and what is missing on the other.
        cmd("fill -9 -60 3 9 -58 9 stone");
        cmd("fill -9 -60 -9 9 -58 -4 stone");
        cmd("fill -8 -60 5 8 -59 7 diamond_ore");
        for (int i = 0; i < ores.size(); i++) cmd("fill " + (i * 6 - 4) + " -60 -7 " + (i * 6 - 2) + " -59 -7 " + ores.get(i));
        set("nachschub", "werkzeuge", new java.util.ArrayList<>(List.of("minecraft:iron_pickaxe")));
        set("nachschub", "schwelle", 30.0);
        set("nachschub", "suchen", search);
        set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
        set("afkmining", "kisten", false);
        set("afkmining", "verlassen", true);
        turn("nachschub", true);
        turn("afkmining", true);
        boolean[] looked = new boolean[1];
        int before = deaths, diamonds = count("diamond");
        if (zombie) cmd("summon zombie 0 -60 -2 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
        if (name.equals("worn at once")) {
            // As after a long fight in which nobody had time to make a new one.
            sleep(60);
            cmd("clear @p iron_pickaxe");
            cmd("give @p iron_pickaxe[damage=242]");
        }
        long start = System.currentTimeMillis();
        boolean fresh = until(() -> {
            if (p() == null) return true;
            looked[0] |= fetchGoal() != null;
            for (int i = 0; i < 36; i++) {
                var s = p().getInventory().getItem(i);
                if (s.is(net.minecraft.world.item.Items.IRON_PICKAXE) && s.getMaxDamage() - s.getDamageValue() > 200) return true;
            }
            return !"null".equals(parked()) && Modules.SHELTER.closed();
        }, 200);
        boolean here = get(() -> p() != null);
        boolean rests = here && get(() -> !"null".equals(parked()));
        boolean good = here && deaths == before && fresh && rests != makes && looked[0] == looks;
        // With the new one it goes on with what is wanted.
        int then = here ? count("diamond") : 0;
        if (good && makes) good = until(() -> p().getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) > then, 60);
        check("fetch, " + name, good, String.format("%.0f s, searched %s, parked %s, diamonds %d, deaths %d", (System.currentTimeMillis() - start) / 1000.0, looked[0], here ? get(SelfTest::parked) : leftBecause(), then - diamonds, deaths - before));
        if (!here) rejoin();
        turn("afkmining", false);
    }

    /** Baritone swaps the pickaxe from the backpack with the sword in the first slot. */
    private void arm() throws Exception {
        reset();
        cmd("clear @p");
        cmd("gamerule doMobSpawning false");
        cmd("item replace entity @p hotbar.0 with iron_sword");
        cmd("item replace entity @p inventory.0 with iron_pickaxe");
        cmd("item replace entity @p inventory.1 with cooked_beef 32");
        cmd("item replace entity @p inventory.2 with cobblestone 64");
        cmd("fill 3 -62 -6 9 -58 6 stone");
        cmd("setblock 6 -60 0 iron_ore");
        sleep(10);
        set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:iron_ore")));
        set("afkmining", "kisten", false);
        turn("afkmining", true);
        boolean pick = until(() -> p() != null && p().getInventory().getItem(0).is(net.minecraft.world.item.Items.IRON_PICKAXE), 20);
        sleep(40);
        String bar = get(() -> {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 9; i++) b.append(p().getInventory().getItem(i)).append(' ');
            return b.toString();
        });
        check("the sword stays in the hotbar", pick && bar.contains("iron_sword") && bar.contains("iron_pickaxe"), "Baritone swapped " + pick + ": " + bar);
        turn("afkmining", false);
        cmd("fill 3 -60 -6 9 -58 6 air");
    }

    /** A witch where no way leads, in a dead end without room to dodge. */
    private void ledge() throws Exception {
        for (int round = 1; round <= 3; round++) {
            reset();
            equip(true);
            cmd("difficulty hard");
            cmd("gamerule doMobSpawning false");
            cmd("fill -2 -60 -2 2 -52 10 stone");
            cmd("fill 0 -60 0 0 -53 7 air");
            cmd("fill 0 -60 4 0 -57 7 stone");
            // Potions from a place that is never seen.
            boolean unseen = round == 3;
            if (unseen) cmd("fill 0 -56 4 0 -54 4 stone");
            cmd("tp @p 0.5 -60 0.5");
            sleep(10);
            turn("autofight", true);
            int before = deaths;
            cmd("summon witch 0.5 -56 5.5");
            float[] low = {20};
            boolean closed = false;
            for (int i = 0; i < 100; i++) {
                sleep(4);
                if (unseen && i % 12 == 5 && i < 60) cmd("damage @p 5 minecraft:indirect_magic by @e[type=witch,limit=1]");
                low[0] = Math.min(low[0], get(() -> p() == null ? 0 : p().getHealth()));
                closed |= get(() -> Modules.SHELTER.closed());
            }
            boolean dead = alive("witch") == 0;
            check("hides from the witch on the ledge or kills it " + round, (closed || dead) && low[0] > 6 && deaths == before, "closed " + closed + ", dead " + dead + ", lowest health " + low[0]);
            turn("autofight", false);
            cmd("kill @e[type=witch]");
        }
        cmd("difficulty normal");
        cmd("fill -2 -60 -2 2 -52 10 air");
    }

    /** Arrows that hit on the way to a wall on open ground, straight and across, from one and from three skeletons. */
    private void arrows() throws Exception {
        cmd("gamerule doMobSpawning false");
        String[] styles = {"straight", "across"};
        for (int count : new int[] {1, 3}) for (int style = 0; style < 2; style++) {
            int hits = 0, arrived = 0, runs = 0, rounds = Integer.getInteger("kyrox.selftest.rounds", 16);
            double lost = 0, ticks = 0;
            for (int round = 0; round < rounds; round++) {
                reset();
                equip(false);
                cmd("time set midnight");
                cmd("difficulty hard");
                // Behind the player as seen from the archers, and to the side.
                cmd(round % 2 == 0 ? "fill -2 -60 13 2 -57 13 stone" : "fill 13 -60 -2 13 -57 2 stone");
                cmd("effect give @p resistance 60 4 true");
                for (int i = 0; i < count; i++) cmd("summon skeleton " + (count == 1 ? 0 : 4 * i - 4) + ".5 -60 -9.5 {PersistenceRequired:1b,HandItems:[{id:\"minecraft:bow\"},{}]}");
                sleep(30);
                cmd("effect clear @p");
                cmd("effect give @p instant_health 1 10 true");
                sleep(8);
                int before = deaths, s = style;
                on(() -> {
                    m("autofight").enabled.value = true;
                });
                // Switching it on resets the run, so one tick later.
                sleep(2);
                on(() -> com.sxwxbxr.kyrox.modules.EscapeProbe.start(p(), s == 1));
                float seen = get(() -> p().getHealth());
                int t = 0;
                long began = System.currentTimeMillis();
                boolean ran = get(com.sxwxbxr.kyrox.modules.EscapeProbe::running);
                for (; ran && t < 200 && deaths == before; t++) {
                    sleep(1);
                    float now = get(() -> p() == null ? 0 : p().getHealth());
                    if (now < seen - 0.4) {
                        hits++;
                        lost += seen - now;
                    }
                    seen = now;
                    boolean running = get(com.sxwxbxr.kyrox.modules.EscapeProbe::running);
                    ran |= running;
                    if (!running) break;
                }
                if (ran) ticks += (System.currentTimeMillis() - began) / 50.0;
                if (ran) runs++;
                if (ran && t < 200 && deaths == before && get(() -> Targets.near(p(), 32, false, false, true).isEmpty())) arrived++;
                turn("autofight", false);
                on(Modules.SHELTER::reset);
            }
            LOG.info("SELFTEST arrows from {} {}: {} hits, {} health lost, {} ticks on average, out of sight {} of {}", count, styles[style], hits, lost, ticks / Math.max(1, runs), arrived, runs);
        }
        reset();
        cmd("time set noon");
        cmd("difficulty normal");
    }

    /** Own class, so that nothing of the mod is loaded when it is missing. */
    private static final class MekaFull {
        /** A pack may set another capacity. */
        static long points() {
            return mekanism.common.config.MekanismConfig.gear.mekaSuitBaseEnergyCapacity.get();
        }
    }

    /** With little health in a tunnel in front of a witch: around the corner when there is a safe way, else walls right here. */
    /** The MekaSuit with so much of its charge, in percent. */
    private void suit(double percent) {
        String[] parts = {"head", "helmet", "chest", "bodyarmor", "legs", "pants", "feet", "boots"};
        for (int i = 0; i < 8; i += 2)
            cmd("item replace entity @p armor." + parts[i] + " with mekanism:mekasuit_" + parts[i + 1] + "[mekanism:energy={energy_containers:[" + (long) (MekaFull.points() / 100.0 * percent) + "L]}]");
    }

    /** Needs Mekanism on both sides. */
    private void power() throws Exception {
        if (!net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            check("mekanism is there", false, "");
            return;
        }
        for (String way : List.of("full", "runs out", "charges", "charging stops", "empty all along")) {
            reset();
            equip(true);
            cmd("difficulty hard");
            cmd("gamerule doMobSpawning false");
            suit(way.equals("empty all along") ? 2 : 100);
            sleep(40);
            turn("autofight", true);
            sleep(10);
            int shown = get(() -> Modules.AUTO_FIGHT.charged()), before = deaths;
            float start = get(() -> p().getHealth());
            for (int i = 0; i < 3; i++) cmd("summon zombie " + (i * 2 - 2) + ".5 ~ 7.5 {PersistenceRequired:1b,HandItems:[{id:\"minecraft:iron_sword\",count:1},{}],Health:60f,attributes:[{id:\"minecraft:generic.max_health\",base:60}]}");
            float low = 20;
            int closed = -1, opened = -1, at = 0;
            double percent = 100;
            for (int i = 0; i < 60 && (opened < 0 || way.startsWith("empty")) && (i < 20 || !way.equals("full")); i++) {
                if (i == 8 && !way.equals("full") && !way.startsWith("empty")) suit(percent = 8);
                // A charger never pauses for two seconds, and a busy pack needs longer for each round here.
                for (int half = 0; half < 2; half++) {
                    if (i > 8 && way.startsWith("charg") && (way.equals("charges") || i < 16)) suit(percent = Math.min(100, percent + 0.5));
                    sleep(10);
                }
                low = Math.min(low, get(() -> p() == null ? 0 : p().getHealth()));
                boolean running = get(() -> Modules.SHELTER.running());
                if (closed < 0 && get(() -> Modules.SHELTER.closed())) {
                    closed = i;
                    cmd("kill @e[type=zombie]");
                }
                if (closed >= 0 && opened < 0 && !running) {
                    opened = i;
                    at = get(() -> Modules.AUTO_FIGHT.charged());
                }
            }
            String about = "shown " + shown + " %, health " + start + ", lowest " + low + ", closed after " + closed + " s, open after " + opened + " s at " + at + " %, deaths " + (deaths - before);
            boolean ok = switch (way) {
                case "full" -> shown == 100 && closed < 0 && low > 18;
                case "runs out", "charging stops" -> closed >= 7 && closed < 18 && opened > 0;
                case "charges" -> closed >= 7 && closed < 18 && opened > 0 && at >= 24;
                default -> shown < 5;
            };
            check("armour with power, " + way, ok && deaths == before, about);
            turn("autofight", false);
            on(Modules.SHELTER::reset);
            cmd("kill @e[type=zombie]");
        }
        suit(10);
        sleep(20);
        set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:stone")));
        on(() -> m("afkmining").enabled.value = true);
        sleep(10);
        check("no unattended mining below the reserve", !get(() -> m("afkmining").enabled.value) && get(() -> Modules.AUTO_FIGHT.uncharged()), "");
        for (String slot : List.of("head", "chest", "legs", "feet")) cmd("item replace entity @p armor." + slot + " with air");
        reset();
        cmd("difficulty normal");
    }

    /** Own class, so that nothing of the mod is loaded when it is missing. */
    private static final class AppliedNet {
        /** @return what the network behind this access point holds after filling up */
        static String fill(net.minecraft.world.level.block.entity.BlockEntity be, Map<net.minecraft.world.item.Item, Long> what) {
            if (!(be instanceof appeng.api.implementations.blockentities.IWirelessAccessPoint point)) return "no access point but " + be;
            var grid = point.getGrid();
            if (grid == null) return "no grid";
            var drive = (appeng.blockentity.storage.DriveBlockEntity) be.getLevel().getBlockEntity(new BlockPos(5, -48, 6));
            var cell = drive.getInternalInventory().getStackInSlot(0);
            String was = cell + " state " + drive.getCellStatus(0) + ", drive in this grid " + (drive.getMainNode().getGrid() == grid);
            if (cell.isEmpty()) drive.getInternalInventory().setItemDirect(0, appeng.core.definitions.AEItems.ITEM_CELL_64K.stack());
            long[] got = {0};
            var all = grid.getStorageService().getInventory();
            String before = all.getAvailableStacks().toString();
            for (var e : what.entrySet()) {
                var key = appeng.api.stacks.AEItemKey.of(e.getKey());
                long there = all.getAvailableStacks().get(key);
                if (there < e.getValue()) got[0] += all.insert(key, e.getValue() - there, appeng.api.config.Actionable.MODULATE, appeng.api.networking.security.IActionSource.empty());
            }
            return "cell " + was + ", inserted " + got[0] + ", active " + point.isActive() + ", powered " + grid.getEnergyService().isNetworkPowered() + ", before " + before + ", after " + all.getAvailableStacks().size() + " kinds";
        }
    }

    private static final class DraconicSuit {
        static net.minecraft.world.item.ItemStack make() {
            var s = new net.minecraft.world.item.ItemStack(com.brandon3055.draconicevolution.init.DEContent.CHESTPIECE_DRACONIC.get());
            try (var host = com.brandon3055.draconicevolution.api.capability.DECapabilities.getHost(s)) {
                var context = new com.brandon3055.draconicevolution.api.modules.lib.StackModuleContext(s, null, EquipmentSlot.CHEST);
                int x = 0;
                for (var module : List.of(com.brandon3055.draconicevolution.init.DEModules.DRACONIC_SHIELD_CONTROL.get(), com.brandon3055.draconicevolution.init.DEModules.DRACONIC_LARGE_SHIELD_CAPACITY.get(),
                        com.brandon3055.draconicevolution.init.DEModules.DRACONIC_ENERGY.get())) {
                    var e = module.createEntity();
                    e.setPos(x, 0);
                    x += module.getProperties().getWidth();
                    host.addModule(e, context);
                }
            }
            return s;
        }

        /** @return points and capacity as the server knows them */
        static double[] shield(net.minecraft.world.entity.player.Player p, double add) {
            var s = p.getItemBySlot(EquipmentSlot.CHEST);
            var op = new com.brandon3055.draconicevolution.api.modules.lib.StackModuleContext(s, p, EquipmentSlot.CHEST).getOpStorage();
            if (op != null) op.modifyEnergyStored(op.getMaxOPStored());
            try (var host = com.brandon3055.draconicevolution.api.capability.DECapabilities.getHost(s)) {
                var c = host.getEntitiesByType(com.brandon3055.draconicevolution.api.modules.ModuleTypes.SHIELD_CONTROLLER)
                        .map(e -> (com.brandon3055.draconicevolution.api.modules.entities.ShieldControlEntity) e).findAny().orElseThrow();
                if (add != 0) {
                    // Its own methods can only take points away.
                    var data = c.getClass().getDeclaredField("data");
                    data.setAccessible(true);
                    var points = data.getType().getField("shieldPoints");
                    points.setAccessible(true);
                    points.setDouble(data.get(c), Math.max(0, Math.min(c.getShieldCapacity(), points.getDouble(data.get(c)) + add)));
                    c.subtractShieldPoints(0.001);
                }
                return new double[] {c.getShieldPoints(), c.getShieldCapacity()};
            } catch (ReflectiveOperationException x) {
                throw new IllegalStateException(x);
            }
        }
    }

    private static double[] shieldOnServer(double add) {
        var server = MC().getSingleplayerServer();
        return server.submit(() -> DraconicSuit.shield(server.getPlayerList().getPlayers().get(0), add)).join();
    }

    /** Needs Draconic Evolution and the single player world. */
    private void draconic() throws Exception {
        reset();
        equip(true);
        cmd("difficulty hard");
        cmd("gamerule doMobSpawning false");
        var server = MC().getSingleplayerServer();
        server.submit(() -> server.getPlayerList().getPlayers().get(0).setItemSlot(EquipmentSlot.CHEST, DraconicSuit.make())).join();
        sleep(60);
        double[] there = shieldOnServer(1000);
        sleep(20);
        there = shieldOnServer(0);
        turn("autofight", true);
        sleep(10);
        int shown = get(() -> Modules.AUTO_FIGHT.charged());
        check("reads the Draconic shield", there[1] > 0 && Math.abs(shown - 100 * Math.min(1, there[0] / there[1])) <= 3, "server " + there[0] + " of " + there[1] + ", client " + shown + " %");
        cmd("summon zombie ~ ~ ~6 {PersistenceRequired:1b,HandItems:[{id:\"minecraft:iron_sword\",count:1},{}]}");
        until(() -> alive0("zombie") > 0, 5);
        until(() -> alive0("zombie") == 0, 30);
        check("fights on with a full shield", alive("zombie") == 0 && !get(() -> Modules.SHELTER.running()), "shield " + shieldOnServer(0)[0] + ", health " + get(() -> p().getHealth()) + ", " + get(() -> Modules.AUTO_FIGHT.status()) + ", " + alive("zombie") + " left at " + get(() -> { for (Entity e : MC().level.entitiesForRendering()) if (e instanceof net.minecraft.world.entity.monster.Zombie) return e.blockPosition() + " health " + ((LivingEntity) e).getHealth(); return "-"; }) + ", player at " + get(() -> p().blockPosition()));
        int before = deaths;
        shieldOnServer(-there[1] * 0.95);
        for (int i = 0; i < 2; i++) cmd("summon zombie ~" + (i * 2 - 1) + " ~ ~6 {PersistenceRequired:1b,HandItems:[{id:\"minecraft:iron_sword\",count:1},{}],Health:100f,attributes:[{id:\"minecraft:generic.max_health\",base:100}]}");
        boolean hidden = until(() -> Modules.SHELTER.closed(), 10);
        check("cover when the shield runs out", hidden && deaths == before, "shield " + shieldOnServer(0)[0] + ", client " + get(() -> Modules.AUTO_FIGHT.charged()) + " %, " + get(() -> Modules.AUTO_FIGHT.status()));
        turn("autofight", false);
        on(Modules.SHELTER::reset);
        cmd("kill @e[type=zombie]");
        cmd("item replace entity @p armor.chest with air");
        reset();
        cmd("difficulty normal");
    }

    /** New pickaxes from Refined Storage and AE2 over their wireless terminals; both networks are built from commands. */
    private void network() throws Exception {
        cmd("recipe give @p *");
        reset();
        // Above the area that every scene clears.
        String stock = "{Items:[{Slot:0b,id:\"minecraft:iron_ingot\",count:9},{Slot:1b,id:\"minecraft:stick\",count:6},{Slot:2b,id:\"minecraft:crafting_table\",count:1}]}";
        cmd("setblock 4 -48 2 refinedstorage:creative_controller");
        cmd("setblock 5 -48 2 refinedstorage:external_storage[direction=east]");
        cmd("setblock 6 -48 2 chest" + stock);
        // Which way round it has to stand is not documented, one of the two fits.
        cmd("setblock 4 -47 2 refinedstorage:wireless_transmitter[direction=down]");
        cmd("setblock 3 -48 2 refinedstorage:wireless_transmitter[direction=west]");
        sleep(60);
        for (String at : List.of("4,-47,2", "3,-48,2"))
            restock("from Refined Storage, transmitter at " + at, true, null, List.of("refinedstorage:creative_wireless_grid[refinedstorage:network_location={dimension:\"minecraft:overworld\",pos:[I;" + at + "]}]"), "refinedstorage:creative_wireless_grid 1");
        cmd("fill 3 -48 2 6 -47 2 air");
        cmd("setblock 4 -48 6 ae2:creative_energy_cell");
        cmd("setblock 5 -48 6 ae2:drive{inv:[{Slot:0,id:\"ae2:item_storage_cell_64k\",count:1,components:{\"ae2:storage_cell_inv\":[{\"#\":9L,\"#t\":\"ae2:i\",id:\"minecraft:iron_ingot\"},"
                + "{\"#\":6L,\"#t\":\"ae2:i\",id:\"minecraft:stick\"},{\"#\":1L,\"#t\":\"ae2:i\",id:\"minecraft:crafting_table\"}]}}]}");
        cmd("setblock 4 -47 6 ae2:wireless_access_point[facing=up]");
        cmd("setblock 3 -48 6 ae2:wireless_access_point[facing=west]");
        sleep(100);
        var server = MC().getSingleplayerServer();
        for (BlockPos at : List.of(new BlockPos(4, -47, 6), new BlockPos(3, -48, 6)))
            LOG.info("SELFTEST AE2 at {}: {}", at, server.submit(() -> AppliedNet.fill(server.overworld().getBlockEntity(at), Map.of(net.minecraft.world.item.Items.IRON_INGOT, 9L, net.minecraft.world.item.Items.STICK, 6L, net.minecraft.world.item.Items.CRAFTING_TABLE, 1L))).join());
        for (String at : List.of("4,-47,6", "3,-48,6"))
            restock("from AE2, access point at " + at, true, null, List.of("ae2:wireless_crafting_terminal[ae2:wireless_link_target={dimension:\"minecraft:overworld\",pos:[I;" + at + "]},ae2:stored_energy=1000000d]"), "ae2:wireless_crafting_terminal 1");
        cmd("fill 3 -48 6 6 -47 6 air");
    }

    /** Two archers out of reach behind pillars, so that now one and now the other is out of sight. */
    private void pair() throws Exception {
        for (int round = 0; round < 6; round++) {
            reset();
            equip(true);
            cmd("difficulty hard");
            cmd("gamerule doMobSpawning false");
            cmd("fill -20 -64 -20 22 -56 20 stone");
            cmd("fill -7 -60 -9 7 -57 8 air");
            cmd("fill -7 -63 -4 7 -61 -2 air");
            for (int x = -6 + round % 2; x <= 6; x += 3) cmd("fill " + x + " -63 -3 " + x + " -57 -3 stone");
            cmd("fill 7 -60 8 20 -59 8 air");
            cmd("tp @p 0.5 -60 1.5");
            sleep(20);
            set("autofight", "weglaufen", true);
            int before = deaths;
            for (double x : new double[] {-1.5, 2.5}) cmd("summon skeleton " + x + " -60 -6.5 {PersistenceRequired:1b,HandItems:[{id:\"minecraft:bow\",count:1},{}],ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\",count:1}]}");
            turn("autofight", true);
            float low = 20;
            int closed = -1;
            for (int i = 0; i < 100 && closed < 0 && deaths == before; i++) {
                sleep(4);
                low = Math.min(low, get(() -> p() == null ? 0 : p().getHealth()));
                if (get(() -> Modules.SHELTER.closed())) closed = i / 5;
            }
            check("hides from two archers " + round, deaths == before && low > 6, "closed after " + closed + " s, lowest " + low + ", at " + get(() -> p().blockPosition().toShortString()));
            turn("autofight", false);
            on(Modules.SHELTER::reset);
            cmd("kill @e[type=skeleton]");
        }
        reset();
        cmd("fill -20 -64 -20 22 -61 20 grass_block");
        cmd("difficulty normal");
    }

    private void flee() throws Exception {
        for (String way : List.of("open", "open", "closed", "lava", "drop")) {
            reset();
            equip(true);
            cmd("difficulty hard");
            cmd("gamerule doMobSpawning false");
            cmd("item replace entity @p hotbar.4 with air");
            cmd("fill -20 -61 -20 22 -56 20 stone");
            cmd("fill 0 -60 -8 0 -59 8 air");
            cmd("fill 0 -60 8 20 -59 8 air");
            if (way.equals("closed")) cmd("fill 0 -60 3 0 -59 3 stone");
            if (way.equals("lava")) cmd("fill 0 -61 4 0 -61 5 lava");
            if (way.equals("drop")) cmd("fill 0 -64 4 0 -61 5 air");
            cmd("tp @p 0.5 -60 0.5");
            sleep(20);
            cmd("damage @p 11 minecraft:generic_kill");
            sleep(3);
            set("autofight", "weglaufen", true);
            int before = deaths;
            float start = get(() -> p().getHealth());
            cmd("summon witch 0.5 -60 -5.5 {PersistenceRequired:1b}");
            turn("autofight", true);
            float low = 20;
            double far = 0;
            boolean closed = false;
            for (int i = 0; i < 75; i++) {
                sleep(4);
                float now = get(() -> p() == null ? 0 : p().getHealth());
                low = Math.min(low, now);
                if (!closed && get(() -> Modules.SHELTER.closed())) {
                    closed = true;
                    far = get(() -> p().position().distanceTo(new Vec3(0.5, -60, 0.5)));
                }
            }
            boolean ran = far > 8;
            check("flees from the witch, way " + way, deaths == before && closed && ran == way.equals("open"), "health " + start + ", lowest " + low + ", closed " + closed + " " + far + " blocks away, deaths " + (deaths - before));
            turn("autofight", false);
            on(Modules.SHELTER::reset);
            cmd("kill @e[type=witch]");
        }
        reset();
        cmd("fill -20 -64 -20 22 -61 20 grass_block");
        cmd("difficulty normal");
    }

    /** Twelve witches one after the other on open ground, on hard and with iron armour. */
    private void witch() throws Exception {
        cmd("gamerule doMobSpawning false");
        int won = 0, hidden = 0;
        double time = 0, lost = 0;
        float worst = 20;
        for (int round = 0; round < 12; round++) {
            reset();
            cmd("difficulty hard");
            equip(true);
            cmd("item replace entity @p hotbar.0 with iron_sword");
            cmd("item replace entity @p hotbar.4 with air");
            sleep(5);
            turn("autofight", true);
            int before = deaths;
            double angle = round * Math.PI / 6;
            cmd(String.format(java.util.Locale.ROOT, "summon witch %.1f -60 %.1f {PersistenceRequired:1b}", 0.5 + 8 * Math.cos(angle), 0.5 + 8 * Math.sin(angle)));
            sleep(3);
            long start = System.currentTimeMillis();
            float low = 20, seen = 20, sum = 0;
            boolean closed = false, dead = false;
            while (!dead && deaths == before && System.currentTimeMillis() - start < 15000) {
                Thread.sleep(50);
                float now = get(() -> p() == null ? 0 : p().getHealth());
                sum += Math.max(0, seen - now);
                seen = now;
                low = Math.min(low, now);
                closed |= get(() -> Modules.SHELTER.running());
                dead = alive("witch") == 0;
            }
            if (dead && deaths == before) won++;
            if (closed) hidden++;
            time += (System.currentTimeMillis() - start) / 1000.0;
            lost += sum;
            worst = Math.min(worst, deaths > before ? 0 : low);
            LOG.info("SELFTEST witch {}: dead {}, {} s, lost {}, lowest {}, shelter {}, died {}", round, dead, (System.currentTimeMillis() - start) / 1000.0, sum, low, closed, deaths - before);
            turn("autofight", false);
            on(Modules.SHELTER::reset);
        }
        LOG.info("SELFTEST witch sum: {} of 12 killed within 15 s, {} s each, health lost {} each, lowest {}, sheltered {}", won, time / 12, lost / 12, worst, hidden);
        cmd("difficulty normal");
    }

    private static final List<String> SCENES = List.of("witch above", "witch 7 blocks", "witch behind a corner", "skeleton above", "witch and zombie", "witch below");

    /** One of the scenes, cut into the rock at the player in one of four directions. */
    private static void scene(int which) {
        BlockPos at = get(() -> p().blockPosition());
        Direction to = Direction.from2DDataValue(DICE.nextInt(4)), side = to.getClockWise();
        // Rebuilt from the ATM10 run: a stair down with two blocks still in the way, the player on the edge between two cells.
        if (which == 5) {
            cut(at, to, side, -2, 5, -2, 2, -5, 3, "deepslate");
            int[][] open = {{-1, 1, 2}, {0, 0, 1}, {1, 0, 1}, {2, -1, 0}, {3, -3, -1}};
            for (int[] o : open) cut(at, to, side, o[0], o[0], 0, 0, o[1], o[2], "air");
            cmd(String.format(java.util.Locale.ROOT, "tp @p %.2f %d %.2f", at.getX() + 0.5 + 0.49 * to.getStepX(), at.getY(), at.getZ() + 0.5 + 0.49 * to.getStepZ()));
            BlockPos w = at.relative(to, 3).below(3);
            cmd("summon witch " + w.getX() + " " + w.getY() + " " + w.getZ() + " {PersistenceRequired:1b}");
            return;
        }
        boolean above = which == 0 || which == 3, corner = which == 2;
        cut(at, to, side, 0, corner ? 4 : 8, corner ? 0 : -1, corner ? 0 : 1, -1, -1, "stone");
        cut(at, to, side, 0, corner ? 4 : 8, corner ? 0 : -1, corner ? 0 : 1, 0, above ? 6 : 2, "air");
        if (above) cut(at, to, side, 5, 8, -1, 1, 0, 3, "stone");
        if (corner) cut(at, to, side, 4, 4, 0, 5, -1, -1, "stone");
        if (corner) cut(at, to, side, 4, 4, 0, 5, 0, 2, "air");
        BlockPos mob = corner ? at.relative(to, 4).relative(side, 4) : at.relative(to, above ? 6 : 7).above(above ? 4 : 0);
        String pos = " " + mob.getX() + " " + mob.getY() + " " + mob.getZ() + " ";
        cmd(which == 3 ? "summon skeleton" + pos + "{PersistenceRequired:1b,HandItems:[{id:\"minecraft:bow\"},{}]}" : "summon witch" + pos + "{PersistenceRequired:1b}");
        if (which == 4) cmd("summon zombie" + pos + "{PersistenceRequired:1b}");
    }

    private static void cut(BlockPos at, Direction to, Direction side, int f0, int f1, int s0, int s1, int h0, int h1, String block) {
        BlockPos a = at.relative(to, f0).relative(side, s0).above(h0), b = at.relative(to, f1).relative(side, s1).above(h1);
        cmd("fill " + a.getX() + " " + a.getY() + " " + a.getZ() + " " + b.getX() + " " + b.getY() + " " + b.getZ() + " " + block);
    }

    private void minerAt(int place) throws Exception {
        List<String> wanted = new java.util.ArrayList<>();
        for (String o : List.of("iron", "gold", "copper", "coal", "diamond", "emerald", "redstone", "lapis")) wanted.addAll(List.of("minecraft:" + o + "_ore", "minecraft:deepslate_" + o + "_ore"));
        set("abbauen", "bloecke", wanted);
        set("bunker", "tempo", 4.0);
        turn("criticals", true);
        supply(place, true, false, false);
        on(() -> m("afkmining").enabled.value = true);
        sleep(200);
    }

    /** Unattended mining from the middle of natural caves full of water, first the two where long runs got stuck. */
    private void wet() throws Exception {
        cmd("gamerule doMobSpawning false");
        cmd("gamerule keepInventory true");
        int first = Integer.getInteger("kyrox.selftest.place", 100), places = Integer.getInteger("kyrox.selftest.places", 10), good = 0;
        String[] stuck = {"1080415.5 -31 14.5", "1110418.5 15 -11.5"};
        for (int i = 0; i < places + 2; i++) {
            if (get(() -> p() == null)) rejoin();
            turn("afkmining", false);
            on(Modules.SHELTER::reset);
            boolean known = i < 2;
            minerAt(known ? i == 0 ? 3600 : 3700 : first + i);
            turn("afkmining", false);
            on(Modules.SHELTER::reset);
            String how = "as it was";
            if (known) cmd("tp @p " + stuck[i]);
            else {
                // Below the feet, up to the head and over the head.
                int top = i % 3 * 2;
                BlockPos at = get(() -> p().blockPosition());
                how = "water up to " + top;
                for (String air : List.of("air", "cave_air")) for (int x = -24; x < 24; x += 24)
                    cmd("fill " + (at.getX() + x) + " " + (at.getY() - 8) + " " + (at.getZ() - 24) + " " + (at.getX() + x + 23) + " " + (at.getY() + top) + " " + (at.getZ() + 24) + " water replace " + air);
            }
            sleep(60);
            // What an earlier run left there would count as mined.
            cmd("kill @e[type=item]");
            sleep(10);
            String place = get(() -> p().blockPosition().toShortString());
            int before = deaths, had = get(SelfTest::ores), wet = 0, ticks = 0;
            float low = 20;
            int air = 300;
            long start = System.currentTimeMillis();
            on(() -> m("afkmining").enabled.value = true);
            String end = "time";
            while (System.currentTimeMillis() - start < 120000) {
                Thread.sleep(500);
                double[] now = get(() -> p() == null ? null : new double[] {p().isInWater() ? 1 : 0, p().getHealth(), p().getAirSupply(), ores(), "null".equals(parked()) && m("afkmining").enabled.value ? 1 : 0});
                if (now == null) { end = "left: " + leftBecause(); break; }
                ticks++;
                wet += (int) now[0];
                low = Math.min(low, (float) now[1]);
                air = Math.min(air, (int) now[2]);
                if (deaths > before) { end = "died"; break; }
                if (now[4] == 0) { end = "stopped: " + get(SelfTest::parked); break; }
                if (now[0] == 0 && now[3] - had >= 25 && System.currentTimeMillis() - start > 40000) { end = "works dry"; break; }
            }
            boolean here = get(() -> p() != null);
            int got = here ? get(SelfTest::ores) - had : -1;
            // Taking ores from the water without ever getting out is what ended the long runs.
            boolean ok = here && got >= 25 && 100 * wet / Math.max(1, ticks) < 90 && (end.equals("works dry") || end.equals("time"));
            if (ok) good++;
            check("wet cave " + i, ok, String.format("%s, %s, %s, %.0f s, ores %d, in water %d %%, lowest health %.1f, least air %d, then at %s: %s", place, how, end, (System.currentTimeMillis() - start) / 1000.0, got, 100 * wet / Math.max(1, ticks), low, air,
                    here ? get(() -> p().blockPosition().toShortString()) : "-", here ? get(() -> BaritoneLink.describe()).replaceAll("(goal .{90}).*", "$1") : ""));
        }
        LOG.info("SELFTEST wet sum: {} of {}", good, places + 2);
        turn("afkmining", false);
    }

    /** Attackers out of reach in the middle of unattended mining, on hard, every scene at ten places. */
    private void snipe(boolean weak, int... only) throws Exception {
        set("autofight", "weglaufen", !"false".equals(System.getProperty("kyrox.selftest.run")));
        String name = weak ? "weak " : "snipe ";
        cmd("gamerule doMobSpawning false");
        int[] good = new int[SCENES.size()], hidden = new int[SCENES.size()], killed = new int[SCENES.size()], tries = new int[SCENES.size()];
        float[] lowest = new float[SCENES.size()];
        java.util.Arrays.fill(lowest, 20);
        int first = Integer.getInteger("kyrox.selftest.place", 100);
        for (int place = 0; place < Integer.getInteger("kyrox.selftest.places", 10); place++) {
            minerAt(first + place);
            for (int i : only.length > 0 ? only : java.util.stream.IntStream.range(0, SCENES.size()).toArray()) {
                int before = deaths, scene = i;
                // Parked or switched off it would be no test: elsewhere again.
                if (get(() -> p() == null || !m("afkmining").enabled.value) || !"null".equals(get(SelfTest::parked))) {
                    turn("afkmining", false);
                    on(Modules.SHELTER::reset);
                    minerAt(first + 1000 + 10 * place + i);
                }
                cmd("effect give @p instant_health 1 5 true");
                if (!weak) cmd("effect give @p saturation 1 10 true");
                cmd("item replace entity @p hotbar.6 with cobblestone 64");
                sleep(10);
                if (weak) cmd("damage @p 10 minecraft:generic_kill");
                String where = get(() -> p().blockPosition().toShortString());
                scene(i);
                float low = 20;
                boolean closed = false, left = false;
                long start = System.currentTimeMillis();
                double dead = -1;
                for (int t = 0; t < 150 && !left && deaths == before; t++) {
                    Thread.sleep(200);
                    float[] now = get(() -> p() == null ? new float[] {-1, 0, 0} : new float[] {p().getHealth(), Modules.SHELTER.closed() ? 1 : 0, m("afkmining").enabled.value ? 1 : 0});
                    left = now[0] < 0 || now[2] == 0;
                    if (!left) low = Math.min(low, now[0]);
                    closed |= now[1] == 1;
                    if (!left && dead < 0 && t > 5 && alive(scene == 3 ? "skeleton" : "witch") == 0) dead = (System.currentTimeMillis() - start) / 1000.0;
                    // Five more seconds for what still flies or poisons.
                    if (dead >= 0 && System.currentTimeMillis() - start > dead * 1000 + 5000) break;
                }
                if (dead >= 0) killed[i]++;
                boolean died = deaths > before;
                tries[i]++;
                if (closed) hidden[i]++;
                if (!died && !left) good[i]++;
                lowest[i] = Math.min(lowest[i], died ? 0 : low);
                check(name + SCENES.get(scene) + " place " + place, !died && !left, "lowest health " + low + ", shelter " + closed + ", left " + left + ", died " + died + ", killed after " + dead + " s, parked " + get(SelfTest::parked) + ", at " + where);
                if (get(() -> p() == null)) rejoin();
                cmd("kill @e[type=witch]");
                cmd("kill @e[type=skeleton]");
                cmd("kill @e[type=zombie]");
                until(() -> !Modules.SHELTER.running(), 15);
                if (died || left) {
                    turn("afkmining", false);
                    on(Modules.SHELTER::reset);
                }
            }
            turn("afkmining", false);
        }
        for (int i = 0; i < SCENES.size(); i++) LOG.info("SELFTEST {}sum {}: {} of {} without death or leaving, killed {}, hidden {}, lowest health {}", name, SCENES.get(i), good[i], tries[i], killed[i], hidden[i], lowest[i]);
    }

    /** Leaves because of danger and comes back while the witch is still there. */
    private void back() throws Exception {
        cmd("gamerule doMobSpawning false");
        int first = Integer.getInteger("kyrox.selftest.place", 100) + 50;
        for (int round = 0; round < 3; round++) {
            minerAt(first + round);
            scene(1);
            int before = deaths;
            set("afkmining", "trennen", 16.0);
            cmd("damage @p 9 minecraft:indirect_magic");
            boolean left = until(() -> p() == null, 20);
            set("afkmining", "trennen", 4.0);
            check("leaves in danger " + round, left, "");
            if (left) rejoin();
            // With a big pack the world takes a minute to load, and all that time the player stands there on the server.
            int loading = deaths - before;
            float met = get(() -> p().getHealth());
            // A potion already in the air still splashes through the wall, then it no longer counts as closed.
            boolean closed = until(() -> Modules.SHELTER.running() || Modules.SHELTER.closed(), 15);
            sleep(200);
            check("covers itself when back " + round, closed && deaths == before, "closed " + closed + ", deaths " + (deaths - before) + " (" + loading + " while loading), health " + met + " -> " + get(() -> p().getHealth()));
            cmd("kill @e[type=witch]");
            turn("afkmining", false);
            on(Modules.SHELTER::reset);
        }
    }

    /** Under water during unattended mining: a deep shaft, a way around a corner and a chamber without a way out. */
    /** A burning crater without an enemy. */
    private void fire() throws Exception {
        for (int round = 0; round < 3; round++) {
            reset();
            equip(true);
            cmd("effect clear @p");
            turn("autofight", true);
            cmd("fill -3 -61 -3 3 -61 3 netherrack");
            cmd("fill -3 -60 -3 3 -60 3 fire");
            sleep(60);
            boolean near = get(() -> p().level().getBlockStates(p().getBoundingBox().inflate(0.4, 0, 0.4)).anyMatch(b -> b.is(net.minecraft.tags.BlockTags.FIRE)));
            boolean burns = !until(() -> !p().isOnFire(), 10);
            check("hits out the fire " + round, !near && !burns, "health " + get(() -> p().getHealth()));
            turn("autofight", false);
        }
        cmd("fill -3 -61 -3 3 -61 3 grass_block");
    }

    /** An ore above a flooded gallery: Baritone wants to put a block where the player swims. */
    private void flooded() throws Exception {
        for (int round = 0; round < 8; round++) {
            reset();
            equip(true);
            cmd("gamerule doMobSpawning false");
            cmd("give @p cobblestone 128");
            cmd("fill -12 -61 -12 12 -45 12 stone");
            int deep = round % 4;
            cmd("fill -4 -60 0 2 " + (deep == 0 ? -60 : -59) + " 0 water");
            if (deep == 2) cmd("fill 2 -60 -2 2 -59 2 water");
            if (deep == 3) { cmd("fill 1 -60 0 1 -56 0 water"); cmd("fill -4 -58 0 -3 -57 0 air"); }
            else cmd("fill -4 -58 0 2 -58 0 air");
            cmd("setblock 1 -56 1 diamond_ore");
            cmd("setblock 2 -55 1 diamond_ore");
            cmd("tp @p 1.5 -60 0.5");
            sleep(5);
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
            set("afkmining", "kisten", false);
            turn("afkmining", true);
            long start = System.currentTimeMillis();
            boolean got = until(() -> p() == null || p().getInventory().countItem(net.minecraft.world.item.Items.DIAMOND) >= 2, 100) && get(() -> p() != null);
            check("mines above a flooded gallery " + round, got, (System.currentTimeMillis() - start) / 1000 + " s, " + get(() -> p() == null ? "gone" : BaritoneLink.describe() + " at " + p().blockPosition().toShortString()));
            if (get(() -> p() == null)) return;
            turn("afkmining", false);
        }
        cmd("fill -12 -60 -12 12 -45 12 air");
    }

    private void dive() throws Exception {
        String[][] places = {
            {"shaft", "fill 0 -60 0 0 -49 0 water"},
            {"around a corner", "fill 0 -60 0 5 -59 0 water", "fill 5 -60 0 5 -49 0 water"},
            {"closed chamber", "fill 0 -60 0 0 -59 0 water"},
            {"closed chamber beside a witch", "fill 0 -60 0 0 -59 0 water", "fill 3 -60 0 3 -59 0 air", "fill 1 -59 0 2 -59 0 glass", "summon witch 3.5 -60 0.5 {PersistenceRequired:1b}"}};
        for (String[] place : places) {
            reset();
            equip(true);
            cmd("gamerule doMobSpawning false");
            cmd("fill -8 -61 -8 8 -45 8 stone");
            cmd("fill -8 -48 -8 8 -45 8 air");
            if (place[0].startsWith("closed")) cmd("fill -8 -56 -8 8 -45 8 air");
            for (int i = 1; i < place.length; i++) cmd(place[i]);
            cmd("tp @p 0.5 -60 0.5");
            sleep(5);
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
            set("afkmining", "kisten", false);
            int before = deaths;
            turn("afkmining", true);
            // Without a job Baritone does nothing against the water.
            on(BaritoneLink::stop);
            float[] low = {20, 300};
            boolean dived = until(() -> p() == null || p().getAirSupply() < 240, 15);
            boolean up = until(() -> {
                if (p() == null) return true;
                low[0] = Math.min(low[0], p().getHealth());
                low[1] = Math.min(low[1], p().getAirSupply());
                return p().getAirSupply() >= 280;
            }, 40) && get(() -> p() != null);
            check("comes up for air, " + place[0], dived && up && low[0] >= (place[0].endsWith("witch") ? 10 : 20) && deaths == before, String.format("dived %s, lowest air %.0f, lowest health %.1f, at %s", dived, low[1], low[0], get(() -> p() == null ? "left: " + MC().screen : p().blockPosition().toShortString())));
            if (get(() -> p() == null)) return;
            turn("afkmining", false);
        }
        cmd("fill -8 -60 -8 8 -45 8 air");
    }

    /** Close to the base: up for air only through what is beside it, and nothing is put down while Baritone builds. */
    private void rim() throws Exception {
        String[] marks = {"ecke1", "6 -60 -3 overworld", "ecke2", "12 -57 3 overworld"};
        for (int x : new int[] {3, 9}) {
            boolean in = x == 9;
            plain(marks);
            equip(true);
            cmd("fill -8 -61 -8 20 -57 8 stone");
            cmd("fill " + x + " -60 0 " + x + " -59 0 water");
            cmd("tp @p " + x + ".5 -60 0.5");
            sleep(5);
            for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
            set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:diamond_ore")));
            set("afkmining", "verlassen", false);
            turn("afkmining", true);
            boolean dived = until(() -> p().getAirSupply() < 240, 15);
            boolean up = until(() -> p().getAirSupply() >= 280, in ? 8 : 40);
            boolean whole = get(() -> BlockPos.betweenClosedStream(5, -61, -4, 13, -57, 4).filter(at -> at.getX() != x || at.getZ() != 0 || at.getY() > -59 || at.getY() < -60).noneMatch(at -> MC().level.getBlockState(at).isAir()));
            check("short of breath " + (in ? "in the base: digs nothing" : "beside the base: digs up, the base stays whole"), dived && up != in && whole && get(() -> p().isAlive()), "dived " + dived + ", up " + up + ", whole " + whole + ", at " + get(() -> p().blockPosition().toShortString()));
            turn("afkmining", false);
            set("afkmining", "verlassen", true);
            cmd("tp @p 0.5 -50 0.5");
        }
        plain(marks);
        cmd("give @p cobblestone 8");
        cmd("tp @p 0.5 -60 6.5");
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], marks[i + 1]);
        set("ziel", "ziel", "60 -60 60");
        sleep(5);
        for (boolean builds : new boolean[] {true, false}) {
            BlockPos ground = new BlockPos(0, -61, 8);
            on(() -> Modules.run("ziel", p()));
            sleep(3);
            String result = get(() -> {
                var input = baritone.api.BaritoneAPI.getProvider().getPrimaryBaritone().getInputOverrideHandler();
                input.setInputForceState(baritone.api.utils.input.Input.CLICK_RIGHT, builds);
                p().getInventory().selected = p().getInventory().findSlotMatchingItem(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COBBLESTONE));
                var done = MC().gameMode.useItemOn(p(), net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ground), net.minecraft.core.Direction.UP, ground, false));
                input.setInputForceState(baritone.api.utils.input.Input.CLICK_RIGHT, false);
                return done + " " + MC().level.getBlockState(ground.above()).isAir();
            });
            on(() -> Modules.run("stopp", p()));
            sleep(5);
            check(builds ? "Baritone puts nothing down around the base" : "the own table still can be put there", result.endsWith(String.valueOf(builds)), result);
        }
        cmd("fill -8 -60 -8 20 -50 8 air");
        for (int i = 0; i < marks.length; i += 2) set("heimkehr", marks[i], "");
    }

    /** Files that the delivered versions have written: the marks, settings and keys are still there and the base is found at once. */
    private void upgrade() throws Exception {
        String here = get(() -> Worlds.id(MC())), id = "00000000000000b1";
        byte[] now = java.nio.file.Files.readAllBytes(Modules.FILE);
        reset();
        cmd("setblock 14 -60 -2 chest[facing=west]");
        cmd("setblock 9 -60 3 crafting_table");
        on(() -> {
            m("heimkehr").key.setKey(com.mojang.blaze3d.platform.InputConstants.getKey("key.keyboard.h"));
            MC().options.save();
        });
        for (String from : List.of("p1", "p2")) {
            on(() -> Modules.enter(null));
            for (String name : List.of("kyrox.properties", "kyrox-welt-WORLD.properties", "kyrox-profil-1.properties")) try (var in = SelfTest.class.getResourceAsStream("/old/" + from + "/" + name.replace(".properties", ".txt"))) {
                java.nio.file.Files.copy(in, Modules.FILE.resolveSibling(name.replace("WORLD", id)), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            on(Modules::load);
            on(() -> Modules.enter(id));
            on(() -> MC().options.load());
            surveyed();
            String base = get(() -> String.valueOf(Modules.HOME.base())), found = get(() -> Modules.HOME.survey.all().toString());
            check("the marks of " + from + " hold and the base is found", base.contains("6 -62 -5 16 -55 5") && get(() -> Modules.HOME.incomplete() == null) && found.contains("CHESTS") && found.contains("TABLE"), base + ", " + get(() -> Modules.HOME.incomplete()) + ", " + found);
            check("the settings of " + from + " hold", value("heimkehr", "start").equals("3 -60 0 overworld") && value("heimkehr", "essen").equals(48.0) && value("beschaffen", "rest").equals(30.0) && value("afkmining", "trennen").equals(7.0) && get(() -> m("fullbright").active() && m("heimkehr").enabled.value), "");
            check("the key stays", get(() -> m("heimkehr").key.saveString()).equals("key.keyboard.h"), get(() -> m("heimkehr").key.saveString()));
            on(Modules::save);
            String kept = java.nio.file.Files.readString(Modules.FILE.resolveSibling("kyrox-welt-" + id + ".properties"));
            check("old marks stay in the file", kept.contains("heimkehr.lager1") && kept.contains("heimkehr.feld1"), "");
            set("heimkehr", "essen", 32.0);
            on(() -> m("fullbright").enabled.value = false);
            boolean loaded = get(() -> Modules.apply(Modules.read(Modules.profile("1"))));
            check("a profile of " + from + " loads and leaves the marks alone", loaded && value("heimkehr", "essen").equals(48.0) && get(() -> m("fullbright").active()) && base.equals(get(() -> String.valueOf(Modules.HOME.base()))), "");
            for (var page : MenuScreen.Page.values()) {
                on(() -> {
                    MenuScreen menu = new MenuScreen();
                    MC().setScreen(menu);
                    menu.show(page);
                });
                sleep(10);
                shot("upgrade-" + from + "-" + page.name().toLowerCase());
            }
            on(() -> MC().setScreen(null));
        }
        on(() -> Modules.enter(null));
        java.nio.file.Files.write(Modules.FILE, now);
        java.nio.file.Files.deleteIfExists(Modules.profile("1"));
        try (var all = java.nio.file.Files.list(Modules.FILE.getParent())) {
            for (var f : all.toList()) if (f.getFileName().toString().contains(id)) java.nio.file.Files.delete(f);
        }
        on(Modules::load);
        on(() -> Modules.enter(here));
        on(() -> {
            m("heimkehr").key.setKey(com.mojang.blaze3d.platform.InputConstants.UNKNOWN);
            MC().options.save();
        });
    }

    private static Object fetchGoal() {
        try {
            var f = com.sxwxbxr.kyrox.modules.Restock.class.getDeclaredField("goal");
            f.setAccessible(true);
            return f.get(Modules.RESTOCK);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Parked with a witch, a creeper, a skeleton and a zombie outside, new ones every minute. */
    private void besieged(int minutes) throws Exception {
        set("afkmining", "verlassen", true);
        mineNothing();
        cmd("time set midnight");
        boolean shut = until(() -> MC().player == null || Modules.SHELTER.closed(), 60);
        int before = deaths, waves = 0, open = 0, ticks = 0;
        float low = 20;
        long end = System.currentTimeMillis() + minutes * 60000L, next = 0;
        boolean left = false;
        while (shut && System.currentTimeMillis() < end && deaths == before) {
            if (System.currentTimeMillis() > next) {
                next = System.currentTimeMillis() + 60000;
                waves++;
                for (String e : List.of("witch 4 -60 4", "creeper -5 -60 4", "skeleton 5 -60 -4", "zombie -4 -60 -5")) cmd("summon " + e + " {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]" + (e.startsWith("skel") ? ",HandItems:[{id:\"minecraft:bow\"},{}]" : "") + "}");
                LOG.info("SELFTEST parked wave {}, lowest health {}, open {} of {}", waves, low, open, ticks);
            }
            float[] now = get(() -> p() == null ? null : new float[] {p().getHealth(), Modules.SHELTER.closed() ? 0 : 1});
            if (now == null) { left = true; break; }
            low = Math.min(low, now[0]);
            open += (int) now[1];
            ticks++;
            Thread.sleep(50);
        }
        check("parked for " + minutes + " minutes among monsters", shut && !left && deaths == before, String.format("waves %d, lowest health %.1f, open %d of %d looks, deaths %d, left %s %s, blocks %d", waves, low, open, ticks, deaths - before, left, left ? leftBecause() : "", left ? 0 : count("cobblestone")));
        if (left) rejoin();
        turn("afkmining", false);
        cmd("time set noon");
    }

    /** Both deaths of the first long run again: a creeper waits outside while the shelter opens, and a siege with the blocks in the backpack. */
    private void replay(int runs, String... scenes) throws Exception {
        cmd("time set midnight");
        for (String scene : scenes) for (int run = 1; run <= runs; run++) {
            reset();
            equip(true);
            cmd("item replace entity @p hotbar.3 with air");
            cmd("item replace entity @p inventory.0 with cobblestone 64");
            cmd("fill -5 -60 -5 5 -57 5 stone outline");
            cmd("fill -4 -60 -4 4 -57 4 air");
            on(() -> p().getInventory().selected = 0);
            float[] low = {20};
            int before = deaths;
            if (scene.equals("creeper")) {
                cmd("damage @p 6 minecraft:magic");
                on(() -> m("bunker").run(p()));
                until(() -> Modules.SHELTER.closed(), 5);
                cmd("summon creeper 4 -60 4 {PersistenceRequired:1b}");
            } else {
                cmd("damage @p 4 minecraft:magic");
                cmd("summon witch 3 -60 3 {PersistenceRequired:1b}");
                cmd("summon zombie -3 -60 3 {PersistenceRequired:1b}");
                cmd("summon skeleton 3 -60 -4 {PersistenceRequired:1b,HandItems:[{id:\"minecraft:bow\"},{}]}");
            }
            turn("autofight", true);
            long start = System.currentTimeMillis();
            until(() -> { low[0] = Math.min(low[0], p().getHealth()); return deaths > before || alive0(scene) == 0; }, 80);
            boolean sword = deaths > before || get(() -> {
                for (int i = 0; i < 9; i++) if (p().getInventory().getItem(i).is(net.minecraft.world.item.Items.DIAMOND_SWORD)) return true;
                return false;
            });
            check("replay " + scene + ", run " + run, deaths == before && sword, String.format("%.0f s, lowest health %.1f, deaths %d, sword in the hotbar %b, enemy left %d", (System.currentTimeMillis() - start) / 1000.0,
                    low[0], deaths - before, sword, alive(scene)));
            turn("autofight", false);
            on(() -> Modules.SHELTER.reset());
        }
        cmd("time set noon");
    }

    /** The first death of the first long run, from 20:34:50 on: twelve blocks of deepslate around, being taken down beside a witch and a skeleton, without a sword. */
    private void witchdeath() throws Exception {
        cmd("time set midnight");
        for (int run = 1; run <= 5; run++) {
            reset();
            equip(true);
            cmd("item replace entity @p hotbar.0 with cobbled_deepslate 64");
            for (int i = 1; i < 5; i++) cmd("item replace entity @p hotbar." + i + " with iron_pickaxe");
            cmd("item replace entity @p hotbar.5 with cooked_beef 16");
            cmd("fill -5 -60 -5 5 -57 5 stone outline");
            cmd("fill -4 -60 -4 4 -57 4 air");
            sleep(10);
            on(() -> m("bunker").run(p()));
            until(() -> Modules.SHELTER.closed(), 5);
            cmd("effect clear @p");
            cmd("damage @p 7 minecraft:magic");
            cmd("effect give @p poison 12 0");
            cmd("summon witch 0.5 -60 3.0 {PersistenceRequired:1b}");
            cmd("summon skeleton 3.2 -60 0.5 {PersistenceRequired:1b,HandItems:[{id:\"minecraft:bow\"},{}]}");
            on(() -> p().getInventory().selected = 3);
            float[] low = {20};
            int before = deaths;
            long start = System.currentTimeMillis();
            // The key opens a closed shelter.
            on(() -> { if (Modules.SHELTER.closed()) m("bunker").run(p()); });
            turn("autofight", true);
            until(() -> { low[0] = Math.min(low[0], p().getHealth()); return low[0] <= 0 || deaths > before || alive0("witch") + alive0("skeleton") == 0; }, 60);
            sleep(5);
            check("witch at the open shelter, run " + run, deaths == before, String.format("%.0f s, lowest health %.1f, deaths %d, left: witch %d skeleton %d", (System.currentTimeMillis() - start) / 1000.0, low[0],
                    deaths - before, alive("witch"), alive("skeleton")));
            turn("autofight", false);
            on(() -> Modules.SHELTER.reset());
        }
        cmd("time set noon");
    }

    private static final String ORES = "raw_iron,raw_gold,raw_copper,coal,diamond,emerald,redstone,lapis_lazuli";

    private static int ores() {
        int n = 0;
        for (String o : ORES.split(",")) n += p().getInventory().countItem(BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(o)));
        return n;
    }

    /** Unattended mining in a normal world. Every end is written down and followed by a fresh start elsewhere. */
    /** The watchdog in tools/selftest.ps1 ends the game when this file stands still. */
    private static void note(String line) throws java.io.IOException {
        java.nio.file.Files.writeString(java.nio.file.Path.of("afk-status.txt"), java.time.LocalTime.now().withNano(0) + " " + line + "\n",
                java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
    }

    private void afk(int segments, int minutes, int attack) throws Exception {
        for (String c : List.of("gamerule doMobSpawning true", "gamerule doDaylightCycle true", "gamerule keepInventory false")) cmd(c);
        cmd("clear @p");
        sleep(10);
        turn("afkmining", true);
        check("afk refuses without equipment", !get(() -> m("afkmining").enabled.value), "");
        List<String> wanted = new java.util.ArrayList<>();
        for (String o : List.of("iron", "gold", "copper", "coal", "diamond", "emerald", "redstone", "lapis")) wanted.addAll(List.of("minecraft:" + o + "_ore", "minecraft:deepslate_" + o + "_ore"));
        set("abbauen", "bloecke", wanted);
        set("bunker", "tempo", 4.0);
        turn("criticals", true);
        // Always fresh ground: what an earlier run has dug out would spoil the yield.
        int place = Integer.getInteger("kyrox.selftest.place", (int) (System.currentTimeMillis() / 60000 % 5000));
        for (int i = 0; i < segments; i++) {
            boolean hard = i % 2 == 1, deep = i == 1 || i == 2, diamond = i >= 2;
            String name = (hard ? "hard" : "normal") + (deep ? " deep" : " cave") + (diamond ? " diamond" : " iron");
            int died = deaths, left = 0, total = 0, traced = 0;
            float low = 20;
            long end = System.currentTimeMillis() + minutes * 60000L, spent = 0;
            while (System.currentTimeMillis() < end) try {
                note(name + ": new place, deaths " + (deaths - died) + ", disconnects " + left);
                supply(place++, hard, deep, diamond);
                int before = deaths, had = get(SelfTest::ores), have = had;
                float runLow = 20;
                long wave = System.currentTimeMillis() + 5000;
                long start = System.currentTimeMillis(), noted = start;
                String why = "time is up";
                on(() -> m("afkmining").enabled.value = true);
                sleep(10);
                while (System.currentTimeMillis() < end) {
                    float[] now = get(() -> p() == null || MC().level == null ? null : new float[] {p().getHealth(), ores(), m("afkmining").enabled.value ? 1 : 0});
                    if (deaths > before) { why = "DIED"; runLow = 0; break; }
                    if (now == null) {
                        why = "left: " + get(() -> MC().screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen d ? d.getNarrationMessage().getString() : String.valueOf(MC().screen));
                        left++;
                        break;
                    }
                    if (attack > 0 && System.currentTimeMillis() > wave) {
                        wave = System.currentTimeMillis() + attack * 1000L;
                        wave();
                    }
                    runLow = Math.min(runLow, now[0]);
                    // At a place that is known for a standstill: what happens tick by tick.
                    if (Integer.getInteger("kyrox.selftest.place") != null && i == 0 && System.currentTimeMillis() - start > 20000 && traced < 120) for (; traced < 120; traced++) {
                        LOG.info("SELFTEST trace {}", get(() -> p() == null ? "" : String.format("%.2f %.2f ground %s, eyes in water %s, jump %s, slot %d, stage %d, %s, digging %s", p().getY(), p().getZ(), p().onGround(), p().isUnderWater(), p().input.jumping,
                                p().getInventory().selected, MC().gameMode.getDestroyStage(), MC().hitResult instanceof net.minecraft.world.phys.BlockHitResult h ? h.getBlockPos().toShortString() : "none", BaritoneLink.digging())));
                        Thread.sleep(50);
                    }
                    have = Math.max(have, (int) now[1]);
                    if (now[2] == 0) { why = "switched itself off"; break; }
                    if (System.currentTimeMillis() - noted > 120000) {
                        noted = System.currentTimeMillis();
                        shot("afk-" + name.replace(' ', '-'));
                        note(String.format("%s: %d min left, health %.1f, lowest %.1f, ores %d, deaths %d, disconnects %d", name, (end - noted) / 60000, now[0], Math.min(low, runLow), total + have - had, deaths - died, left));
                    }
                    Thread.sleep(200);
                }
                spent += System.currentTimeMillis() - start;
                total += have - had;
                low = Math.min(low, runLow);
                LOG.info("SELFTEST afk run {}: {} s, lowest health {}, ores {}, {}", name, (System.currentTimeMillis() - start) / 1000, runLow, have - had, why.replaceAll("\\s+", " "));
                LOG.info("SELFTEST afk ticks {}", TIME);
                TIME.clear();
                on(() -> m("afkmining").enabled.value = false);
                sleep(20);
                if (get(() -> MC().player == null)) rejoin();
            } catch (RuntimeException e) {
                // Mostly a disconnect at an awkward moment; the run has to go on.
                LOG.error("SELFTEST afk trouble, going on", e);
                note(name + ": trouble " + e);
                if (get(() -> MC().player == null)) rejoin();
                else sleep(100);
            }
            LOG.info("SELFTEST afk sum {}: {} min mining, deaths {}, lowest health {}, disconnects {}, ores {} = {} per hour",
                    name, spent / 60000, deaths - died, low, left, total, spent == 0 ? 0 : total * 3600000L / spent);
        }
    }

    /** One place, equipped once and never again: iron tools, material for new ones, chests. Goes on by hand after leaving, as a player would. */
    /** @param hard difficulty, a wave of monsters every 90 seconds and metal for only a few pickaxes */
    private void alone(int minutes, boolean hard) throws Exception {
        for (String c : List.of("gamerule doMobSpawning true", "gamerule doDaylightCycle true", "gamerule keepInventory false")) cmd(c);
        List<String> wanted = new java.util.ArrayList<>();
        for (String o : List.of("iron", "gold", "copper", "coal", "diamond", "emerald", "redstone", "lapis")) wanted.addAll(List.of("minecraft:" + o + "_ore", "minecraft:deepslate_" + o + "_ore"));
        set("abbauen", "bloecke", wanted);
        set("bunker", "tempo", 4.0);
        turn("criticals", true);
        turn("nachschub", true);
        set("nachschub", "werkzeuge", new java.util.ArrayList<>(List.of("minecraft:iron_pickaxe", "minecraft:iron_sword")));
        supply(Integer.getInteger("kyrox.selftest.place", (int) (System.currentTimeMillis() / 60000 % 5000)), hard, false, false);
        // The first pickaxe is needed anew within minutes.
        cmd("item replace entity @p hotbar.1 with iron_pickaxe[damage=120]");
        for (int i = 2; i < 5; i++) cmd("item replace entity @p hotbar." + i + " with air");
        String[] kit = {hard ? "iron_ingot 6" : "iron_ingot 48", "oak_log 16", "chest 16", "cobblestone 64", "cooked_beef 64"};
        for (int i = 0; i < kit.length; i++) cmd("item replace entity @p inventory." + i + " with " + kit[i]);
        sleep(20);
        long begin = System.currentTimeMillis(), end = begin + minutes * 60000L, noted = 0, since = begin, longest = 0, attack = begin + 90000;
        int waves = 0;
        int died = deaths, left = 0, mined = 0, was = get(SelfTest::ores), fresh = 0, uses = 0;
        float low = 20;
        on(() -> m("afkmining").enabled.value = true);
        sleep(10);
        check("alone starts", get(() -> m("afkmining").enabled.value), "");
        while (System.currentTimeMillis() < end) {
            // ores, uses left on all pickaxes, pickaxes, ingots, sticks and logs, chests, food
            int[] now = get(() -> {
                if (p() == null || MC().level == null) return null;
                int[] n = {ores(), 0, 0, 0, 0, 0, m("afkmining").enabled.value ? 1 : 0};
                for (int i = 0; i < 36; i++) {
                    var s = p().getInventory().getItem(i);
                    if (s.is(net.minecraft.world.item.Items.IRON_PICKAXE)) { n[1] += s.getMaxDamage() - s.getDamageValue(); n[2]++; }
                    if (s.is(net.minecraft.world.item.Items.IRON_INGOT)) n[3] += s.getCount();
                    if (s.is(net.minecraft.world.item.Items.CHEST)) n[4] += s.getCount();
                    if (s.is(net.minecraft.world.item.Items.COOKED_BEEF)) n[5] += s.getCount();
                }
                return n;
            });
            if (deaths > died) { LOG.info("SELFTEST alone DIED after {} s", (System.currentTimeMillis() - begin) / 1000); break; }
            if (now == null || now[6] == 0) {
                String why = get(() -> MC().screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen d ? d.getNarrationMessage().getString() : "switched itself off");
                left++;
                longest = Math.max(longest, System.currentTimeMillis() - since);
                LOG.info("SELFTEST alone left after {} s in one piece: {}", (System.currentTimeMillis() - since) / 1000, why.replaceAll("\\s+", " "));
                // Going on would hide the result.
                if (hard || left > 12) break;
                if (now == null) rejoin();
                sleep(100);
                on(() -> m("afkmining").enabled.value = true);
                sleep(20);
                since = System.currentTimeMillis();
                was = get(() -> p() == null ? 0 : ores());
                continue;
            }
            String rests = get(SelfTest::parked);
            if (!"null".equals(rests)) {
                LOG.info("SELFTEST alone parked after {} s: {}", (System.currentTimeMillis() - begin) / 1000, rests);
                break;
            }
            if (hard && System.currentTimeMillis() > attack) {
                attack = System.currentTimeMillis() + 90000;
                waves++;
                wave();
            }
            mined += Math.max(0, now[0] - was);
            was = now[0];
            if (now[1] > uses + 100) fresh++;
            uses = now[1];
            low = Math.min(low, get(() -> p() == null ? 20f : p().getHealth()));
            if (System.currentTimeMillis() - noted > 60000) {
                noted = System.currentTimeMillis();
                int ores = mined, crafted = fresh, gone = left;
                float lowest = low;
                on(() -> LOG.info("SELFTEST alone {} min, sword uses {}: health {}, lowest {}, ores {}, pickaxes {} with {} uses, crafted {}, ingots {}, chests {}, food {}, left {}, at {}", (noted(begin)), swords(), p().getHealth(), lowest, ores,
                        now[2], now[1], crafted, now[3], now[4], now[5], gone, p().blockPosition().toShortString()));
            }
            Thread.sleep(200);
        }
        longest = Math.max(longest, System.currentTimeMillis() - since);
        LOG.info("SELFTEST alone sum: {} waves, {} min, longest {} min in one piece, deaths {}, left {}, lowest health {}, ores {}, pickaxes crafted {}", waves, noted(begin), longest / 60000, deaths - died, left, low, mined, fresh - 1);
        on(() -> { m("afkmining").enabled.value = false; m("nachschub").enabled.value = false; });
        sleep(40);
    }

    private static int swords() {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            var s = p().getInventory().getItem(i);
            if (s.is(net.minecraft.world.item.Items.IRON_SWORD)) n += s.getMaxDamage() - s.getDamageValue();
        }
        return n;
    }

    private static long noted(long begin) {
        return (System.currentTimeMillis() - begin) / 60000;
    }

    private static final java.util.Random DICE = new java.util.Random(1);

    /** One to three monsters on free floor nearby, as a dark cave would send them. */
    private static void wave() {
        List<BlockPos> spots = get(() -> {
            List<BlockPos> out = new java.util.ArrayList<>();
            if (p() == null) return out;
            for (BlockPos pos : BlockPos.betweenClosed(p().blockPosition().offset(-14, -4, -14), p().blockPosition().offset(14, 4, 14))) {
                double d = Math.sqrt(pos.distSqr(p().blockPosition()));
                var l = MC().level;
                if (d > 5 && l.getBlockState(pos).isAir() && l.getBlockState(pos.above()).isAir() && l.getBlockState(pos.below()).isSolidRender(MC().level, pos.below())) out.add(pos.immutable());
            }
            return out;
        });
        if (spots.isEmpty()) return;
        List<String> sent = new java.util.ArrayList<>();
        for (int i = 0, n = 1 + DICE.nextInt(3); i < n; i++) {
            BlockPos at = spots.get(DICE.nextInt(spots.size()));
            String type = List.of("zombie", "zombie", "skeleton", "skeleton", "spider", "creeper", "witch").get(DICE.nextInt(7));
            sent.add(type);
            cmd("summon " + type + " " + at.getX() + " " + at.getY() + " " + at.getZ() + (type.equals("skeleton") ? " {HandItems:[{id:\"minecraft:bow\"},{}]}" : ""));
        }
        LOG.info("SELFTEST wave {}", sent);
    }

    private static void rejoin() throws InterruptedException {
        do {
            sleep(40);
            join();
        } while (!until(() -> MC().player != null && MC().level != null && MC().screen == null, 60));
        sleep(40);
    }

    /** Most slots are taken from the start and there are chests, so that storing happens often. */
    private static boolean crowded;

    private void supply(int place, boolean hard, boolean deep, boolean diamond) throws InterruptedException {
        cmd("difficulty " + (hard ? "hard" : "normal"));
        cmd("clear @p");
        cmd("effect give @p resistance 30 4 true");
        cmd("effect give @p fire_resistance 30 0 true");
        cmd("effect give @p instant_health 1 5 true");
        cmd("effect give @p saturation 1 10 true");
        int x = 400 + place * 300, y = deep ? -50 : 30;
        cmd("tp @p " + x + " " + y + " 0");
        // The area has to be loaded before it can be filled.
        sleep(100);
        cmd("fill " + (x - 2) + " " + (y - 1) + " -2 " + (x + 2) + " " + (y + 3) + " 2 stone");
        cmd("fill " + (x - 1) + " " + y + " -1 " + (x + 1) + " " + (y + 1) + " 1 air");
        cmd("tp @p " + x + " " + y + " 0");
        sleep(160);
        if (!deep) {
            BlockPos cave = get(SelfTest::cave);
            LOG.info("SELFTEST afk cave: {}", cave);
            if (cave != null) cmd("tp @p " + cave.getX() + " " + cave.getY() + " " + cave.getZ());
        }
        String m = diamond ? "diamond" : "iron";
        for (String[] a : new String[][] {{"head", "helmet"}, {"chest", "chestplate"}, {"legs", "leggings"}, {"feet", "boots"}}) cmd("item replace entity @p armor." + a[0] + " with " + m + "_" + a[1]);
        cmd("item replace entity @p hotbar.0 with " + m + "_sword");
        for (int i = 1; i < (diamond ? 3 : 5); i++) cmd("item replace entity @p hotbar." + i + " with " + m + "_pickaxe[enchantments={levels:{efficiency:3,unbreaking:3}}]");
        cmd("item replace entity @p hotbar.5 with cooked_beef 32");
        cmd("item replace entity @p hotbar.6 with cobblestone 64");
        cmd("item replace entity @p hotbar.7 with golden_apple 4");
        if (crowded) {
            cmd("item replace entity @p hotbar.8 with chest 32");
            for (int i = 0; i < 17; i++) cmd("item replace entity @p inventory." + i + " with glass 64");
        }
        cmd("item replace entity @p weapon.offhand with " + (diamond ? "totem_of_undying" : "shield"));
        cmd("effect clear @p");
        sleep(20);
    }

    /** Dark open floor in a natural cave near the player. */
    private static BlockPos cave() {
        var level = MC().level;
        BlockPos best = null;
        int most = 60;
        for (BlockPos pos : BlockPos.betweenClosed(p().blockPosition().offset(-40, -20, -40), p().blockPosition().offset(40, 15, 40))) {
            if (pos.distManhattan(p().blockPosition()) < 6 || !level.getBlockState(pos).isAir() || !level.getBlockState(pos.above()).isAir() || !level.getBlockState(pos.below()).isSolidRender(MC().level, pos.below()) || level.canSeeSky(pos)) continue;
            int air = 0;
            boolean lava = false;
            for (BlockPos near : BlockPos.betweenClosed(pos.offset(-4, -1, -4), pos.offset(4, 3, 4))) {
                var b = level.getBlockState(near);
                if (b.isAir()) air++;
                lava |= !b.getFluidState().isEmpty();
            }
            if (!lava && air > most) {
                most = air;
                best = pos.immutable();
            }
        }
        return best;
    }

    private double drift(String scene, int ticks) throws InterruptedException {
        cmd("tp @p 0.5 -60 0.5 0 0");
        sleep(10);
        Vec3 from = get(() -> p().position());
        if (scene != null) cmd(scene);
        sleep(ticks);
        return get(() -> p().position()).distanceTo(from);
    }

    private static float exhaustion(net.minecraft.world.food.FoodData f) {
        try {
            var field = net.minecraft.world.food.FoodData.class.getDeclaredField("exhaustionLevel");
            field.setAccessible(true);
            return field.getFloat(f);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Everything the server has charged so far, read from the server itself: 4 are one food point. */
    private static double charged() {
        return get(() -> {
            var f = MC().getSingleplayerServer().getPlayerList().getPlayers().get(0).getFoodData();
            float e = exhaustion(f);
            return e - 4.0 * (f.getSaturationLevel() + f.getFoodLevel());
        });
    }

    private void walk(String name, boolean on) throws InterruptedException {
        on(() -> { MC().options.keyUp.setDown(on); MC().options.keySprint.setDown(on && !name.equals("walk")); MC().options.keyJump.setDown(on && name.equals("sprint and jump")); });
    }

    private void hunger() throws Exception {
        for (String name : List.of("sprint", "sprint and jump", "walk", "dig", "hit", "heal")) {
            double[] cost = new double[2], did = new double[2];
            for (int i = 0; i < 2; i++) {
                reset();
                equip(false);
                turn("antihunger", i == 1);
                if (name.equals("hit")) cmd("summon husk 0.5 -60 2.5 {NoAI:1b,Health:1000f,attributes:[{id:\"minecraft:generic.max_health\",base:1000}]}");
                cmd("effect give @p saturation 1 20 true");
                sleep(30);
                if (name.equals("heal")) cmd("effect give @p instant_damage 1 1 true");
                double before = charged(), z = get(() -> p().getZ());
                if (name.equals("dig")) {
                    on(() -> p().getInventory().selected = 1);
                    for (int n = 0; n < 10; n++) did[i] += dig(new BlockPos(2, -59, 1));
                } else if (name.equals("hit") || name.equals("heal")) {
                    if (name.equals("hit")) turn("killaura", true);
                    sleep(160);
                    turn("killaura", false);
                } else {
                    walk(name, true);
                    sleep(160);
                    walk(name, false);
                    sleep(10);
                    did[i] = get(() -> p().getZ()) - z;
                }
                cost[i] = charged() - before;
            }
            turn("antihunger", false);
            boolean moves = !name.equals("dig") && !name.equals("hit") && !name.equals("heal");
            check("hunger " + name, (!name.startsWith("sprint") || cost[1] < cost[0] * 0.4) && (moves ? did[1] > did[0] * 0.95 : did[1] <= did[0] * 1.05 + 2),
                    String.format("exhaustion %.2f without, %.2f with; %s %.0f and %.0f", cost[0], cost[1], moves ? "blocks" : "ticks", did[0], did[1]));
        }
    }

    private double run(int ticks) throws InterruptedException {
        cmd("tp @p 0.5 -60 0.5 0 0");
        // The server reports saturation only when it runs out, so use that up first and count food points.
        cmd("effect give @p saturation 1 20 true");
        sleep(30);
        cmd("effect give @p hunger 20 255 true");
        until(() -> p().getFoodData().getFoodLevel() <= 16, 20);
        cmd("effect clear @p");
        sleep(10);
        int before = get(() -> p().getFoodData().getFoodLevel());
        on(() -> { MC().options.keyUp.setDown(true); MC().options.keySprint.setDown(true); });
        sleep(ticks);
        on(() -> { MC().options.keyUp.setDown(false); MC().options.keySprint.setDown(false); });
        sleep(10);
        return before - get(() -> p().getFoodData().getFoodLevel());
    }

    private int dig(BlockPos pos) throws InterruptedException {
        cmd("setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " iron_block");
        sleep(10);
        int[] ticks = new int[1];
        on(() -> MC().gameMode.startDestroyBlock(pos, Direction.NORTH));
        while (ticks[0]++ < 200 && !get(() -> MC().level.getBlockState(pos).isAir())) {
            on(() -> MC().gameMode.continueDestroyBlock(pos, Direction.NORTH));
            Thread.sleep(50);
        }
        sleep(20);
        return get(() -> MC().level.getBlockState(pos).isAir()) ? ticks[0] : -1;
    }

    private int place(boolean fast) throws InterruptedException {
        reset();
        turn("fastplace", fast);
        set("speed", "mehr", 3.0);
        turn("speed", true);
        cmd("item replace entity @p hotbar.0 with cobblestone 64");
        cmd("tp @p 0.5 -60 0.5 0 50");
        sleep(10);
        on(() -> { p().getInventory().selected = 0; MC().options.keyUse.setDown(true); MC().options.keyDown.setDown(true); });
        sleep(30);
        on(() -> { MC().options.keyUse.setDown(false); MC().options.keyDown.setDown(false); });
        sleep(20);
        turn("speed", false);
        set("speed", "mehr", 0.5);
        return 64 - count("cobblestone");
    }

    /** Average brightness of the picture, 0 to 255. */
    private static double light() throws Exception {
        sleep(30);
        var out = new java.util.concurrent.CompletableFuture<Double>();
        on(() -> {
            var image = Screenshot.takeScreenshot(MC().getMainRenderTarget());
            double sum = 0;
            int n = 0;
            // Without the lower quarter, where hand and hotbar are.
            for (int x = 0; x < image.getWidth(); x += 16) for (int y = 0; y < image.getHeight() * 3 / 4; y += 16, n++) {
                int c = image.getPixelRGBA(x, y);
                sum += ((c >> 16 & 255) + (c >> 8 & 255) + (c & 255)) / 3.0;
            }
            image.close();
            out.complete(sum / n);
        });
        return out.get(20, java.util.concurrent.TimeUnit.SECONDS);
    }

    private void sight() throws Exception {
        reset();
        cmd("fill -6 -60 -6 6 -54 12 stone hollow");
        double dark = light();
        turn("fullbright", true);
        double bright = light();
        turn("fullbright", false);
        check("fullbright lights a closed room", bright > dark + 20 && bright > dark * 2, String.format("%.0f without, %.0f with", dark, bright));

        reset();
        double day = light();
        for (String e : List.of("blindness", "darkness")) {
            cmd("effect give @p " + e + " 60 0 true");
            double blind = light();
            turn("antiblind", true);
            double seeing = light();
            turn("antiblind", false);
            cmd("effect clear @p");
            check("antiblind against " + e, blind < day * 0.8 && Math.abs(seeing - day) < day * 0.1, String.format("%.0f normal, %.0f without, %.0f with", day, blind, seeing));
        }
        var nausea = net.minecraft.world.effect.MobEffects.CONFUSION;
        cmd("effect give @p nausea 60 0 true");
        sleep(10);
        boolean ill = get(() -> p().hasEffect(nausea));
        turn("antiwobble", true);
        sleep(5);
        check("antiwobble removes nausea", ill && !get(() -> p().hasEffect(nausea)), "had it before " + ill);
        turn("antiwobble", false);
        cmd("effect clear @p");

        if (!BaritoneLink.loaded()) return;
        // No second person here: a player that only this client knows, which is all Baritone looks at.
        reset();
        var other = get(() -> {
            var o = new net.minecraft.client.player.RemotePlayer(MC().level, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Zielperson"));
            o.setPos(12.5, -60, 12.5);
            MC().level.addEntity(o);
            return o;
        });
        set("folgen", "spieler", "zielperson");
        on(() -> m("folgen").run(p()));
        boolean came = until(() -> p().distanceTo(other) < 5, 20);
        on(() -> other.setPos(-10.5, -60, 12.5));
        check("baritone follows a player who moves", came && until(() -> p().distanceTo(other) < 5, 20), "first " + came + ", distance " + get(() -> p().distanceTo(other)));
        on(() -> m("stopp").run(p()));
        on(() -> other.discard());
    }

    // ---- Real clicks and keys: handed to Minecraft where GLFW would do it, nothing global ----

    private static Object handler(Object on, String name, Class<?>[] types, Object... values) {
        try {
            var method = on.getClass().getDeclaredMethod(name, types);
            method.setAccessible(true);
            return method.invoke(on, values);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void mouse(double x, double y) {
        var w = MC().getWindow();
        handler(MC().mouseHandler, "onMove", new Class<?>[] {long.class, double.class, double.class}, w.getWindow(),
                x * w.getScreenWidth() / w.getWidth(), y * w.getScreenHeight() / w.getHeight());
    }

    private static void button(boolean down) {
        handler(MC().mouseHandler, "onPress", new Class<?>[] {long.class, int.class, int.class, int.class}, MC().getWindow().getWindow(), 0, down ? 1 : 0, 0);
    }

    private static void key(int key) throws InterruptedException {
        for (int action : new int[] {1, 0}) {
            on(() -> MC().keyboardHandler.keyPress(MC().getWindow().getWindow(), key, 0, action, 0));
            sleep(3);
        }
    }

    /** Middle and size of a control of the open menu, in pixels. */
    private static boolean shown(String id) {
        try {
            return zone(id) != null;
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static int[] zone(String id) {
        return get(() -> {
            try {
                var field = MenuScreen.class.getDeclaredField("zones");
                field.setAccessible(true);
                for (Object z : (List<?>) field.get(MC().screen)) {
                    int[] v = new int[4];
                    String[] names = {"x", "y", "w", "h"};
                    for (int i = 0; i < 4; i++) v[i] = (int) handler(z, names[i], new Class<?>[0]);
                    if (handler(z, "id", new Class<?>[0]).equals(id)) return v;
                }
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            throw new IllegalStateException("no control " + id);
        });
    }

    private static void click(String id) throws InterruptedException {
        int[] z = zone(id);
        on(() -> { mouse(z[0] + z[2] / 2.0, z[1] + z[3] / 2.0); button(true); });
        sleep(2);
        on(() -> button(false));
        sleep(6);
    }

    private void input() throws Exception {
        reset();
        key(org.lwjgl.glfw.GLFW.GLFW_KEY_INSERT);
        check("insert opens the menu", get(() -> MC().screen instanceof MenuScreen), get(() -> String.valueOf(MC().screen)));
        click("tab.BEWEGEN");
        click("on.step");
        check("a click switches a function on", get(() -> m("step").enabled.value), "");
        click("on.step");
        check("a second click switches it off", !get(() -> m("step").enabled.value), "");

        click("key.step");
        key(org.lwjgl.glfw.GLFW.GLFW_KEY_F9);
        check("a key can be chosen", get(() -> m("step").key.getTranslatedKeyMessage().getString()).equals("F9"), get(() -> m("step").key.getTranslatedKeyMessage().getString()));

        click("tab.KAMPF");
        click("card.autofight");
        var range = (Setting.Num) m("autofight").settings.stream().filter(v -> v instanceof Setting.Num).findFirst().orElseThrow();
        double before = range.value;
        on(() -> {
            ((Setting.Bool) m("autofight").settings.stream().filter(v -> v.key.equals("mutauto")).findFirst().orElseThrow()).value = false;
        });
        int[] z = zone("set." + range.key);
        on(() -> { mouse(z[0] + z[2] * 0.5, z[1] + z[3] / 2.0); button(true); });
        sleep(3);
        // The game only passes drags on while it has the focus, which the hidden window never gets.
        on(() -> {
            double scale = MC().getWindow().getGuiScale();
            MC().screen.mouseDragged((z[0] + z[2] * 0.95) / scale, (z[1] + z[3] / 2.0) / scale, 0, 1, 0);
        });
        sleep(20);
        on(() -> button(false));
        check("the slider follows the mouse", range.value > before + (range.max - before) * 0.5, range.key + " " + before + " -> " + range.value);
        range.value = before;
        key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        check("escape closes only the panel", get(() -> MC().screen instanceof MenuScreen), "");
        key(org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE);
        check("escape closes the menu", get(() -> MC().screen == null), get(() -> String.valueOf(MC().screen)));

        key(org.lwjgl.glfw.GLFW.GLFW_KEY_F9);
        check("the chosen key switches the function in the game", get(() -> m("step").enabled.value), "");
        turn("step", false);
        on(() -> { m("step").key.setKey(com.mojang.blaze3d.platform.InputConstants.UNKNOWN); net.minecraft.client.KeyMapping.resetMapping(); });
    }

    private void again() throws Exception {
        reset();
        double normal = run(400);
        turn("antihunger", true);
        double saved = run(400);
        turn("antihunger", false);
        check("antihunger", saved < normal * 0.7, String.format("%.1f food points without, %.1f with, for 20 s of sprinting", normal, saved));

        reset();
        turn("antispam", true);
        var lines = net.minecraft.client.gui.components.ChatComponent.class.getDeclaredField("allMessages");
        lines.setAccessible(true);
        for (int i = 0; i < 5; i++) { cmd("tellraw @a \"spam\""); sleep(4); }
        String top = get(() -> {
            try { return ((net.minecraft.client.GuiMessage) ((List<?>) lines.get(MC().gui.getChat())).getFirst()).content().getString(); }
            catch (IllegalAccessException e) { return e.toString(); }
        });
        check("antispam folds 5 equal messages", top.equals("spam [x5]"), top);
        turn("antispam", false);

        int few = place(false), many = place(true);
        turn("fastplace", false);
        check("fastplace", many > few, few + " blocks in 1.5 s without, " + many + " with");
    }

    private void rest() throws Exception {
        set("antiafk", "sekunden", 10.0);
        turn("antiafk", true);
        check("antiafk moves after 10 s", until(() -> p().getYRot() != 0, 14), get(() -> p().getYRot()));
        turn("antiafk", false);

        String cow = "summon cow 0.7 -60 0.7";
        double pushed = drift(cow, 40);
        cmd("kill @e[type=cow]");
        turn("antientitypush", true);
        double held = drift(cow, 40);
        turn("antientitypush", false);
        check("antientitypush", pushed > 0.1 && held < 0.02, String.format("%.2f without, %.2f with", pushed, held));

        reset();
        cmd("fill -1 -60 -4 1 -59 20 stone");
        cmd("fill 0 -60 -3 0 -59 19 air");
        cmd("setblock 0 -60 -3 water");
        sleep(80);
        pushed = drift(null, 40);
        turn("antiwaterpush", true);
        held = drift(null, 40);
        turn("antiwaterpush", false);
        check("antiwaterpush", pushed > 0.3 && held < 0.05, String.format("%.2f without, %.2f with", pushed, held));

        reset();
        cmd("item replace entity @p hotbar.0 with dirt");
        cmd("item replace entity @p hotbar.1 with diamond_pickaxe");
        cmd("item replace entity @p hotbar.2 with diamond_shovel");
        cmd("setblock 0 -59 2 stone");
        cmd("tp @p 0.5 -60 0.5 0 20");
        on(() -> p().getInventory().selected = 0);
        turn("autotool", true);
        sleep(6);
        dig(true);
        sleep(6);
        int slot = get(() -> p().getInventory().selected);
        dig(false);
        check("autotool takes the pickaxe for stone", slot == 1, "slot " + slot + ", looking at " + get(() -> String.valueOf(MC().hitResult.getType())));
        turn("autotool", false);

        reset();
        cmd("item replace entity @p hotbar.0 with iron_pickaxe");
        sleep(6);
        on(() -> p().getInventory().selected = 0);
        int slow = dig(new BlockPos(0, -59, 2));
        turn("fastbreak", true);
        int fast = dig(new BlockPos(0, -59, 2));
        turn("fastbreak", false);
        check("fastbreak, accepted by the server", slow > 0 && fast > 0 && fast < slow * 0.85, slow + " ticks without, " + fast + " with (-1 = put back)");


        reset();
        set("muell", "liste", new java.util.ArrayList<>(List.of("minecraft:dirt")));
        // The largest stack of blocks stays for the shelter.
        cmd("give @p cobblestone 40");
        cmd("give @p dirt 20");
        cmd("give @p stone 20");
        cmd("give @p dirt[custom_name='\"Andenken\"'] 1");
        sleep(10);
        on(() -> m("muell").run(p()));
        sleep(20);
        check("trash throws only plain dirt away", count("dirt") == 1 && count("stone") == 20, count("dirt") + " dirt, " + count("stone") + " stone");

        reset();
        cmd("item replace entity @p inventory.5 with cobblestone 64");
        cmd("item replace entity @p hotbar.0 with cobblestone 6");
        sleep(6);
        turn("nachfuellen", true);
        sleep(20);
        int bar = get(() -> p().getInventory().getItem(0).getCount());
        check("refill", bar == 64, bar + " in the hotbar slot");
        turn("nachfuellen", false);

        if (!BaritoneLink.loaded()) return;
        reset();
        cmd("fill -6 -60 5 6 -58 5 stone");
        set("ziel", "ziel", "8 -60 14");
        on(() -> m("ziel").run(p()));
        check("baritone reaches a goal behind a wall", until(() -> p().position().distanceTo(new Vec3(8.5, -60, 14.5)) < 1.5, 30), get(() -> p().position().toString()));
        on(BaritoneLink::stop);
    }

    /** Bow, potions, and five times the lost fight without blocks. */
    private void tactics() throws Exception {
        set("autofight", "umkreis", 16.0);
        equip(false);
        cmd("item replace entity @p hotbar.5 with bow");
        cmd("item replace entity @p inventory.0 with arrow 32");
        cmd("summon zombie 0 -60 15 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
        cmd("time set midnight");
        turn("autofight", true);
        boolean dead = until(() -> alive0("zombie") == 0, 40);
        check("autofight uses the bow at a distance", dead && count("arrow") < 32, (32 - count("arrow")) + " arrows, health " + get(() -> p().getHealth()));
        turn("autofight", false);

        reset();
        cmd("item replace entity @p hotbar.0 with iron_sword");
        cmd("item replace entity @p armor.chest with iron_chestplate");
        cmd("item replace entity @p hotbar.5 with potion[potion_contents={potion:\"minecraft:strength\"}]");
        cmd("item replace entity @p hotbar.6 with potion[potion_contents={potion:\"minecraft:strong_healing\"}]");
        cmd("item replace entity @p hotbar.7 with splash_potion[potion_contents={potion:\"minecraft:strong_healing\"}]");
        for (int i = 0; i < 3; i++) cmd("summon zombie " + (i * 2 - 2) + " -60 15 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
        cmd("damage @p 9 minecraft:magic");
        turn("autofight", true);
        boolean[] strong = new boolean[1];
        until(() -> {
            strong[0] |= p().hasEffect(net.minecraft.world.effect.MobEffects.DAMAGE_BOOST);
            return alive0("zombie") == 0 || !p().isAlive();
        }, 60);
        check("autofight with potions", get(() -> p().isAlive()) && (strong[0] || count("potion") + count("splash_potion") < 3),
                "strength " + strong[0] + ", potions left " + (count("potion") + count("splash_potion")) + ", zombies left " + alive("zombie") + ", health " + get(() -> p().getHealth()));
        turn("autofight", false);
        set("autofight", "umkreis", 8.0);
        cmd("time set noon");
    }

    /** Three zombies: a sword and a chest plate have to win, nearly dead without blocks only shows how it ends. */
    private void group() throws Exception {
        cmd("time set midnight");
        for (int run = 1; run <= 4; run++) {
            reset();
            cmd("item replace entity @p hotbar.0 with iron_sword");
            cmd("item replace entity @p armor.chest with iron_chestplate");
            cmd("item replace entity @p hotbar.2 with cooked_beef 16");
            for (int i = 0; i < 3; i++) cmd("summon zombie " + (i * 2 - 2) + " -60 7 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
            float[] low = {20};
            int before = deaths;
            long start = System.currentTimeMillis();
            turn("autofight", true);
            boolean won = until(() -> { low[0] = Math.min(low[0], p().getHealth()); return deaths > before || alive0("zombie") == 0; }, 60);
            if (!won) LOG.info("SELFTEST group stands: {}, player {}, {}", get(() -> Modules.AUTO_FIGHT.status()), get(() -> p().position() + " " + p().level().getDifficulty()), get(() -> com.sxwxbxr.kyrox.Targets.near(p(), 40, false, false, false).stream().map(e -> e.getType() + " " + e.position() + " age " + e.tickCount).toList()));
            check("group with iron sword, run " + run, won && deaths == before, String.format("%.0f s, lowest health %.1f, zombies left %d", (System.currentTimeMillis() - start) / 1000.0, low[0], alive("zombie")));
            turn("autofight", false);
        }
        for (int run = 1; run <= 3; run++) {
            reset();
            cmd("item replace entity @p hotbar.0 with wooden_sword");
            cmd("item replace entity @p hotbar.2 with cooked_beef 16");
            for (int i = 0; i < 3; i++) cmd("summon zombie " + (i * 2 - 2) + " -60 7 {PersistenceRequired:1b,ArmorItems:[{},{},{},{id:\"minecraft:iron_helmet\"}]}");
            cmd("damage @p 14 minecraft:magic");
            sleep(5);
            float[] low = {20};
            int before = deaths;
            turn("autofight", true);
            until(() -> { low[0] = Math.min(low[0], p().getHealth()); return deaths > before || alive0("zombie") == 0; }, 25);
            check("no blocks, run " + run, deaths == before, String.format("lowest health %.1f, last %.1f, zombies left %d", low[0], get(() -> p().getHealth()), alive("zombie")));
            if (get(() -> !p().isAlive())) { on(() -> p().respawn()); sleep(40); }
            turn("autofight", false);
        }
        cmd("time set noon");
    }

    /** Longer than the 4 seconds a server tolerates without allow-flight. */
    private void flight() throws Exception {
        cmd("tp @p 0.5 -50 0.5");
        turn("flight", true);
        boolean kicked = until(() -> p() == null, 10);
        check("flight for 10 s", !kicked, kicked ? "kicked" : get(() -> p().getY()));
        if (!kicked) turn("flight", false);
    }
}
