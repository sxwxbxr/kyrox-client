package com.sxwxbxr.hausclient;

import com.mojang.logging.LogUtils;
import com.sxwxbxr.hausclient.core.Setting;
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
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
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

/** Drives a real single player game with -Dhausclient.selftest=menu,basic,... and logs SELFTEST lines. Not part of the released jar. */
@Mod(value = "hausclient", dist = Dist.CLIENT)
public final class SelfTest {
    private static final Logger LOG = LogUtils.getLogger();
    private static final Minecraft MC() { return Minecraft.getInstance(); }
    /** Address of the own local test server, null for a single player world. */
    private static final String SERVER = System.getProperty("hausclient.selftest.server");
    private int failed;

    public SelfTest() {
        String parts = System.getProperty("hausclient.selftest");
        if (parts == null) return;
        Thread t = new Thread(() -> play(Arrays.asList(parts.split(","))), "hausclient-selftest");
        t.setDaemon(true);
        t.start();
        Thread stop = new Thread(SelfTest::watch, "hausclient-selftest-stop");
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
                if (SERVER == null) MC().createWorldOpenFlows().createFreshLevel("hausclient-test-" + System.currentTimeMillis(),
                        new LevelSettings("Hausclient-Test", GameType.SURVIVAL, new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1, false, false), WorldPresets::createFlatWorldDimensions, MC().screen);
            });
            LOG.info("SELFTEST window visible: {}, focused: {}, master volume: {}", get(() -> org.lwjgl.glfw.GLFW.glfwGetWindowAttrib(MC().getWindow().handle(), org.lwjgl.glfw.GLFW.GLFW_VISIBLE)),
                    get(() -> MC().getWindow().isFocused()), get(() -> MC().options.getFinalSoundSourceVolume(net.minecraft.sounds.SoundSource.MASTER)));
            if (SERVER != null) join();
            until(() -> MC().player != null && MC().level != null && MC().screen == null, 600);
            sleep(60);
            if (SERVER != null) {
                part(parts, "lock", this::lock);
                on(SelfTest::unlock);
            }
            for (String c : List.of("gamerule minecraft:spawn_mobs false", "gamerule minecraft:advance_time false", "gamerule minecraft:advance_weather false",
                    "gamerule minecraft:keep_inventory true", "gamerule minecraft:immediate_respawn true", "time set noon", "weather clear")) cmd(c);
            part(parts, "menu", this::menu);
            part(parts, "basic", this::basic);
            part(parts, "items", this::items);
            part(parts, "farm", this::farm);
            part(parts, "curios", this::curios);
            part(parts, "losing", this::losing);
            part(parts, "auras", this::auras);
            part(parts, "bunker", this::bunker);
            part(parts, "fight", this::fight);
            part(parts, "baritone", this::baritone);
            part(parts, "rest", this::rest);
            part(parts, "again", this::again);
            part(parts, "tactics", this::tactics);
            part(parts, "flight", this::flight);
            if (SERVER != null && parts.contains("stopserver")) cmd("stop");
        } catch (Throwable e) {
            LOG.error("SELFTEST aborted", e);
            failed++;
        }
        LOG.info("SELFTEST done, {} failed", failed);
        if (Boolean.getBoolean("hausclient.selftest.stay")) return;
        MC().execute(MC()::stop);
    }

    private void part(List<String> parts, String name, Step s) {
        if (!parts.contains(name)) return;
        LOG.info("SELFTEST part {}", name);
        try {
            if (!name.equals("lock")) reset();
            s.run();
        } catch (Throwable e) {
            LOG.error("SELFTEST FAIL part {}", name, e);
            failed++;
        }
        back(name);
    }

    // ---- Tools ----

    private static <T> T get(Supplier<T> s) { return MC().submit(s).join(); }
    private static void on(Runnable r) { MC().submit(r).join(); }
    private static void sleep(int ticks) throws InterruptedException { Thread.sleep(ticks * 50L); }
    private static void size(int w, int h) { org.lwjgl.glfw.GLFW.glfwSetWindowSize(MC().getWindow().handle(), w, h); }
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
        on(() -> net.minecraft.client.gui.screens.ConnectScreen.startConnecting(new TitleScreen(), MC(), net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(SERVER),
                new net.minecraft.client.multiplayer.ServerData("Testserver", SERVER, net.minecraft.client.multiplayer.ServerData.Type.OTHER), false, null));
    }

    /** Only this test driver can do that: the released jar has no way to allow another address. */
    private static void unlock() {
        try {
            Modules.allowed();
            var f = Modules.class.getDeclaredField("allowed");
            f.setAccessible(true);
            f.setBoolean(null, true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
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
            on(SelfTest::unlock);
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
                .withPermission(PermissionSet.ALL_PERMISSIONS).withSuppressedOutput(), c)).join();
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
        Item i = BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(item));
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
        on(() -> Screenshot.grab(MC().gameDirectory, "hc-" + name + ".png", MC().getMainRenderTarget(), 1, c -> {}));
        sleep(4);
    }

    // ---- Parts ----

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
        on(() -> screen[0].show(Module.Category.KAMPF, m("autofight")));
        shot("panel-autofight");
        on(() -> screen[0].show(Module.Category.SEHEN, m("xray")));
        shot("panel-xray");
        on(() -> screen[0].show(Module.Category.BARITONE, m("abbauen")));
        shot("panel-abbauen");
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
        check("lock allows single player", get(Modules::allowed), "");
        turn("fullbright", true);
        cmd("setblock 3 -63 5 diamond_ore");
        cmd("setblock 2 -63 6 iron_ore");
        cmd("setblock -3 -60 5 chest");
        cmd("summon zombie -1 -60 8 {NoAI:1b,Silent:1b,equipment:{head:{id:\"minecraft:stone_button\"}}}");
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
        cmd("summon zombie 2 -60 0.5 {NoAI:1b,Tags:[\"k\"],equipment:{head:{id:\"minecraft:stone_button\"}}}");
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
        cmd("setblock 1 -60 0 cactus");
        cmd("effect give @p instant_health 1 5 true");
        sleep(10);
        on(() -> p().setPos(0.8, -60, 0.5));
        sleep(40);
        check("anticactus", get(() -> p().getHealth()) >= 20, get(() -> p().getHealth()));
        turn("anticactus", false);
        cmd("setblock 1 -60 0 air");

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
        check("sort merges stacks", get(() -> p().getInventory().getNonEquipmentItems().stream().filter(s -> !s.isEmpty()).count()) == 2, "");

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
        check("autofarm harvests and plants", crops(true) == 0 && (planted || count("wheat_seeds") == 0), count("wheat_seeds") + " seeds left, " + crops(true) + " ripe left, " + crops(false) + " planted, " + count("wheat") + " wheat collected");
        turn("autofarm", false);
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
        for (String totem : List.of("avaritia:infinity_totem", "artifacts:chorus_totem")) {
            reset();
            cmd("curios clear @p");
            cmd("give @p " + totem);
            cmd("give @p totem_of_undying");
            sleep(20);
            Item item = BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(totem));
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
            for (int i = 0; i < 3; i++) cmd("summon zombie " + (i * 2 - 2) + " -60 " + (blocks ? 3 : 7) + " {PersistenceRequired:1b,equipment:{head:{id:\"minecraft:iron_helmet\"}}}");
            cmd("damage @p " + (blocks ? 17 : 14) + " minecraft:magic");
            sleep(5);
            turn("autofight", true);
            boolean[] built = new boolean[1];
            java.util.Set<String> seen = new java.util.LinkedHashSet<>();
            until(() -> {
                built[0] |= Modules.SHELTER.running();
                seen.add(Modules.AUTO_FIGHT.status().replaceAll("  .*", ""));
                return !p().isAlive();
            }, 25);
            check(blocks ? "losing with blocks builds a shelter" : "losing without blocks survives 25 s", get(() -> p().isAlive()) && (built[0] || !blocks),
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
            for (int i = 0; i < 3; i++) cmd("summon zombie " + (i - 1) * 1.5 + " -60 " + (far ? 7 : 2.5) + " {NoAI:1b,equipment:{head:{id:\"minecraft:stone_button\"}}}");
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

    private static long alive0(String type) {
        long n = 0;
        for (Entity e : MC().level.entitiesForRendering())
            if (e instanceof LivingEntity l && l.isAlive() && BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().equals(type)) n++;
        return n;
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
                    "health " + get(() -> p().getHealth()) + ", cobblestone " + count("cobblestone") + " of " + before);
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
                "7 two skeletons", List.of("skeleton", "skeleton"))).entrySet()) {
            reset();
            equip(true);
            int i = 0;
            for (String mob : scene.getValue()) cmd("summon " + mob + " " + (i++ * 3 - 2) + " -60 11 {PersistenceRequired:1b" + (mob.equals("witch") || mob.equals("creeper") || mob.equals("spider") ? "" : ",equipment:{head:{id:\"minecraft:iron_helmet\"}" + (mob.equals("skeleton") ? ",mainhand:{id:\"minecraft:bow\"}" : "") + "}") + "}");
            cmd("time set midnight");
            sleep(5);
            long start = System.currentTimeMillis();
            turn("autofight", true);
            boolean[] taken = new boolean[1];
            boolean won = until(() -> {
                if (!taken[0] && Modules.AUTO_FIGHT.shownTarget() != null && MC().player.distanceTo(Modules.AUTO_FIGHT.shownTarget()) < 6) {
                    taken[0] = true;
                    Screenshot.grab(MC().gameDirectory, "hc-fight-" + scene.getKey().charAt(0) + ".png", MC().getMainRenderTarget(), 1, c -> {});
                }
                return scene.getValue().stream().allMatch(t -> alive0(t) == 0) || !p().isAlive();
            }, 60);
            check("fight " + scene.getKey(), won && get(() -> p().isAlive()), String.format("%.1f s, health %.1f, golden apples left %d, status %s",
                    (System.currentTimeMillis() - start) / 1000.0, get(() -> p().getHealth()), count("golden_apple"), get(() -> Modules.AUTO_FIGHT.status())));
            if (get(() -> !p().isAlive())) { on(() -> p().respawn()); sleep(40); }
            turn("autofight", false);
            cmd("time set noon");
        }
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
        cmd("execute at @p run summon zombie ~4 ~ ~5 {PersistenceRequired:1b,equipment:{head:{id:\"minecraft:iron_helmet\"}}}");
        cmd("execute at @p run summon skeleton ~-5 ~ ~8 {PersistenceRequired:1b,equipment:{head:{id:\"minecraft:iron_helmet\"},mainhand:{id:\"minecraft:bow\"}}}");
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

    /** On a server whose address is not allowed nothing may work, Baritone included. */
    private void lock() throws Exception {
        check("lock refuses this server", !get(Modules::allowed), SERVER);
        on(() -> Modules.ALL.forEach(m -> { if (!m.action) m.enabled.value = true; }));
        sleep(20);
        check("no function is active", get(() -> Modules.ALL.stream().noneMatch(Module::active)), get(() -> Modules.ALL.stream().filter(Module::active).map(m -> m.id).toList()));
        on(() -> MC().setScreen(new MenuScreen()));
        shot("locked");
        on(() -> MC().setScreen(null));
        Vec3 from = get(() -> p().position());
        on(() -> { KeyBoard.press(m("bunker")); KeyBoard.press(m("sortieren")); });
        on(() -> BaritoneLink.go(30, null, 30));
        sleep(60);
        check("baritone goal does not move the player", get(() -> p().position()).distanceTo(from) < 0.5 && !get(BaritoneLink::working), get(() -> p().position().toString()));
        on(() -> new net.minecraft.client.gui.screens.ChatScreen("", false) {{ this.init(MC().getWindow().getGuiScaledWidth(), MC().getWindow().getGuiScaledHeight()); }}.handleChatInput("#goto 30 30", false));
        sleep(60);
        check("baritone chat command does not move the player", get(() -> p().position()).distanceTo(from) < 0.5 && !get(BaritoneLink::working), get(() -> p().position().toString()));
        on(() -> Modules.ALL.forEach(m -> { if (!m.action) m.enabled.value = false; }));
        sleep(4);
    }

    private static final class KeyBoard {
        static void press(Module m) {
            try {
                var clicks = net.minecraft.client.KeyMapping.class.getDeclaredField("clickCount");
                clicks.setAccessible(true);
                clicks.setInt(m.key, 1);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    private double drift(String scene, int ticks) throws InterruptedException {
        cmd("tp @p 0.5 -60 0.5 0 0");
        sleep(10);
        Vec3 from = get(() -> p().position());
        if (scene != null) cmd(scene);
        sleep(ticks);
        return get(() -> p().position()).distanceTo(from);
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
        on(() -> { p().getInventory().setSelectedSlot(0); MC().options.keyUse.setDown(true); MC().options.keyDown.setDown(true); });
        sleep(30);
        on(() -> { MC().options.keyUse.setDown(false); MC().options.keyDown.setDown(false); });
        sleep(20);
        turn("speed", false);
        set("speed", "mehr", 0.5);
        return 64 - count("cobblestone");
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
            try { return ((net.minecraft.client.multiplayer.chat.GuiMessage) ((List<?>) lines.get(MC().gui.getChat())).getFirst()).content().getString(); }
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
        on(() -> p().getInventory().setSelectedSlot(0));
        turn("autotool", true);
        sleep(6);
        on(() -> MC().options.keyAttack.setDown(true));
        sleep(6);
        int slot = get(() -> p().getInventory().getSelectedSlot());
        on(() -> MC().options.keyAttack.setDown(false));
        check("autotool takes the pickaxe for stone", slot == 1, "slot " + slot + ", looking at " + get(() -> String.valueOf(MC().hitResult.getType())));
        turn("autotool", false);

        reset();
        cmd("item replace entity @p hotbar.0 with iron_pickaxe");
        sleep(6);
        on(() -> p().getInventory().setSelectedSlot(0));
        int slow = dig(new BlockPos(0, -59, 2));
        turn("fastbreak", true);
        int fast = dig(new BlockPos(0, -59, 2));
        turn("fastbreak", false);
        check("fastbreak, accepted by the server", slow > 0 && fast > 0 && fast < slow * 0.85, slow + " ticks without, " + fast + " with (-1 = put back)");


        reset();
        set("muell", "liste", new java.util.ArrayList<>(List.of("minecraft:dirt")));
        cmd("give @p dirt 20");
        cmd("give @p stone 20");
        cmd("give @p dirt[custom_name=\"Andenken\"] 1");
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
        cmd("summon zombie 0 -60 15 {PersistenceRequired:1b,equipment:{head:{id:\"minecraft:iron_helmet\"}}}");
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
        for (int i = 0; i < 3; i++) cmd("summon zombie " + (i * 2 - 2) + " -60 15 {PersistenceRequired:1b,equipment:{head:{id:\"minecraft:iron_helmet\"}}}");
        cmd("damage @p 4 minecraft:magic");
        turn("autofight", true);
        boolean[] strong = new boolean[1];
        until(() -> {
            strong[0] |= p().hasEffect(net.minecraft.world.effect.MobEffects.STRENGTH);
            return alive0("zombie") == 0 || !p().isAlive();
        }, 60);
        check("autofight with potions", get(() -> p().isAlive()) && (strong[0] || count("potion") + count("splash_potion") < 3),
                "strength " + strong[0] + ", potions left " + (count("potion") + count("splash_potion")) + ", zombies left " + alive("zombie") + ", health " + get(() -> p().getHealth()));
        turn("autofight", false);
        set("autofight", "umkreis", 8.0);

        for (int run = 1; run <= 5; run++) {
            reset();
            cmd("item replace entity @p hotbar.0 with wooden_sword");
            cmd("item replace entity @p hotbar.2 with cooked_beef 16");
            for (int i = 0; i < 3; i++) cmd("summon zombie " + (i * 2 - 2) + " -60 7 {PersistenceRequired:1b,equipment:{head:{id:\"minecraft:iron_helmet\"}}}");
            cmd("damage @p 14 minecraft:magic");
            sleep(5);
            float[] low = {20};
            turn("autofight", true);
            until(() -> { low[0] = Math.min(low[0], p().getHealth()); return !p().isAlive() || alive0("zombie") == 0; }, 25);
            check("no blocks, run " + run, get(() -> p().isAlive()), String.format("lowest health %.1f, last %.1f, zombies left %d", low[0], get(() -> p().getHealth()), alive("zombie")));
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
