package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Setting;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityList;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameType;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Drives a real single player game with -Dkyrox.selftest=menu,basic,... and logs SELFTEST lines. Not part of the released jar. */
@Mod(modid = "kyroxtest", name = "Kyrox Client Selbsttest", version = "0.1.0", clientSideOnly = true, dependencies = "required-after:kyrox")
public final class SelfTest {
    private static final Logger LOG = LogManager.getLogger("selftest");
    private int failed;
    private static volatile int deaths;

    private static Minecraft MC() { return Minecraft.getMinecraft(); }
    /** Address of the own local test server, null for a single player world. */
    private static final String SERVER = System.getProperty("kyrox.selftest.server");

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        String parts = System.getProperty("kyrox.selftest");
        if (parts == null) return;
        count();
        MinecraftForge.EVENT_BUS.register(this);
        Thread t = new Thread(() -> play(Arrays.asList(parts.split(","))), "kyrox-selftest");
        t.setDaemon(true);
        t.start();
        Thread stop = new Thread(SelfTest::watch, "kyrox-selftest-stop");
        stop.setDaemon(true);
        stop.start();
    }

    /** No immediate respawn in 1.12: a death is counted and answered here. */
    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || p() == null) return;
        // The window is never active, and without focus held keys would not dig. Only the flag, the mouse is not grabbed.
        if (MC().currentScreen == null) MC().inGameHasFocus = true;
        watchHealth();
        boolean down = p().getHealth() <= 0;
        // The health stays at 0 until the server answers, one death is counted once.
        if (down && !dead) deaths++;
        dead = down;
        if (down) {
            p().respawnPlayer();
            MC().displayGuiScreen(null);
        }
    }

    private static boolean dead;

    /** Closes the game properly once the file selftest.stop appears, and logs which screen is open while starting. */
    private static void watch() {
        try {
            String last = "";
            while (!java.nio.file.Files.exists(java.nio.file.Paths.get("selftest.stop"))) {
                Thread.sleep(500);
                Minecraft mc = MC();
                String now = mc == null || mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getName();
                if (!now.equals(last) && (mc == null || mc.world == null)) LOG.info("SELFTEST screen {}", last = now);
            }
            LOG.info("SELFTEST asked to stop");
            MC().addScheduledTask(() -> MC().shutdown());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private interface Step { void run() throws Exception; }

    private void play(List<String> parts) {
        try {
            until(() -> MC() != null && MC().currentScreen instanceof GuiMainMenu, 900);
            boolean wild = parts.stream().anyMatch(n -> n.startsWith("afk"));
            on(() -> {
                MC().gameSettings.pauseOnLostFocus = false;
                MC().gameSettings.hideGUI = false;
                WorldSettings world = new WorldSettings(1, GameType.SURVIVAL, wild, false, wild ? WorldType.DEFAULT : WorldType.FLAT).enableCommands();
                String folder = "kyrox-test-" + System.currentTimeMillis();
                if (SERVER == null) MC().launchIntegratedServer(folder, "Kyrox Client-Test", world);
                else MC().displayGuiScreen(new net.minecraft.client.multiplayer.GuiConnecting(new GuiMainMenu(), MC(), new net.minecraft.client.multiplayer.ServerData("Testserver", SERVER, false)));
            });
            LOG.info("SELFTEST window active: {}, master volume: {}", get(() -> org.lwjgl.opengl.Display.isActive()),
                    get(() -> MC().gameSettings.getSoundLevel(SoundCategory.MASTER)));
            until(() -> MC().player != null && MC().world != null && MC().currentScreen == null, 600);
            sleep(60);
            for (String c : Arrays.asList("difficulty normal", "gamerule doMobSpawning false", "gamerule doDaylightCycle false",
                    "gamerule doWeatherCycle false", "gamerule keepInventory true", "time set 6000", "weather clear")) cmd(c);
            // RLCraft locks good gear behind levels.
            if (net.minecraftforge.fml.common.Loader.isModLoaded("reskillable")) for (String skill : Arrays.asList("mining", "gathering", "attack", "defense", "building", "farming", "agility", "magic"))
                cmd("reskillable setskilllevel @p reskillable." + skill + " 32");
            part(parts, "menu", this::menu);
            part(parts, "notes", this::notes);
            part(parts, "basic", this::basic);
            part(parts, "items", this::items);
            part(parts, "farm", this::farm);
            part(parts, "losing", this::losing);
            part(parts, "auras", this::auras);
            part(parts, "axe", this::axe);
            part(parts, "tools", this::tools);
            part(parts, "shield", this::shield);
            part(parts, "lead", this::lead);
            part(parts, "creepers", this::creepers);
            part(parts, "leaps", this::leaps);
            part(parts, "jobpause", this::jobpause);
            part(parts, "criticals", this::criticals);
            part(parts, "hunger", this::hunger);
            part(parts, "timing", this::timing);
            part(parts, "bunker", this::bunker);
            part(parts, "fight", this::fight);
            part(parts, "baritone", this::baritone);
            part(parts, "rest", this::rest);
            part(parts, "again", this::again);
            part(parts, "tactics", this::tactics);
            part(parts, "group", this::group);
            part(parts, "walls", this::walls);
            part(parts, "through", this::through);
            part(parts, "bridge", this::bridge);
            part(parts, "antifall", this::antifall);
            part(parts, "chests", this::chests);
            part(parts, "restock", this::restock);
            part(parts, "lake", this::lake);
            part(parts, "siege", this::siege);
            part(parts, "flee", this::flee);
            part(parts, "witch", this::witch);
            part(parts, "sight", this::sight);
            part(parts, "input", this::input);
            if (SERVER != null && parts.contains("stopserver")) cmd("stop");
            part(parts, "flight", this::flight);
            part(parts, "afkshort", () -> afk(1, 2, 0));
            part(parts, "afkcheck", () -> afk(4, 3, 0));
            part(parts, "afkone", () -> afk(1, 4, 8));
            part(parts, "afkstress", () -> afk(4, 3, 20));
            part(parts, "afk", () -> afk(4, 30, 60));
        } catch (Throwable e) {
            LOG.error("SELFTEST aborted", e);
            failed++;
        }
        LOG.info("SELFTEST done, {} failed", failed);
        if (Boolean.getBoolean("kyrox.selftest.stay")) return;
        MC().addScheduledTask(() -> MC().shutdown());
    }

    private void part(List<String> parts, String name, Step s) {
        if (!parts.contains(name)) return;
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
    }

    // ---- Tools ----

    /** Waits long, because a big pack loads for minutes without a tick. */
    private static <T> T get(Callable<T> s) {
        try {
            return MC().addScheduledTask(s).get(600, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void on(Runnable r) { get(() -> { r.run(); return true; }); }

    private static void server(Consumer<IntegratedServer> action) {
        IntegratedServer server = MC().getIntegratedServer();
        try {
            server.addScheduledTask(() -> action.accept(server)).get();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void cmd(String c) {
        if (SERVER != null) {
            on(() -> p().sendChatMessage("/" + c));
            try { sleep(2); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return;
        }
        server(s -> s.getCommandManager().executeCommand(s, c));
    }

    /** 1.12 has no damage command. */
    private static void hurt(Function source, float amount) {
        server(s -> {
            EntityPlayerMP player = s.getPlayerList().getPlayers().get(0);
            player.hurtResistantTime = 0;
            // First Aid sends magic to random parts, and an empty head kills. So every part loses the same share first.
            boolean parts = amount > 6 && net.minecraftforge.fml.common.Loader.isModLoaded("firstaid");
            if (parts) share(player, (player.getHealth() - amount) / player.getMaxHealth());
            player.attackEntityFrom(source.of(player), parts ? 0.1f : amount);
        });
    }

    private static void share(EntityPlayerMP player, float left) {
        try {
            Object capability = Class.forName("ichttt.mods.firstaid.api.CapabilityExtendedHealthSystem").getField("INSTANCE").get(null);
            Object model = player.getCapability((net.minecraftforge.common.capabilities.Capability<?>) capability, null);
            Class<?> part = Class.forName("ichttt.mods.firstaid.api.damagesystem.AbstractDamageablePart");
            for (Object o : (Iterable<?>) model) part.getField("currentHealth").setFloat(o, (int) part.getMethod("getMaxHealth").invoke(o) * left);
            Class.forName("ichttt.mods.firstaid.api.damagesystem.AbstractPlayerDamageModel").getMethod("scheduleResync").invoke(model);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private interface Function { DamageSource of(EntityPlayerMP player); }

    private static final java.util.Set<String> NUMBERLESS = new java.util.HashSet<>();
    private static float seen = 20;
    private static final ArrayDeque<String> SLOTS = new ArrayDeque<>();

    /** Every loss of health while mining unattended. 1.12 does not tell the client the cause. */
    private static void watchHealth() {
        EntityPlayerSP p = p();
        if (!m("afkmining").active()) return;
        // Baritone crashes the game at a state without a number.
        for (net.minecraft.util.math.BlockPos at : net.minecraft.util.math.BlockPos.getAllInBox(p.getPosition().add(-6, -4, -6), p.getPosition().add(6, 6, 6))) {
            net.minecraft.block.state.IBlockState state = p.world.getBlockState(at);
            if (net.minecraft.block.Block.BLOCK_STATE_IDS.get(state) < 0 && NUMBERLESS.add(state + " " + state.getBlock().getClass().getName())) LOG.info("SELFTEST state without a number: {} block {} {} {} at {}", state, state.getBlock().getClass().getName(), state.getMaterial() == net.minecraft.block.material.Material.WATER, state.getBlock() == net.minecraft.init.Blocks.FLOWING_WATER, at);
        }
        float now = p.getHealth();
        if (now < seen) {
            LOG.info("SELFTEST hurt {} -> {}, bunker {} closed {}, fight: {}, near {}, at {}, charge {}, hand {}, ground {}, slots last second {}", seen, now,
                    Modules.SHELTER.running(), Modules.SHELTER.closed(), Modules.AUTO_FIGHT.status(),
                    Targets.near(p, 10, false, false, false).stream().map(e -> type(e) + String.format(" %.1f", Targets.distance(p, e))).collect(java.util.stream.Collectors.toList()),
                    p.getPosition(), p.getCooledAttackStrength(0), p.getHeldItemMainhand().getItem().getRegistryName(), p.onGround, SLOTS);
        }
        SLOTS.add(p.inventory.currentItem + "/" + p.getCooledAttackStrength(0));
        if (SLOTS.size() > 20) SLOTS.removeFirst();
        seen = now;
    }

    private static void sleep(int ticks) throws InterruptedException { Thread.sleep(ticks * 50L); }
    private static EntityPlayerSP p() { return MC().player; }
    private static Vec3d position() { return get(() -> p().getPositionVector()); }
    private static float health() { return get(() -> p().getHealth()); }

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

    private static Module m(String id) { return Modules.ALL.stream().filter(m -> m.id.equals(id)).findFirst().orElseThrow(IllegalStateException::new); }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void set(String id, String key, Object v) {
        on(() -> ((Setting) m(id).settings.stream().filter(s -> s.key.equals(key)).findFirst().orElseThrow(IllegalStateException::new)).value = v);
    }

    private static void turn(String id, boolean on) throws InterruptedException {
        on(() -> m(id).enabled.value = on);
        sleep(4);
    }

    private static void key(net.minecraft.client.settings.KeyBinding key, boolean down) {
        on(() -> net.minecraft.client.settings.KeyBinding.setKeyBindState(key.getKeyCode(), down));
    }

    /** Empty flat place (the flat world's surface is y 3), healthy player with nothing on, everything off. */
    private void reset() throws InterruptedException {
        on(() -> {
            Modules.ALL.forEach(m -> { if (!m.action) m.enabled.value = false; });
            MC().displayGuiScreen(null);
        });
        sleep(4);
        cmd("kill @e[type=!player]");
        cmd("gamemode survival @p");
        cmd("clear @p");
        cmd("effect @p clear");
        cmd("fill -24 3 -24 24 3 24 grass");
        cmd("fill -24 4 -24 24 12 24 air");
        cmd("tp @p 0.5 4 0.5 0 0");
        cmd("effect @p instant_health 1 10 true");
        cmd("effect @p saturation 1 10 true");
        sleep(20);
        cmd("kill @e[type=item]");
        cmd("effect @p clear");
        sleep(5);
    }

    private static void slot(String slot, String item) {
        cmd("replaceitem entity @p slot." + slot + " " + item);
    }

    private static void equip(boolean shield) throws InterruptedException {
        slot("armor.head", "iron_helmet");
        slot("armor.chest", "iron_chestplate");
        slot("armor.legs", "iron_leggings");
        slot("armor.feet", "iron_boots");
        slot("hotbar.0", "diamond_sword");
        slot("hotbar.1", "diamond_pickaxe");
        slot("hotbar.2", "cooked_beef 16");
        slot("hotbar.3", "cobblestone 64");
        slot("hotbar.4", "golden_apple 4");
        if (shield) slot("weapon.offhand", "shield");
        sleep(10);
    }

    private static int count(String item) {
        Item i = Item.getByNameOrId("minecraft:" + item);
        return get(() -> {
            int n = 0;
            for (int s = 0; s < p().inventory.getSizeInventory(); s++) {
                ItemStack stack = p().inventory.getStackInSlot(s);
                if (stack.getItem() == i) n += stack.getCount();
            }
            return n;
        });
    }

    private static String type(Entity e) {
        return EntityList.getKey(e) == null ? "?" : EntityList.getKey(e).getPath();
    }

    /** Which hotbar item lands the hits, with a tool beside the weapon that is quicker but weaker. */
    /** Blows of mobs at the player as the server counts them: kept off by the shield, landed, and the health they took. */
    private static final java.util.concurrent.atomic.AtomicInteger BLOCKED = new java.util.concurrent.atomic.AtomicInteger(), LANDED = new java.util.concurrent.atomic.AtomicInteger();
    private static volatile double damage;

    /** Blocks the server saw broken, as "block tool". */
    private static final java.util.concurrent.ConcurrentHashMap<String, Integer> BROKEN = new java.util.concurrent.ConcurrentHashMap<>();

    private static void count() {
        MinecraftForge.EVENT_BUS.register(new Object() {
            @SubscribeEvent public void broken(net.minecraftforge.event.world.BlockEvent.BreakEvent e) {
                BROKEN.merge(e.getState().getBlock().getRegistryName().getPath() + " " + e.getPlayer().getHeldItemMainhand().getItem().getRegistryName().getPath(), 1, Integer::sum);
            }

            private boolean open;

            /** A blow that is not followed by damage was blocked. */
            @SubscribeEvent public void attack(net.minecraftforge.event.entity.living.LivingAttackEvent e) {
                open = e.getEntityLiving() instanceof EntityPlayerMP && e.getSource().getImmediateSource() instanceof EntityLivingBase && !e.getSource().isExplosion()
                        && e.getEntityLiving().hurtResistantTime <= e.getEntityLiving().maxHurtResistantTime / 2;
                if (open) BLOCKED.incrementAndGet();
            }

            @SubscribeEvent public void damage(net.minecraftforge.event.entity.living.LivingDamageEvent e) {
                if (!(e.getEntityLiving() instanceof EntityPlayerMP) || e.getAmount() <= 0) return;
                damage += e.getAmount();
                if (!open || !(e.getSource().getImmediateSource() instanceof EntityLivingBase)) return;
                open = false;
                BLOCKED.decrementAndGet();
                LANDED.incrementAndGet();
            }
        });
    }

    /** Two walkers at a time until fifty blows were struck. */
    private void shield() throws Exception {
        shield(0, 2, 50);
    }

    /** What the lead costs and brings, against one and two. */
    private void lead() throws Exception {
        for (int foes = 1; foes <= 2; foes++) for (double ahead : new double[] {0.3, 0.4, 0.5}) shield(ahead, foes, 40);
        set("autofight", "schildvorlauf", 0.5);
    }

    private void shield(double ahead, int foes, int blows) throws Exception {
        reset();
        if (ahead > 0) set("autofight", "schildvorlauf", ahead);
        equip(true);
        slot("hotbar.0", "wooden_sword");
        set("autofight", "mutauto", false);
        set("autofight", "mut", 1.0);
        cmd("time set 18000");
        BLOCKED.set(0);
        LANDED.set(0);
        turn("autofight", true);
        long start = System.currentTimeMillis();
        int before = deaths, ticks = 0, up = 0, killed = -foes;
        while (BLOCKED.get() + LANDED.get() < blows && System.currentTimeMillis() - start < 300000) {
            long here = alive("zombie");
            for (long i = here; i < foes; i++) {
                summon("zombie", (i * 6 - 3) + " 4 7", "iron_helmet", "");
                killed++;
            }
            cmd("effect @p instant_health 1 2 true");
            // Zombies of some packs do not see far enough to follow.
            if (get(() -> Math.abs(p().posX) + Math.abs(p().posZ) > 8)) cmd("tp @p 0.5 4 0.5");
            for (int i = 0; i < 20; i++) {
                if (get(() -> Modules.AUTO_FIGHT.defending())) {
                    ticks++;
                    if (get(() -> Hands.isShield(p().getActiveItemStack()))) up++;
                }
                sleep(1);
            }
        }
        int kept = BLOCKED.get(), hit = LANDED.get();
        double seconds = (System.currentTimeMillis() - start) / 1000.0;
        check("shield against " + foes + (ahead > 0 ? " with " + ahead + " s" : ""), kept + hit >= blows && kept >= 0.6 * (kept + hit), String.format("%d of %d blows blocked = %.0f %%, shield up %.0f %% of the fight, %d killed in %.0f s, deaths %d",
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
                cmd("fill -4 3 -4 5 8 5 obsidian");
                cmd("fill -3 4 -3 4 8 4 air");
                sleep(5);
                turn("autofight", true);
                damage = 0;
                int before = deaths;
                cmd("summon creeper " + (side.equals("side") ? "3.3 4 0.5" : side.equals("front") ? "0.5 4 3.3" : "0.5 4 -2.3") + " {ignited:1b}");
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
        cmd("fill -4 3 -4 5 8 5 air");
        reset();
    }

    /** With Criticals on nobody has to jump. */
    private void leaps() throws Exception {
        for (boolean on : new boolean[] {true, false}) {
            reset();
            equip(false);
            slot("hotbar.0", "wooden_sword");
            set("autofight", "mutauto", false);
            set("autofight", "mut", 1.0);
            cmd("time set 18000");
            turn("criticals", on);
            turn("autofight", true);
            int jumps = 0, killed = 0;
            boolean ground = true;
            for (int i = 0; i < 6; i++) {
                summon("zombie", "0 4 7", "iron_helmet", "");
                sleep(5);
                long end = System.currentTimeMillis() + 15000;
                while (alive("zombie") > 0 && System.currentTimeMillis() < end) {
                    boolean now = get(() -> p().onGround);
                    if (ground && !now && get(() -> p().motionY > 0.2)) jumps++;
                    ground = now;
                    sleep(1);
                }
                if (alive("zombie") == 0) killed++;
                cmd("effect @p instant_health 1 2 true");
            // Zombies of some packs do not see far enough to follow.
            if (get(() -> Math.abs(p().posX) + Math.abs(p().posZ) > 8)) cmd("tp @p 0.5 4 0.5");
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
        for (int i = 0; i < 28; i++) cmd("setblock " + (i % 7 * 3 - 9) + " 4 " + (8 + i / 7 * 3) + " diamond_ore");
        set("abbauen", "bloecke", new java.util.ArrayList<>(java.util.Arrays.asList("minecraft:diamond_ore")));
        cmd("time set 18000");
        turn("autofight", true);
        on(() -> m("abbauen").run(p()));
        check("job begins", until(() -> drives(), 20), "");
        for (int run = 1; run <= 3; run++) {
            until(() -> drives(), 20);
            cmd("execute @p ~ ~ ~ summon zombie ~3 ~ ~4 {PersistenceRequired:1b," + String.format(HEAD, "iron_helmet") + "}");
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
                        cmd("execute @p ~ ~ ~ summon zombie ~3 ~ ~4 {PersistenceRequired:1b," + String.format(HEAD, "iron_helmet") + "}");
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
        for (Entity e : MC().world.loadedEntityList) if (e instanceof net.minecraft.entity.monster.EntityZombie) d = Math.min(d, p().getDistance(e));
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
                var s = p().inventory.getStackInSlot(i);
                if (s.getItem().getRegistryName().getPath().equals(item)) return s.getItemDamage();
            }
            return -1;
        });
    }

    private void toolSet(String iron) throws Exception {
        reset();
        slot("hotbar.0", "diamond_sword");
        slot("hotbar.1", "diamond_pickaxe");
        slot("hotbar.2", "iron_axe");
        slot("hotbar.3", "diamond_axe");
        slot("hotbar.4", "iron_shovel");
        slot("hotbar.5", "diamond_shovel");
        if (iron != null) slot("inventory.4", iron);
        slot("weapon.offhand", "shield");
        slot("inventory.20", "bread 32");
        BROKEN.clear();
        sleep(10);
    }

    private static final String[] MINED = {"stone", "cobblestone", "iron_ore", "diamond_ore", "log", "gravel"};

    /** @param each number of every kind */
    private void field(int each) {
        for (int i = 0; i < MINED.length * each; i++) cmd("setblock " + (i % 10 - 5) + " " + (4 + i / 10 % 2) + " " + (4 + i / 20 * 2) + " " + MINED[i % MINED.length]);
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
            MC().displayGuiScreen(screen[0] = new MenuScreen());
            screen[0].show(Module.Category.ALLTAG, m("autotool"));
        });
        shot("panel-autotool");
        on(() -> screen[0].showTools("stein"));
        shot("tools");
        on(() -> MC().displayGuiScreen(null));

        // 102 blocks, with a fight in between.
        field(17);
        turn("autofight", true);
        on(() -> m("abbauen").run(p()));
        until(() -> broken("stone", null) + broken("iron_ore", null) >= 6, 40);
        boolean own = get(() -> baritone.api.BaritoneAPI.getSettings().assumeExternalAutoTool.value);
        summon("zombie", "~3 ~ ~3", "iron_helmet", "");
        boolean done = mined(17, 240);
        sleep(5);
        int soft = broken("stone", "iron_pickaxe") + broken("cobblestone", "iron_pickaxe"), ores = broken("iron_ore", "diamond_pickaxe") + broken("diamond_ore", "diamond_pickaxe");
        check("every block with its tool", done && soft == 34 && ores == 34 && broken("log", "iron_axe") == 17 && broken("gravel", "iron_shovel") == broken("gravel", null), new java.util.TreeMap<>(BROKEN).toString());
        check("wear of the pickaxes", worn("iron_pickaxe") == soft && worn("diamond_pickaxe") == ores, "iron " + worn("iron_pickaxe") + ", diamond " + worn("diamond_pickaxe") + ", sword " + worn("diamond_sword"));
        check("the zombie died", alive("zombie") == 0, "");
        on(BaritoneLink::stop);
        sleep(5);
        check("baritone's setting is back", own && !get(() -> baritone.api.BaritoneAPI.getSettings().assumeExternalAutoTool.value), "");
        turn("autofight", false);

        for (String[] c : new String[][] {{"missing", null}, {"nearly broken", "iron_pickaxe 1 243"}}) {
            toolSet(c[1]);
            field(3);
            on(() -> m("abbauen").run(p()));
            done = mined(3, 60);
            check("chosen tool is " + c[0], done && broken("stone", "diamond_pickaxe") == 3 && broken("log", "iron_axe") == 3, new java.util.TreeMap<>(BROKEN).toString());
            on(BaritoneLink::stop);
        }

        toolSet("iron_pickaxe");
        assign("", iron, "", "");
        cmd("setblock 0 4 4 obsidian");
        cmd("setblock 2 4 4 iron_ore");
        set("abbauen", "bloecke", new java.util.ArrayList<>(List.of("minecraft:obsidian", "minecraft:iron_ore")));
        on(() -> m("abbauen").run(p()));
        until(() -> broken("obsidian", null) == 1 && broken("iron_ore", null) == 1, 60);
        check("too weak for obsidian", broken("obsidian", "diamond_pickaxe") == 1 && broken("iron_ore", "iron_pickaxe") == 1, new java.util.TreeMap<>(BROKEN).toString());
        on(BaritoneLink::stop);

        // Two of the same kind, only the enchantment differs; by hand with AutoTool.
        toolSet(null);
        slot("hotbar.6", "diamond_pickaxe 1 0 {ench:[{id:35s,lvl:3s}]}");
        sleep(5);
        String fortune = get(() -> com.sxwxbxr.kyrox.modules.Items.AutoTool.describe(p().inventory.getStackInSlot(6)));
        assign("", fortune, "", "");
        cmd("setblock 0 5 2 iron_ore");
        cmd("tp @p 0.5 4 0.5 0 20");
        turn("autotool", true);
        sleep(5);
        BlockPos ore = new BlockPos(0, 5, 2);
        on(() -> MC().playerController.clickBlock(ore, net.minecraft.util.EnumFacing.NORTH));
        for (int i = 0; i < 100 && broken("iron_ore", null) == 0; i++) {
            on(() -> MC().playerController.onPlayerDamageBlock(ore, net.minecraft.util.EnumFacing.NORTH));
            sleep(1);
        }
        check("tells enchantments apart", broken("iron_ore", null) == 1 && get(() -> p().inventory.getStackInSlot(6).getItemDamage()) == 1, fortune);
        assign("", "", "", "");
    }

    private void axe() throws Exception {
        List<List<String>> kits = Arrays.asList(Arrays.asList("iron_pickaxe", "stone_axe"), Arrays.asList("stone_axe", "iron_pickaxe", "iron_shovel"),
                Arrays.asList("iron_pickaxe", "iron_axe", "iron_sword"));
        for (List<String> kit : kits) {
            for (String mode : Arrays.asList("killaura", "killaura autotool", "multiaura", "tpaura", "autofight")) {
                reset();
                for (int i = 0; i < kit.size(); i++) slot("hotbar." + i, kit.get(i));
                for (int i = 0; i < 3; i++) summon("zombie", (i - 1) * 1.5 + " 4 " + (mode.equals("tpaura") ? 7 : 2.5), "stone_button", ",NoAI:1b");
                on(() -> p().inventory.currentItem = 0);
                boolean digs = mode.endsWith("autotool");
                if (digs) {
                    cmd("fill -3 3 -3 3 3 3 obsidian");
                    cmd("tp @p 0.5 4 0.5 0 90");
                }
                sleep(30);
                // Without armour three zombies are a reason to run, which is not the question here.
                set("autofight", "mutauto", false);
                set("autofight", "mut", 1.0);
                for (String m : mode.split(" ")) turn(m, true);
                long start = System.currentTimeMillis();
                int switches = 0, slot = get(() -> p().inventory.currentItem);
                double left = 60;
                java.util.Map<String, Integer> hits = new TreeMap<>();
                while (left > 0 && System.currentTimeMillis() - start < 20000) {
                    if (digs) on(() -> net.minecraft.client.settings.KeyBinding.setKeyBindState(MC().gameSettings.keyBindAttack.getKeyCode(), true));
                    int now = get(() -> p().inventory.currentItem);
                    double health = get(() -> {
                        double sum = 0;
                        for (net.minecraft.entity.Entity e : MC().world.loadedEntityList)
                            if (e instanceof net.minecraft.entity.monster.EntityZombie && ((EntityLivingBase) e).isEntityAlive()) sum += ((EntityLivingBase) e).getHealth();
                        return sum;
                    });
                    if (now != slot) switches++;
                    if (health < left) hits.merge(slot < kit.size() ? kit.get(slot).replaceAll(".*:", "") : "hand", 1, Integer::sum);
                    slot = now;
                    left = health;
                    sleep(1);
                }
                on(() -> net.minecraft.client.settings.KeyBinding.setKeyBindState(MC().gameSettings.keyBindAttack.getKeyCode(), false));
                check("axe " + mode + " " + kit, left <= 0 && hits.keySet().stream().noneMatch(h -> h.contains("pickaxe") || h.contains("shovel")) && switches <= 1,
                        String.format("%.1f s, %d switches, hits %s", (System.currentTimeMillis() - start) / 1000.0, switches, hits));
                for (String m : mode.split(" ")) turn(m, false);
                set("autofight", "mutauto", true);
            }
        }
    }

    /** Only on the client thread. */
    private static long alive0(String type) {
        return MC().world.loadedEntityList.stream().filter(e -> e instanceof EntityLivingBase && ((EntityLivingBase) e).isEntityAlive() && type(e).equals(type)).count();
    }

    private static long alive(String type) {
        return get(() -> alive0(type));
    }

    private static void grab(String name) {
        ScreenShotHelper.saveScreenshot(MC().gameDir, "hc-" + name + ".png", MC().displayWidth, MC().displayHeight, MC().getFramebuffer());
    }

    private static void shot(String name) throws InterruptedException {
        sleep(12);
        on(() -> grab(name));
        sleep(4);
    }

    private static final String HEAD = "ArmorItems:[{},{},{},{id:\"minecraft:%s\",Count:1b}]";

    /** A monster that the noon sun cannot burn. */
    private static void summon(String mob, String at, String head, String more) {
        cmd("summon " + mob + " " + at + " {PersistenceRequired:1b," + String.format(HEAD, head) + more + "}");
    }

    private static final String BOW = ",HandItems:[{id:\"minecraft:bow\",Count:1b},{}]";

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
        on(() -> MC().displayGuiScreen(screen[0] = new MenuScreen()));
        shot("notes-hint");
        on(() -> screen[0].showNotes(0, 0));
        shot("notes-newest");
        on(() -> screen[0].showNotes(0, 1e4));
        shot("notes-values");
        on(() -> screen[0].showNotes(2, 0));
        shot("notes-older");
        on(() -> {
            MC().displayGuiScreen(null);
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
            MC().displayGuiScreen(screen[0] = new MenuScreen());
        });
        for (Module.Category c : Module.Category.values()) {
            on(() -> screen[0].show(c, null));
            shot("menu-" + c.name().toLowerCase());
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
        on(() -> screen[0].show(Module.Category.SEHEN, m("xray")));
        shot("panel-xray");
        on(() -> screen[0].show(Module.Category.BARITONE, m("abbauen")));
        shot("panel-abbauen");
        int before = get(() -> MC().gameSettings.guiScale);
        for (int scale = 1; scale <= 4; scale++) {
            int s = scale;
            on(() -> {
                MC().gameSettings.guiScale = s;
                MC().displayGuiScreen(screen[0] = new MenuScreen());
                screen[0].show(Module.Category.ALLTAG, null);
            });
            shot("scale" + s);
        }
        on(() -> MC().gameSettings.guiScale = before);
    }

    private void basic() throws Exception {
        turn("fullbright", true);
        cmd("setblock 3 1 5 diamond_ore");
        cmd("setblock 2 1 6 iron_ore");
        cmd("setblock -3 4 5 chest");
        summon("zombie", "-1 4 8", "stone_button", ",NoAI:1b,Silent:1b");
        cmd("tp @p 0.5 4 0.5 0 25");
        turn("xray", true);
        turn("esp", true);
        sleep(60);
        shot("xray-esp");
        turn("xray", false);
        turn("esp", false);
        cmd("kill @e[type=zombie]");

        turn("nofall", true);
        cmd("tp @p 0.5 24 0.5");
        sleep(60);
        check("nofall 20 blocks", health() >= 20, health());
        turn("nofall", false);

        turn("antiknockback", true);
        summon("zombie", "2 4 0.5", "stone_button", ",NoAI:1b,Tags:[\"k\"]");
        sleep(5);
        double x = position().x;
        hurt(player -> DamageSource.causeMobDamage(player.world.getEntitiesWithinAABB(net.minecraft.entity.monster.EntityZombie.class,
                player.getEntityBoundingBox().grow(8)).get(0)), 1);
        sleep(15);
        check("antiknockback", Math.abs(position().x - x) < 0.05, position().x - x);
        turn("antiknockback", false);
        cmd("kill @e[type=zombie]");

        turn("antiblind", true);
        turn("antiwobble", true);
        cmd("effect @p blindness 20");
        cmd("effect @p nausea 20");
        sleep(20);
        shot("antiblind");
        cmd("effect @p clear");

        turn("anticactus", true);
        cmd("setblock 1 3 0 sand");
        for (int y = 4; y < 7; y++) cmd("setblock 1 " + y + " 0 cactus");
        cmd("effect @p instant_health 1 5 true");
        sleep(10);
        // First Aid does not heal everything at once.
        float whole = health();
        cmd("tp @p 0.5 4 0.5 -90 0");
        key(MC().gameSettings.keyBindForward, true);
        sleep(40);
        key(MC().gameSettings.keyBindForward, false);
        check("anticactus", health() >= whole && position().x > 0.6 && position().x < 1, whole + " -> " + health() + " at " + position());
        turn("anticactus", false);
        cmd("setblock 1 4 0 air");

        cmd("fill -4 3 3 4 3 12 water");
        cmd("tp @p 0.5 4 1.5 0 0");
        turn("jesus", true);
        key(MC().gameSettings.keyBindForward, true);
        sleep(30);
        check("jesus walks on water", position().y > 3.7 && position().z > 4, position());
        key(MC().gameSettings.keyBindForward, false);
        turn("jesus", false);

        reset();
        cmd("fill -4 4 6 4 4 9 stone");
        turn("step", true);
        turn("speed", true);
        key(MC().gameSettings.keyBindForward, true);
        double z = position().z;
        sleep(20);
        double way = position().z - z;
        check("step climbs a block", until(() -> p().posY > 4.9, 3), position());
        check("speed is faster than walking (4.3 blocks/s)", way > 5, way);
        key(MC().gameSettings.keyBindForward, false);
        turn("step", false);
        turn("speed", false);

        cmd("tp @p 0.5 14 0.5");
        turn("flight", true);
        sleep(60);
        check("flight stays up", position().y > 12, position().y);
        turn("flight", false);
        sleep(60);
    }

    /** Everything that decides whether an item can be used. */
    private static String what() {
        return get(() -> {
            StringBuilder out = new StringBuilder(" screen " + MC().currentScreen + ", container " + p().openContainer + ", using " + Hands.using() + ", hand active " + p().isHandActive()
                    + ", offhand " + p().getHeldItemOffhand() + ", food slot " + Use.food(p()) + ", items");
            for (int i = 0; i < 36; i++) if (!p().inventory.getStackInSlot(i).isEmpty()) out.append(' ').append(i).append('=').append(p().inventory.getStackInSlot(i));
            return out.toString();
        });
    }

    private void items() throws Exception {
        cmd("give @p totem_of_undying");
        turn("autototem", true);
        check("autototem fills the offhand", until(() -> p().getHeldItemOffhand().getItem() == net.minecraft.init.Items.TOTEM_OF_UNDYING, 5), what());
        turn("autototem", false);
        cmd("clear @p");

        cmd("give @p cooked_beef 5");
        cmd("effect @p hunger 6 200 true");
        sleep(130);
        int food = get(() -> p().getFoodStats().getFoodLevel());
        turn("autoeat", true);
        check("autoeat", until(() -> p().getFoodStats().getFoodLevel() > food, 10), "from " + food + " to " + get(() -> p().getFoodStats().getFoodLevel()) + what());
        turn("autoeat", false);

        reset();
        cmd("setblock 0 4 2 chest 0 replace {Items:[{Slot:0b,id:\"minecraft:diamond\",Count:5b},{Slot:13b,id:\"minecraft:gold_ingot\",Count:7b}]}");
        turn("autosteal", true);
        sleep(5);
        on(() -> MC().playerController.processRightClickBlock(p(), MC().world, new BlockPos(0, 4, 2), EnumFacing.NORTH, new Vec3d(0.5, 4.5, 2), EnumHand.MAIN_HAND));
        sleep(40);
        check("autosteal", count("diamond") == 5 && count("gold_ingot") == 7, count("diamond") + " diamonds, " + count("gold_ingot") + " gold");
        turn("autosteal", false);
        on(() -> p().closeScreen());

        reset();
        slot("inventory.3", "dirt 10");
        slot("inventory.20", "dirt 10");
        slot("inventory.9", "stone 5");
        sleep(10);
        on(() -> m("sortieren").run(p()));
        sleep(60);
        check("sort merges stacks", get(() -> p().inventory.mainInventory.stream().filter(s -> !s.isEmpty()).count()) == 2, "");

        farm();
    }

    private void farm() throws Exception {
        reset();
        cmd("fill -2 3 -2 2 3 2 farmland 7");
        cmd("fill -2 4 -2 2 4 2 wheat 7");
        cmd("setblock 0 4 0 air");
        cmd("give @p wheat_seeds 16");
        sleep(10);
        turn("autofarm", true);
        sleep(200);
        // How much is picked up depends on where it falls, so the field itself counts.
        int[] field = get(() -> {
            int ripe = 0, young = 0;
            for (BlockPos pos : BlockPos.getAllInBox(new BlockPos(-2, 4, -2), new BlockPos(2, 4, 2))) {
                net.minecraft.block.state.IBlockState state = MC().world.getBlockState(pos);
                if (!(state.getBlock() instanceof net.minecraft.block.BlockCrops)) continue;
                if (((net.minecraft.block.BlockCrops) state.getBlock()).isMaxAge(state)) ripe++;
                else young++;
            }
            return new int[] {ripe, young};
        });
        check("autofarm harvests", field[0] == 0 && (field[1] >= 20 || count("wheat_seeds") == 0), field[0] + " ripe left, " + field[1] + " planted, " + count("wheat") + " wheat, " + count("wheat_seeds") + " seeds");
        turn("autofarm", false);
    }

    /** A lost fight: without totem and apples the shelter has to save the player, with and without material. */
    private void losing() throws Exception {
        for (boolean blocks : new boolean[] {true, false}) {
            reset();
            slot("hotbar.0", "wooden_sword");
            slot("hotbar.2", "cooked_beef 16");
            if (blocks) slot("hotbar.3", "cobblestone 64");
            cmd("time set 18000");
            for (int i = 0; i < 4; i++) summon("zombie", (i * 2 - 3) + " 4 7", "iron_helmet", "");
            hurt(player -> DamageSource.MAGIC, 12);
            sleep(5);
            int before = deaths;
            boolean[] built = new boolean[1];
            turn("autofight", true);
            until(() -> {
                built[0] |= Modules.SHELTER.running();
                return deaths > before || alive0("zombie") == 0;
            }, 25);
            check(blocks ? "losing with blocks builds a shelter" : "losing without blocks survives 25 s", deaths == before && (built[0] || !blocks),
                    "health " + health() + ", zombies left " + alive("zombie") + ", status " + get(() -> Modules.AUTO_FIGHT.status()));
            turn("autofight", false);
            on(Modules.SHELTER::reset);
            cmd("time set 6000");
        }
    }

    private void auras() throws Exception {
        for (String aura : Arrays.asList("killaura", "multiaura", "tpaura")) {
            reset();
            equip(false);
            boolean far = aura.equals("tpaura");
            for (int i = 0; i < 3; i++) summon("zombie", (i - 1) * 1.5 + " 4 " + (far ? 7 : 2.5), "stone_button", ",NoAI:1b");
            cmd("summon villager -1.5 4 -1.5 {NoAI:1b}");
            cmd("summon cow 1.5 4 -1.5 {NoAI:1b}");
            cmd("summon wolf 0 4 -2 {NoAI:1b,OwnerUUID:\"00000000-0000-0000-0000-000000000001\"}");
            sleep(10);
            long start = System.currentTimeMillis();
            turn(aura, true);
            boolean gone = until(() -> alive0("zombie") == 0, 25);
            check(aura, gone && alive("villager") == 1 && alive("cow") == 1 && alive("wolf") == 1,
                    String.format("%.1f s, zombies %d, villager %d, cow %d, wolf %d", (System.currentTimeMillis() - start) / 1000.0, alive("zombie"), alive("villager"), alive("cow"), alive("wolf")));
            turn(aura, false);
        }
    }

    private static final java.util.concurrent.atomic.AtomicInteger RESETS = new java.util.concurrent.atomic.AtomicInteger();

    /** Counts every position correction of the server. */
    private static void countResets() throws Exception {
        var channel = get(() -> p().connection.getNetworkManager().channel());
        if (channel.pipeline().get("resets") != null) return;
        channel.pipeline().addBefore("packet_handler", "resets", new io.netty.channel.ChannelInboundHandlerAdapter() {
            @Override public void channelRead(io.netty.channel.ChannelHandlerContext context, Object message) {
                if (message instanceof net.minecraft.network.play.server.SPacketPlayerPosLook) RESETS.incrementAndGet();
                context.fireChannelRead(message);
            }
        });
    }

    private static net.minecraft.entity.EntityLivingBase dummy() {
        for (net.minecraft.entity.Entity e : MC().world.loadedEntityList) if (e instanceof net.minecraft.entity.monster.EntityHusk) return (net.minecraft.entity.EntityLivingBase) e;
        return null;
    }

    private void criticals() throws Exception {
        on(() -> p().inventory.currentItem = 0);
        countResets();
        int before = RESETS.get();
        cmd("tp @p 0.5 4 0.5 0 0");
        sleep(10);
        check("the reset counter sees a teleport", RESETS.get() > before, RESETS.get() - before);
        dummyAt("0.5 4 2.5");
        series("without", false, false, 50);
        series("with", true, false, 50);
        for (String id : Arrays.asList("nofall", "speed", "antihunger")) turn(id, true);
        series("with, sprinting, NoFall, Speed, AntiHunger", true, true, 20);
        for (String id : Arrays.asList("nofall", "speed", "antihunger")) turn(id, false);
        autoFight();
        reset();
        cmd("replaceitem entity @p slot.hotbar.0 iron_sword");
        cmd("fill -3 10 -3 3 10 3 stone");
        cmd("tp @p 0.5 11 3.5 0 0");
        dummyAt("0.5 11 1.5");
        series("with, beside a cliff", true, false, 10);
    }

    /** Holds the attack key inside the game and counts what the target really loses; an iron sword takes 6 fully charged. */
    private double held(String name, boolean crit, int hits) throws Exception {
        turn("criticals", crit);
        turn("timing", true);
        cmd("entitydata @e[type=husk] {Health:1024f}");
        sleep(30);
        on(() -> { p().resetCooldown(); });
        int resets = RESETS.get(), landed = 0, full = 0, crits = 0, ticks = 0;
        double damage = 0;
        float was = get(() -> dummy().getHealth());
        for (; landed < hits && ticks < 60 * hits; ticks++) {
            on(() -> { Control.look(p(), dummy().getEntityBoundingBox().getCenter()); net.minecraft.client.settings.KeyBinding.setKeyBindState(MC().gameSettings.keyBindAttack.getKeyCode(), true); });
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
        on(() -> net.minecraft.client.settings.KeyBinding.setKeyBindState(MC().gameSettings.keyBindAttack.getKeyCode(), false));
        LOG.info("SELFTEST timing series {}: {} hits, {} full, {} critical, average damage {}, resets {}, {} checks", name, landed, full, crits, String.format("%.2f", damage / Math.max(1, landed)), RESETS.get() - resets, ticks);
        check("timing " + name, landed >= hits && full == landed && crits == (crit ? landed : 0) && RESETS.get() == resets, full + " of " + landed);
        return damage;
    }

    private void timing() throws Exception {
        on(() -> p().inventory.currentItem = 0);
        countResets();
        cmd("tp @p 0.5 4 0.5 0 0");
        dummyAt("0.5 4 2.5");
        held("alone", false, 50);
        held("with Criticals", true, 50);
        turn("killaura", true);
        held("with Criticals and Killaura", true, 20);
        turn("killaura", false);
        
        float before = get(() -> dummy().getHealth());
        on(() -> MC().displayGuiScreen(new net.minecraft.client.gui.inventory.GuiInventory(p())));
        for (int i = 0; i < 40; i++) { on(() -> net.minecraft.client.settings.KeyBinding.setKeyBindState(MC().gameSettings.keyBindAttack.getKeyCode(), true)); sleep(1); }
        on(() -> { net.minecraft.client.settings.KeyBinding.setKeyBindState(MC().gameSettings.keyBindAttack.getKeyCode(), false); MC().displayGuiScreen(null); });
        check("timing does nothing in a menu", get(() -> dummy().getHealth()) >= before, "");
        cmd("kill @e[type=husk]");
        sleep(25);
        cmd("summon villager 0.5 4 2.5 {NoAI:1b,Silent:1b}");
        sleep(20);
        for (int i = 0; i < 60; i++) { on(() -> { villager().ifPresent(v -> Control.look(p(), v.getEntityBoundingBox().getCenter())); net.minecraft.client.settings.KeyBinding.setKeyBindState(MC().gameSettings.keyBindAttack.getKeyCode(), true); }); sleep(1); }
        on(() -> net.minecraft.client.settings.KeyBinding.setKeyBindState(MC().gameSettings.keyBindAttack.getKeyCode(), false));
        check("timing spares villagers", get(() -> villager().map(v -> v.getHealth() == v.getMaxHealth()).orElse(false)), "");
        cmd("kill @e[type=villager]");
        turn("timing", false);
        turn("criticals", false);
    }

    private static java.util.Optional<net.minecraft.entity.EntityLivingBase> villager() {
        for (net.minecraft.entity.Entity e : MC().world.loadedEntityList) if (e instanceof net.minecraft.entity.passive.EntityVillager) return java.util.Optional.of((net.minecraft.entity.EntityLivingBase) e);
        return java.util.Optional.empty();
    }

    private void dummyAt(String at) throws InterruptedException {
        cmd("kill @e[type=husk]");
        sleep(25);
        cmd("summon husk " + at + " {NoAI:1b,Silent:1b,PersistenceRequired:1b,Health:1024f,Attributes:[{Name:\"generic.maxHealth\",Base:1024},{Name:\"generic.armor\",Base:0},{Name:\"generic.knockbackResistance\",Base:1}]}");
        cmd("replaceitem entity @p slot.hotbar.0 iron_sword");
        sleep(20);
    }

    private void series(String name, boolean module, boolean sprint, int hits) throws Exception {
        turn("criticals", module);
        cmd("entitydata @e[type=husk] {Health:1024f}");
        sleep(30);
        int resets = RESETS.get(), crits = 0, landed = 0;
        double damage = 0;
        float health = get(() -> p().getHealth()), hurt = 0;
        for (int i = 0; i < hits; i++) {
            until(() -> p().getCooledAttackStrength(0) >= 1, 5);
            on(() -> Control.look(p(), dummy().getEntityBoundingBox().getCenter()));
            sleep(3);
            float was = get(() -> dummy().getHealth());
            on(() -> {
                if (sprint) {
                    p().setSprinting(true);
                    p().connection.sendPacket(new net.minecraft.network.play.client.CPacketEntityAction(p(), net.minecraft.network.play.client.CPacketEntityAction.Action.START_SPRINTING));
                }
                Hands.attack(p(), dummy());
            });
            sleep(10);
            double lost = was - get(() -> dummy().getHealth());
            if (lost > 0.1) landed++;
            // Iron sword: 6, a critical hit 9.
            if (lost > 7.5) crits++;
            damage += lost;
            float now = get(() -> p().getHealth());
            hurt += Math.max(0, health - now);
            health = now;
        }
        LOG.info("SELFTEST crit series {}: {} hits, {} landed, {} critical, average damage {}, resets {}, own damage {}, seen share {}, on ground {}, y {}", name, hits, landed, crits,
                String.format("%.2f", damage / hits), RESETS.get() - resets, hurt, String.format("%.2f", get(() -> Modules.CRITICALS.share())), get(() -> p().onGround), get(() -> p().posY));
        boolean wanted = module && !name.contains("cliff");
        check("crits " + name, landed >= hits - 1 && RESETS.get() == resets && hurt == 0 && (wanted ? crits >= hits * 0.9 : crits == 0), crits + " of " + hits);
    }

    /** AutoFight on its own: how many of its hits are critical ones, and whether it still jumps. */
    private void autoFight() throws Exception {
        // Against 1024 health AutoFight would rightly run away.
        cmd("entitydata @e[type=husk] {Attributes:[{Name:\"generic.maxHealth\",Base:100}],Health:100f}");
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
                cmd("entitydata @e[type=husk] {Health:100f}");
                sleep(20);
                was = get(() -> dummy().getHealth());
                continue;
            }
            if (i % 100 == 0) LOG.info("SELFTEST crit autofight status: {}", get(() -> Modules.AUTO_FIGHT.status()));
            if (!get(() -> p().onGround)) air++;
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
            if (hill) cmd("fill -3 4 1 3 6 3 stone");
            // First Aid puts magic damage on a random body part and 14 on the head kills. A fall only takes feet and legs.
            hurt(player -> DamageSource.FALL, 14);
            cmd("effect @p hunger 1 1 true");
            sleep(10);
            int before = count("cobblestone");
            long start = System.currentTimeMillis();
            on(() -> m("bunker").run(p()));
            boolean closed = until(SelfTest::closed, 5);
            double took = (System.currentTimeMillis() - start) / 1000.0;
            check("bunker closes" + (hill ? " at a wall" : ""), closed, String.format("%.2f s, %d blocks", took, before - count("cobblestone")));
            shot("bunker-inside");
            boolean open = until(() -> !Modules.SHELTER.running(), 60);
            sleep(20);
            check("bunker heals and is taken back", open && health() > 15 && count("cobblestone") >= before - 1,
                    "health " + health() + ", cobblestone " + count("cobblestone") + " of " + before);
        }
    }

    private static boolean closed() {
        BlockPos f = new BlockPos(p());
        for (int[] o : new int[][] {{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {1, 1, 0}, {-1, 1, 0}, {0, 1, 1}, {0, 1, -1}, {0, 2, 0}, {0, -1, 0}})
            if (!MC().world.getBlockState(f.add(o[0], o[1], o[2])).getMaterial().blocksMovement()) return false;
        return true;
    }

    private void fight() throws Exception {
        TreeMap<String, List<String>> scenes = new TreeMap<>();
        scenes.put("1 zombie", Arrays.asList("zombie"));
        scenes.put("2 skeleton", Arrays.asList("skeleton"));
        scenes.put("3 zombie and skeleton", Arrays.asList("zombie", "skeleton"));
        scenes.put("4 three zombies", Arrays.asList("zombie", "zombie", "zombie"));
        scenes.put("5 creeper", Arrays.asList("creeper"));
        scenes.put("6 spider and witch", Arrays.asList("spider", "witch"));
        scenes.put("7 two skeletons", Arrays.asList("skeleton", "skeleton"));
        scenes.put("8 creeper with a name", Arrays.asList("creeper"));
        for (java.util.Map.Entry<String, List<String>> scene : scenes.entrySet()) {
            reset();
            equip(true);
            int i = 0;
            for (String mob : scene.getValue()) {
                String at = (i++ * 3 - 2) + " 4 11";
                if (mob.equals("zombie") || mob.equals("skeleton")) summon(mob, at, "iron_helmet", mob.equals("skeleton") ? BOW : "");
                else cmd("summon " + mob + " " + at + " {PersistenceRequired:1b}");
            }
            cmd("time set 18000");
            sleep(5);
            long start = System.currentTimeMillis();
            if (scene.getKey().contains("name")) cmd("entitydata @e[type=creeper] {CustomName:\"John\"}");
            turn("autofight", true);
            boolean[] taken = new boolean[1];
            int before = deaths;
            boolean over = until(() -> {
                EntityLivingBase target = Modules.AUTO_FIGHT.shownTarget();
                if (!taken[0] && target != null && p().getDistance(target) < 6) {
                    taken[0] = true;
                    grab("fight-" + scene.getKey().charAt(0));
                }
                return scene.getValue().stream().allMatch(t -> alive0(t) == 0) || deaths > before;
            }, 60);
            check("fight " + scene.getKey(), over && deaths == before, String.format("%.1f s, health %.1f, golden apples left %d, status %s",
                    (System.currentTimeMillis() - start) / 1000.0, health(), count("golden_apple"), get(() -> Modules.AUTO_FIGHT.status())));
            turn("autofight", false);
            cmd("time set 6000");
        }
    }

    // ---- AntiFall ----

    /** A platform that ends at x = 1 with the feet at 30, and beyond it: stone or lava the given depth below, or the void. */
    private void ledge(String below, int depth) throws Exception {
        on(() -> m("antifall").enabled.value = false);
        cmd("tp @p -1.5 40 0.5");
        cmd("fill -6 4 -6 14 42 10 air");
        cmd("fill -6 0 -6 14 3 10 stone");
        cmd("fill -5 29 -4 0 29 8 stone");
        if (below.equals("stone")) cmd("fill 1 " + (29 - depth) + " -4 12 " + (29 - depth) + " 8 stone");
        if (below.equals("lava")) {
            cmd("fill 0 25 -5 13 26 9 stone");
            cmd("fill 1 26 -4 12 26 8 lava");
        }
        if (below.equals("void")) cmd("fill 1 0 -4 12 3 8 air");
        cmd("effect @p resistance 600 4 true");
        cmd("effect @p fire_resistance 600 0 true");
        slot("hotbar.3", "cobblestone 64");
        on(() -> p().inventory.currentItem = 0);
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
        double low = 30;
        for (int i = 0; i < ticks && low > 0; i++) {
            sleep(1);
            low = Math.min(low, get(() -> p().posY));
        }
        return 30 - low;
    }

    private void keys(boolean forward, boolean jump) {
        key(MC().gameSettings.keyBindForward, forward);
        key(MC().gameSettings.keyBindJump, jump);
    }

    private String where() {
        return get(() -> String.format("%.2f %.2f %.2f", p().posX, p().posY, p().posZ));
    }

    private int cobble() {
        return count("cobblestone");
    }

    private void antifall() throws Exception {
        countResets();
        equip(false);
        for (boolean on : new boolean[] {false, true}) {
            String mode = on ? "on" : "off";
            for (String[] edge : new String[][] {{"stone", "3"}, {"stone", "5"}, {"stone", "20"}, {"lava", "3"}, {"void", "0"}}) {
                ledge(edge[0], Integer.parseInt(edge[1]));
                int before = stand(on, "-1.5 30 0.5 -90 0");
                keys(true, false);
                double drop = fall(40);
                keys(false, false);
                int resets = RESETS.get() - before;
                boolean over = !on || edge[0].equals("stone") && edge[1].equals("3");
                check("antifall " + mode + ", walk to " + edge[0] + " " + edge[1] + (over ? ": goes over" : ": stops"),
                        (over ? drop > 2 : drop < 0.1) && (!on || resets == 0), String.format("drop %.2f, at %s, corrections %d", drop, where(), resets));
            }

            ledge("stone", 20);
            int before = stand(on, "0.5 30 -2.5 -45 0");
            keys(true, false);
            double drop = fall(25);
            keys(false, false);
            double z = get(() -> p().posZ);
            check("antifall " + mode + ", sideways along the edge" + (on ? " stays free" : ": falls"), on ? drop < 0.1 && z > 0 && RESETS.get() == before : drop > 2,
                    String.format("drop %.2f, at %s, corrections %d", drop, where(), RESETS.get() - before));

            ledge("stone", 5);
            before = stand(on, "-1.5 30 0.5 -90 0");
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
                        if (!blocks) cmd("clear @p minecraft:cobblestone");
                        before = stand(on, "0.5 30 0.5 -90 0");
                        on(() -> { p().motionX = push; p().motionY = 0.42; });
                        drop = fall(50);
                        int resets = RESETS.get() - before;
                        boolean caught = drop < 2.6 && get(() -> p().onGround);
                        check("antifall " + mode + ", knocked " + push + " over " + below[0] + (blocks ? " with blocks" : " without blocks") + (on && blocks ? ": caught" : ": falls"),
                                (on && blocks ? caught : !caught) && (!on || resets == 0),
                                String.format("drop %.2f, at %s, blocks used %d, corrections %d", drop, where(), blocks ? 64 - cobble() : 0, resets));
                    }
        }

        if (!BaritoneLink.loaded()) { check("baritone is installed", false, ""); return; }
        set("antifall", "tiefe", 2.0);
        ledge("stone", 3);
        stand(true, "-1.5 30 0.5 -90 0");
        keys(true, false);
        double drop = fall(30);
        keys(false, false);
        check("antifall at depth 2 stops the player at the 3 deep edge Baritone has to take", drop < 0.1, drop);
        for (boolean guard : new boolean[] {false, true}) {
            ledge("stone", 3);
            // Without blocks it cannot bridge and has to take the drop.
            cmd("clear @p minecraft:cobblestone");
            int before = stand(guard, "-1.5 30 0.5 -90 0");
            on(() -> BaritoneLink.go(5, 27, 0));
            boolean there = until(() -> p().getPositionVector().distanceTo(new Vec3d(5.5, 27, 0.5)) < 1.5, 20);
            check("antifall " + (guard ? "on" : "off") + ", baritone descends 3 blocks to its goal", there && (!guard || RESETS.get() == before),
                    where() + ", corrections " + (RESETS.get() - before));
            on(BaritoneLink::stop);
            sleep(10);
        }
        set("antifall", "tiefe", 4.0);

        ledge("stone", 20);
        cmd("fill 6 29 -4 10 29 8 stone");
        for (int side : new int[] {-2, 2}) cmd("fill -5 9 " + side + " 10 32 " + side + " barrier");
        int before = stand(true, "-1.5 30 0.5 -90 0");
        on(() -> BaritoneLink.go(8, 30, 0));
        check("antifall on, baritone bridges to its goal", until(() -> p().posX > 7.5 && p().posY > 29.5, 30) && RESETS.get() == before,
                where() + ", blocks used " + (64 - cobble()) + ", corrections " + (RESETS.get() - before));
        on(BaritoneLink::stop);
        sleep(10);
        cmd("fill -6 4 -6 14 42 10 air");
    }

    private void baritone() throws Exception {
        if (!BaritoneLink.loaded()) { check("baritone is installed", false, ""); return; }
        equip(true);
        for (int i = 0; i < 12; i++) cmd("setblock " + (i % 4 * 5 - 8) + " 4 " + (8 + i / 4 * 5) + " diamond_ore");
        set("abbauen", "bloecke", new ArrayList<>(Arrays.asList("minecraft:diamond_ore")));
        turn("autofight", true);
        on(() -> m("abbauen").run(p()));
        check("baritone starts mining", until(() -> count0(net.minecraft.init.Items.DIAMOND) >= 2, 40), count("diamond") + " diamonds");
        cmd("time set 18000");
        cmd("execute @p ~ ~ ~ summon zombie ~4 ~ ~5 {PersistenceRequired:1b," + String.format(HEAD, "iron_helmet") + "}");
        cmd("execute @p ~ ~ ~ summon skeleton ~-5 ~ ~8 {PersistenceRequired:1b," + String.format(HEAD, "iron_helmet") + BOW + "}");
        boolean[] paused = new boolean[1];
        int[] polls = new int[1];
        boolean won = until(() -> {
            paused[0] |= Modules.AUTO_FIGHT.defending();
            if (polls[0]++ % 100 == 0) LOG.info("SELFTEST baritone fight: defending {}, {}, job {}, diamonds {}, at {}, attackers {}", Modules.AUTO_FIGHT.defending(),
                    Modules.AUTO_FIGHT.status(), BaritoneLink.working(), count0(net.minecraft.init.Items.DIAMOND), p().getPosition(), attackers());
            return alive0("zombie") + alive0("skeleton") == 0;
        }, 60);
        int during = count("diamond");
        check("baritone pauses and the attackers die", won && paused[0], "won " + won + ", paused " + paused[0] + ", health " + health() + ", " + during + " diamonds so far");
        check("baritone goes on afterwards", until(() -> count0(net.minecraft.init.Items.DIAMOND) >= during + 2, 40), count("diamond") + " diamonds");
        turn("autofight", false);
        on(BaritoneLink::stop);
        sleep(10);
        check("baritone stops", !get(BaritoneLink::working), "");
        cmd("time set 6000");
    }

    /** Only on the client thread. */
    private static String attackers() {
        return MC().world.loadedEntityList.stream().filter(e -> e instanceof EntityLivingBase && (type(e).equals("zombie") || type(e).equals("skeleton")))
                .map(e -> String.format("%s %.1f away, health %.1f of %.1f, seen %s, at %s", type(e), Targets.distance(p(), e), ((EntityLivingBase) e).getHealth(),
                        ((EntityLivingBase) e).getMaxHealth(), p().canEntityBeSeen(e), e.getPosition()))
                .collect(java.util.stream.Collectors.toList()).toString();
    }

    private void walls() throws Exception {
        equip(true);
        cmd("time set 18000");
        cmd("fill 3 3 -2 7 7 2 stone 0 hollow");
        cmd("summon zombie 5 4 0 {PersistenceRequired:1b," + String.format(HEAD, "iron_helmet") + "}");
        for (int i = 0; i < 8; i++) cmd("setblock 0 4 " + (5 + 2 * i) + " diamond_ore");
        set("abbauen", "bloecke", new ArrayList<>(Arrays.asList("minecraft:diamond_ore")));
        turn("autofight", true);
        boolean[] fought = new boolean[1];
        sleep(40);
        fought[0] = get(() -> Modules.AUTO_FIGHT.defending());
        on(() -> m("abbauen").run(p()));
        boolean mined = until(() -> {
            fought[0] |= Modules.AUTO_FIGHT.defending();
            return count0(net.minecraft.init.Items.DIAMOND) >= 3;
        }, 40);
        check("zombie behind a wall is ignored and mining goes on", mined && !fought[0] && alive("zombie") == 1, "defending " + fought[0] + ", diamonds " + count("diamond"));
        on(BaritoneLink::stop);
        cmd("tp @p 0.5 4 0.5 0 0");
        cmd("fill 3 4 0 3 5 0 air");
        check("zombie is fought once the wall is open", until(() -> alive0("zombie") == 0, 20), get(() -> Modules.AUTO_FIGHT.status() + ", me " + p().getPositionVector() + ", defending " + Modules.AUTO_FIGHT.defending() + ", zombie " + Targets.near(p(), 16, false, false, false).stream().map(e -> e.getPositionVector() + " sees " + p().canEntityBeSeen(e)).collect(java.util.stream.Collectors.toList())));
        turn("autofight", false);
        cmd("time set 6000");
    }

    /** Out of sight still counts whoever harms through the wall: a lit creeper close by, a witch whose potion has just hit. */
    private void through() throws Exception {
        equip(true);
        cmd("time set 18000");
        cmd("gamerule mobGriefing false");
        for (String mob : Arrays.asList("creeper", "witch")) {
            cmd("fill 3 3 -2 7 7 2 stone 0 hollow");
            cmd("summon " + mob + " 4.5 4 0.5 {PersistenceRequired:1b,NoAI:1b" + (mob.equals("creeper") ? ",Fuse:80s" : "") + "}");
            turn("autofight", true);
            sleep(30);
            boolean before = get(() -> !Modules.AUTO_FIGHT.status().startsWith("Kein Gegner"));
            if (mob.equals("creeper")) cmd("entitydata @e[type=creeper] {ignited:1b}");
            else cmd("effect @p minecraft:instant_damage 1 0");
            boolean seen = until(() -> !Modules.AUTO_FIGHT.status().startsWith("Kein Gegner") || Modules.SHELTER.running(), 3);
            check(mob + " behind a wall counts once it can harm", !before && seen, "before " + before + ", then " + seen + ", " + get(() -> Modules.AUTO_FIGHT.status()));
            turn("autofight", false);
            on(() -> Modules.SHELTER.reset());
            cmd("kill @e[type=" + mob + "]");
            sleep(20);
        }
        cmd("time set 6000");
    }

    /** Under ground in water Baritone cannot leave: ankle deep, two deep, and in the middle of a deep lake. */
    private void lake() throws Exception {
        int[][] shapes = {{2, 1}, {2, 2}, {6, 5}};
        for (int[] shape : shapes) {
            reset();
            equip(false);
            cmd("gamerule doMobSpawning false");
            int r = shape[0], deep = shape[1], y = 4;
            cmd("fill -20 " + (y - 1) + " -20 20 " + (y + 14) + " 20 stone");
            cmd("fill -" + r + " " + y + " -" + r + " " + r + " " + (y + deep + 1) + " " + r + " air");
            cmd("fill -" + r + " " + y + " -" + r + " " + r + " " + (y + deep - 1) + " " + r + " water");
            cmd("setblock 10 " + (y + 9) + " 10 diamond_ore");
            cmd("setblock 10 " + (y + 9) + " 11 diamond_ore");
            slot("hotbar.1", "iron_pickaxe");
            slot("hotbar.2", "cooked_beef 32");
            slot("hotbar.3", "cobblestone 64");
            cmd("tp @p 0.5 " + (y + deep - 1) + " 0.5");
            sleep(20);
            set("abbauen", "bloecke", new ArrayList<>(Arrays.asList("minecraft:diamond_ore")));
            set("afkmining", "kisten", false);
            set("afkmining", "ohnetotem", true);
            long start = System.currentTimeMillis();
            turn("afkmining", true);
            boolean got = until(() -> p() == null || count0(net.minecraft.init.Items.DIAMOND) >= 2, 100) && get(() -> p() != null);
            check("out of a pool, " + r + " wide, " + deep + " deep", got, (System.currentTimeMillis() - start) / 1000 + " s, " + get(() -> p() == null ? "gone" : "at " + new net.minecraft.util.math.BlockPos(p())));
            if (get(() -> p() == null)) return;
            turn("afkmining", false);
        }
        cmd("fill -20 4 -20 20 18 20 air");
    }

    /** A gorge six blocks wide between stone and the only diamond, without a way around it. */
    private void bridge() throws Exception {
        // With 21 blocks there is no way across; leaving the world would end the test.
        set("afkmining", "verlassen", false);
        for (String below : Arrays.asList("air", "lava")) for (int blocks : new int[] {64, 21}) {
            reset();
            equip(false);
            cmd("fill -3 40 -2 10 50 2 air");
            cmd("fill -3 36 -2 10 39 2 stone");
            cmd("fill 1 36 -2 6 39 2 air");
            for (int side : new int[] {-3, 3}) cmd("fill -3 36 " + side + " 10 50 " + side + " barrier");
            if (below.equals("lava")) {
                cmd("fill 0 36 -2 7 37 2 stone");
                cmd("fill 1 37 -2 6 37 2 lava");
            }
            cmd("setblock 9 40 0 diamond_ore");
            cmd("tp @p -1.5 40 0.5 -90 0");
            slot("hotbar.1", "iron_pickaxe");
            slot("hotbar.2", "cooked_beef 32");
            slot("hotbar.3", "cobblestone " + blocks);
            set("abbauen", "bloecke", new ArrayList<>(Arrays.asList("minecraft:diamond_ore")));
            sleep(20);
            int before = deaths;
            set("afkmining", "ohnetotem", true);
            turn("afkmining", true);
            long[] said = {0};
            long begun = System.currentTimeMillis();
            boolean there = until(() -> {
                if (p() != null && System.currentTimeMillis() - said[0] > 1500) {
                    said[0] = System.currentTimeMillis();
                    LOG.info("SELFTEST bridging {} s: at {} {} {}, hand {}, sneaking {}, eyes {}, baritone pathing {}", (said[0] - begun) / 1000, p().posX, p().posY, p().posZ, p().getHeldItemMainhand(), p().isSneaking(), p().getEyeHeight(), BaritoneLink.pathing());
                }
                return p() == null || count0(net.minecraft.init.Items.DIAMOND) >= 1;
            }, blocks > 30 ? 90 : 15);
            int left = count("cobblestone");
            check("bridge over " + below + " with " + blocks + " blocks", deaths == before && left >= 16 && there == blocks > 30, "diamond " + there + ", blocks left " + left);
            turn("afkmining", false);
            check("baritone settings are back", get(() -> baritone.api.BaritoneAPI.getSettings().allowPlace.value && baritone.api.BaritoneAPI.getSettings().acceptableThrowawayItems.value.size() < 6), "");
            cmd("fill -3 36 -3 10 50 3 air");
        }
        set("afkmining", "verlassen", true);
    }

    /** What lies in the chests around, asked at the server. */
    private static int inChests(net.minecraft.item.Item item) throws Exception {
        var server = MC().getIntegratedServer();
        return server.callFromMainThread(() -> {
            int n = 0;
            for (BlockPos at : BlockPos.getAllInBox(new BlockPos(-24, 3, -24), new BlockPos(24, 8, 24)))
                if (server.getWorld(0).getTileEntity(at) instanceof net.minecraft.tileentity.TileEntityChest) {
                    var c = (net.minecraft.tileentity.TileEntityChest) server.getWorld(0).getTileEntity(at);
                    for (int i = 0; i < c.getSizeInventory(); i++) if (c.getStackInSlot(i).getItem() == item) n += c.getStackInSlot(i).getCount();
                }
            return n;
        }).get();
    }

    /** The inventory fills up twice while mining, the second time with a zombie coming during the storing. */
    private void chests() throws Exception {
        equip(true);
        set("afkmining", "ohnetotem", true);
        cmd("setblock 3 4 3 chest");
        for (int i = 0; i < 28; i++) cmd("setblock " + (i % 7 * 3 - 9) + " 4 " + (8 + i / 7 * 3) + " diamond_ore");
        slot("hotbar.5", "chest 8");
        set("abbauen", "bloecke", new java.util.ArrayList<>(java.util.Arrays.asList("minecraft:diamond_ore")));
        set("afkmining", "kistenorte", new java.util.ArrayList<String>());
        sleep(20);
        int before = deaths;
        turn("afkmining", true);
        check("afk mining starts with chests", get(() -> m("afkmining").enabled.value), "");
        for (int run = 1; run <= 2; run++) {
            for (int i = 0; i < 28; i++) cmd("give @p coal 64");
            boolean[] seen = new boolean[1];
            boolean opened = until(() -> p().openContainer instanceof net.minecraft.inventory.ContainerChest, 30);
            shot("kiste-" + run);
            if (run == 2) cmd("execute @p ~ ~ ~ summon zombie ~2 ~ ~2 {PersistenceRequired:1b," + String.format(HEAD, "iron_helmet") + "}");
            int all = run * 28 * 64;
            until(() -> { seen[0] |= Modules.AUTO_FIGHT.defending(); return count0or(net.minecraft.init.Items.COAL) <= 256 && !Modules.AFK_MINING.storing(); }, 60);
            if (run == 2) until(() -> alive0("zombie") == 0, 30);
            sleep(20);
            check("ores are in own chests, run " + run, opened && inChests(net.minecraft.init.Items.COAL) + get(() -> count0or(net.minecraft.init.Items.COAL)) == all && get(() -> count0or(net.minecraft.init.Items.COAL)) <= 256 && (run == 1 || seen[0]), "opened " + opened + ", fought " + seen[0] + ", stored " + inChests(net.minecraft.init.Items.COAL) + " of " + all
                    + ", carried " + get(() -> count0or(net.minecraft.init.Items.COAL)) + ", places " + get(() -> ((Setting.Places) m("afkmining").settings.stream().filter(s -> s.key.equals("kistenorte")).findFirst().orElseThrow(IllegalStateException::new)).value));
        }
        for (int i = 0; i < 7; i++) cmd("setblock " + (i * 3 - 9) + " 4 -8 diamond_ore");
        int diamonds = get(() -> count0(net.minecraft.init.Items.DIAMOND));
        check("mining goes on afterwards", until(() -> count0(net.minecraft.init.Items.DIAMOND) > diamonds, 40) && get(() -> m("afkmining").enabled.value), get(() -> count0(net.minecraft.init.Items.DIAMOND)) + " diamonds");
        check("own things are still there", count("diamond_sword") == 1 && count("diamond_pickaxe") == 1 && count("golden_apple") >= 1 && count("cooked_beef") >= 8 && count("cobblestone") >= 32, "blocks " + count("cobblestone") + ", food " + count("cooked_beef"));
        int stored = inChests(net.minecraft.init.Items.COAL);
        cmd("setblock 3 4 3 air");
        sleep(10);
        check("the foreign chest was not used", inChests(net.minecraft.init.Items.COAL) == stored, "");
        check("nobody died", deaths == before && get(() -> p().isEntityAlive()), "");
        turn("afkmining", false);
        check("chests may be broken again", get(() -> baritone.api.BaritoneAPI.getSettings().blocksToDisallowBreaking.value.isEmpty()), "");
    }

    private static int count0or(net.minecraft.item.Item item) {
        return count0(item);
    }

    private static boolean good() {
        for (ItemStack s : p().inventory.mainInventory) if (s.getItem() == net.minecraft.init.Items.IRON_PICKAXE && s.getItemDamage() < 10) return true;
        return false;
    }

    private static int blocksAround() {
        int n = 0;
        for (BlockPos at : BlockPos.getAllInBox(new BlockPos(-8, 3, -8), new BlockPos(8, 8, 8))) {
            net.minecraft.block.Block b = MC().world.getBlockState(at).getBlock();
            if (b == net.minecraft.init.Blocks.CRAFTING_TABLE || b == net.minecraft.init.Blocks.FURNACE || b == net.minecraft.init.Blocks.LIT_FURNACE) n++;
        }
        return n;
    }

    private static void wornPickaxe(String slot) {
        slot(slot, "iron_pickaxe 1 " + (net.minecraft.init.Items.IRON_PICKAXE.getMaxDamage(new ItemStack(net.minecraft.init.Items.IRON_PICKAXE)) - 25));
    }

    /** A nearly broken iron pickaxe and this material. @param kept what must still be there afterwards, as "item count" */
    private void restock(String name, boolean possible, Runnable meanwhile, List<String> items, String... kept) throws Exception {
        // -Dkyrox.restock=furnace,log runs only the cases with one of these in their name.
        if (!wanted(name)) return;
        reset();
        slot("hotbar.0", "diamond_sword");
        wornPickaxe("hotbar.1");
        // Not /give: with RLCraft's ItemPhysic pickup the items would lie on the ground.
        for (int i = 0; i < items.size(); i++) slot(i < 7 ? "hotbar." + (i + 2) : "inventory." + (i - 7), items.get(i));
        sleep(10);
        set("nachschub", "werkzeuge", new java.util.ArrayList<>(java.util.Collections.singletonList("minecraft:iron_pickaxe")));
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
        int left = get(SelfTest::blocksAround);
        check("restock " + name, made == possible && wrong.length() == 0 && left == 0 && deaths == before && get(() -> MC().currentScreen == null),
                String.format("made %b in %.1f s, blocks left %d, %s", made, took, left, wrong));
        turn("nachschub", false);
        turn("autofight", false);
    }

    private static boolean wanted(String name) {
        return Arrays.stream(System.getProperty("kyrox.restock", "").split(",")).anyMatch(name::contains);
    }

    private void restock() throws Exception {
        // Packs change recipes; this shows what the cases can work with.
        on(() -> {
            Recipes.refresh();
            for (String id : new String[] {"minecraft:iron_pickaxe", "minecraft:stick", "minecraft:planks", "minecraft:crafting_table", "minecraft:furnace"})
                for (com.sxwxbxr.kyrox.core.Craft.Recipe r : Recipes.of(id)) LOG.info("SELFTEST recipe {} x{} from {}", id, r.count(), r.slots().stream().map(slot -> slot.size() > 3 ? slot.subList(0, 3) + "+" + (slot.size() - 3) : slot.toString()).collect(java.util.stream.Collectors.joining(" ")));
        });
        List<String> plain = Arrays.asList("iron_ingot 3", "stick 2", "crafting_table");
        restock("from ingots, sticks and a table", true, null, plain, "crafting_table 1", "iron_ingot 0", "stick 0", "iron_pickaxe 2");
        // NoTreePunching (RLCraft) takes planks out of logs, and sticks out of planks, only with a saw.
        if (net.minecraftforge.fml.common.Loader.isModLoaded("notreepunching"))
            restock("table from planks, no log by hand", true, null, Arrays.asList("iron_ingot 3", "stick 2", "planks 4"), "iron_ingot 0", "planks 0");
        else restock("table and sticks from a log", true, null, Arrays.asList("iron_ingot 3", "log 2"), "iron_ingot 0");
        restock("iron ore and a furnace", true, null, Arrays.asList("iron_ore 3", "stick 2", "crafting_table", "furnace", "coal 2"), "furnace 1", "crafting_table 1", "iron_ore 0", "coal 1");
        restock("iron ore without a furnace", true, null, Arrays.asList("iron_ore 3", "stick 2", "crafting_table", "cobblestone 20", "coal 2"), "furnace 1", "crafting_table 1", "cobblestone 12");
        restock("one ingot short", false, null, Arrays.asList("iron_ingot 2", "stick 2", "crafting_table"), "iron_ingot 2", "stick 2", "crafting_table 1");
        List<String> full = new java.util.ArrayList<>(plain);
        for (int i = 0; i < 31; i++) full.add("dirt 64");
        restock("full inventory", false, null, full, "iron_ingot 3", "stick 2", "crafting_table 1", "dirt " + 31 * 64);
        restock("zombie in between", true, () -> {
            on(() -> m("autofight").enabled.value = true);
            cmd("summon zombie 5 4 5 {PersistenceRequired:1b," + String.format(HEAD, "iron_helmet") + "}");
        }, Arrays.asList("iron_ore 3", "stick 2", "crafting_table", "furnace", "coal 2"), "furnace 1", "crafting_table 1");
        restock("twice in a row", true, null, Arrays.asList("iron_ingot 6", "stick 4", "crafting_table"), "iron_ingot 3", "stick 2");
        if (!wanted("twice in a row")) return;
        cmd("clear @p iron_pickaxe");
        wornPickaxe("hotbar.0");
        sleep(5);
        turn("nachschub", true);
        check("second one", until(() -> good() && !Modules.RESTOCK.running(), 60), "ingots left " + count("iron_ingot"));
        turn("nachschub", false);
    }

    /** A witch, a creeper and a skeleton around somebody who is hurt already. */
    /** With little health in a tunnel in front of a witch: around the corner when there is a safe way, else walls right here. */
    private void flee() throws Exception {
        for (String way : Arrays.asList("open", "open", "closed", "lava", "drop")) {
            reset();
            equip(true);
            cmd("difficulty hard");
            cmd("gamerule doMobSpawning false");
            cmd("replaceitem entity @p slot.hotbar.4 air");
            cmd("fill -20 3 -20 22 8 20 stone");
            cmd("fill 0 4 -8 0 5 8 air");
            cmd("fill 0 4 8 20 5 8 air");
            if (way.equals("closed")) cmd("fill 0 4 3 0 5 3 stone");
            if (way.equals("lava")) cmd("fill 0 3 4 0 3 5 lava");
            if (way.equals("drop")) cmd("fill 0 0 4 0 3 5 air");
            cmd("tp @p 0.5 4 0.5");
            sleep(20);
            int fit = deaths;
            hurt(player -> DamageSource.MAGIC, 11);
            sleep(5);
            if (deaths > fit) { LOG.info("SELFTEST flee, way {} does not count, the scene itself killed the player", way); sleep(40); continue; }
            set("autofight", "weglaufen", true);
            int before = deaths;
            float start = get(() -> p().getHealth());
            cmd("summon witch 0.5 4 -5.5 {PersistenceRequired:1b}");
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
                    far = get(() -> p().getPositionVector().distanceTo(new Vec3d(0.5, 4, 0.5)));
                }
            }
            boolean ran = far > 8;
            check("flees from the witch, way " + way, deaths == before && closed && ran == way.equals("open"), "health " + start + ", lowest " + low + ", closed " + closed + " " + far + " blocks away, deaths " + (deaths - before));
            turn("autofight", false);
            on(Modules.SHELTER::reset);
            cmd("kill @e[type=witch]");
        }
        reset();
        cmd("fill -20 0 -20 22 3 20 grass");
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
            cmd("replaceitem entity @p slot.hotbar.0 iron_sword");
            cmd("replaceitem entity @p slot.hotbar.4 air");
            sleep(5);
            turn("autofight", true);
            int before = deaths;
            double angle = round * Math.PI / 6;
            cmd(String.format(java.util.Locale.ROOT, "summon witch %.1f 4 %.1f {PersistenceRequired:1b}", 0.5 + 8 * Math.cos(angle), 0.5 + 8 * Math.sin(angle)));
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

    private void siege() throws Exception {
        cmd("time set 18000");
        for (int run = 1; run <= 5; run++) {
            reset();
            equip(true);
            cmd("fill -5 4 -5 5 7 5 stone 0 outline");
            cmd("fill -4 4 -4 4 7 4 air");
            int fit = deaths;
            hurt(player -> DamageSource.MAGIC, 13);
            sleep(5);
            if (deaths > fit) { LOG.info("SELFTEST siege, run {} does not count, the scene itself killed the player", run); sleep(40); continue; }
            for (String e : Arrays.asList("witch 3 4 3 {PersistenceRequired:1b}", "creeper -4 4 3 {PersistenceRequired:1b}",
                    "skeleton 3 4 -4 {PersistenceRequired:1b," + String.format(HEAD, "iron_helmet") + BOW + "}")) cmd("summon " + e);
            float[] low = {20};
            int before = deaths;
            long start = System.currentTimeMillis();
            turn("autofight", true);
            boolean won = until(() -> {
                low[0] = Math.min(low[0], p().getHealth());
                for (Entity e : MC().world.loadedEntityList) if (e instanceof net.minecraft.entity.monster.EntityCreeper && e.isEntityAlive() && (e.ticksExisted % 20 == 0 || ((net.minecraft.entity.monster.EntityCreeper) e).getCreeperFlashIntensity(1) > 0))
                    LOG.info("SELFTEST siege tick {} health {}, creeper {} flash {} sees {}, bunker {} closed {}, {}, hand {}", e.ticksExisted, p().getHealth(), String.format("%.1f", Targets.distance(p(), (EntityLivingBase) e)),
                            ((net.minecraft.entity.monster.EntityCreeper) e).getCreeperFlashIntensity(1), p().canEntityBeSeen(e), Modules.SHELTER.running(), Modules.SHELTER.closed(), Modules.AUTO_FIGHT.status(), p().getHeldItemMainhand());
                return deaths > before || alive0("witch") + alive0("creeper") + alive0("skeleton") == 0;
            // One stay in the shelter alone may take a minute.
            }, 180);
            if (!won) on(() -> {
                for (Entity e : MC().world.loadedEntityList) if (e instanceof net.minecraft.entity.monster.IMob)
                    LOG.info("SELFTEST left over: {} at {}, {} away, seen {}, player at {}, shelter {} closed {}, {}", e.getName(), e.getPosition(), p().getDistance(e), p().canEntityBeSeen(e), p().getPosition(),
                            Modules.SHELTER.running(), Modules.SHELTER.closed(), Modules.AUTO_FIGHT.status());
            });
            check("siege, run " + run, won && deaths == before, String.format("%.0f s, lowest health %.1f, deaths %d, left: witch %d creeper %d skeleton %d, %s", (System.currentTimeMillis() - start) / 1000.0, low[0],
                    deaths - before, alive("witch"), alive("creeper"), alive("skeleton"), get(() -> Modules.AUTO_FIGHT.status())));
            turn("autofight", false);
        }
        cmd("time set 6000");
    }

    private static int count0(Item item) {
        return p().inventory.mainInventory.stream().filter(s -> s.getItem() == item).mapToInt(ItemStack::getCount).sum();
    }

    /** Drops of the ores of 1.12: iron and gold come as blocks, lapis is a dye. */
    private static int ores() {
        int n = 0;
        for (ItemStack s : p().inventory.mainInventory) {
            Item i = s.getItem();
            if (i == Item.getByNameOrId("minecraft:iron_ore") || i == Item.getByNameOrId("minecraft:gold_ore") || i == net.minecraft.init.Items.COAL
                    || i == net.minecraft.init.Items.DIAMOND || i == net.minecraft.init.Items.EMERALD || i == net.minecraft.init.Items.REDSTONE
                    || i == net.minecraft.init.Items.DYE && s.getMetadata() == 4) n += s.getCount();
        }
        return n;
    }

    /** Unattended mining in a normal world. Every end is written down and followed by a fresh start elsewhere. */
    private void afk(int segments, int minutes, int attack) throws Exception {
        for (String c : Arrays.asList("gamerule doMobSpawning true", "gamerule doDaylightCycle true", "gamerule keepInventory false")) cmd(c);
        cmd("clear @p");
        sleep(10);
        turn("afkmining", true);
        check("afk refuses without equipment", !get(() -> m("afkmining").enabled.value), "");
        List<String> wanted = new ArrayList<>();
        for (String o : Arrays.asList("iron", "gold", "coal", "diamond", "emerald", "redstone", "lapis")) wanted.add("minecraft:" + o + "_ore");
        set("abbauen", "bloecke", wanted);
        set("bunker", "tempo", 4.0);
        int place = 0;
        for (int i = 0; i < segments; i++) {
            boolean hard = i % 2 == 1, deep = i == 1 || i == 2, diamond = i >= 2;
            String name = (hard ? "hard" : "normal") + (deep ? " deep" : " cave") + (diamond ? " diamond" : " iron");
            int died = deaths, left = 0, total = 0;
            float low = 20;
            long end = System.currentTimeMillis() + minutes * 60000L, spent = 0;
            while (System.currentTimeMillis() < end) {
                supply(place++, hard, deep, diamond);
                int before = deaths, had = get(SelfTest::ores), have = had;
                float runLow = 20;
                long wave = System.currentTimeMillis() + 5000;
                long start = System.currentTimeMillis();
                String why = "time is up";
                on(() -> m("afkmining").enabled.value = true);
                sleep(10);
                while (System.currentTimeMillis() < end) {
                    float[] now = get(() -> p() == null || MC().world == null ? null : new float[] {p().getHealth(), ores(), m("afkmining").enabled.value ? 1 : 0});
                    if (deaths > before) { why = "DIED"; runLow = 0; break; }
                    if (now == null) {
                        why = get(() -> "left: " + (MC().currentScreen instanceof GuiDisconnected ? "disconnect screen" : String.valueOf(MC().currentScreen)));
                        left++;
                        break;
                    }
                    if (attack > 0 && System.currentTimeMillis() > wave) {
                        wave = System.currentTimeMillis() + attack * 1000L;
                        wave();
                    }
                    runLow = Math.min(runLow, now[0]);
                    have = Math.max(have, (int) now[1]);
                    if (now[2] == 0) { why = "switched itself off"; break; }
                    Thread.sleep(200);
                }
                spent += System.currentTimeMillis() - start;
                total += have - had;
                low = Math.min(low, runLow);
                LOG.info("SELFTEST afk run {}: {} s, lowest health {}, ores {}, {}", name, (System.currentTimeMillis() - start) / 1000, runLow, have - had, why);
                // shortcut: a single player game that was left is not reopened, the test ends there.
                if (get(() -> p() == null)) break;
                on(() -> m("afkmining").enabled.value = false);
                sleep(20);
            }
            LOG.info("SELFTEST afk sum {}: {} min mining, deaths {}, lowest health {}, disconnects {}, ores {} = {} per hour",
                    name, spent / 60000, deaths - died, low, left, total, spent == 0 ? 0 : total * 3600000L / spent);
            if (left > 0) break;
        }
    }

    private static final Random DICE = new Random(1);

    /** One to three monsters on free floor nearby, as a dark cave would send them. */
    private static void wave() {
        List<BlockPos> spots = get(() -> {
            List<BlockPos> out = new ArrayList<>();
            if (p() == null) return out;
            BlockPos at = new BlockPos(p());
            for (BlockPos pos : BlockPos.getAllInBox(at.add(-14, -4, -14), at.add(14, 4, 14))) {
                if (pos.distanceSq(at) > 25 && MC().world.isAirBlock(pos) && MC().world.isAirBlock(pos.up()) && MC().world.getBlockState(pos.down()).isFullCube()) out.add(pos);
            }
            return out;
        });
        if (spots.isEmpty()) return;
        List<String> sent = new ArrayList<>();
        for (int i = 0, n = 1 + DICE.nextInt(3); i < n; i++) {
            BlockPos at = spots.get(DICE.nextInt(spots.size()));
            String type = Arrays.asList("zombie", "zombie", "skeleton", "skeleton", "spider", "creeper").get(DICE.nextInt(6));
            sent.add(type);
            cmd("summon " + type + " " + at.getX() + " " + at.getY() + " " + at.getZ() + (type.equals("skeleton") ? " {" + BOW.substring(1) + "}" : ""));
        }
        LOG.info("SELFTEST wave {}", sent);
    }

    private void supply(int place, boolean hard, boolean deep, boolean diamond) throws InterruptedException {
        cmd("difficulty " + (hard ? "hard" : "normal"));
        cmd("clear @p");
        cmd("effect @p resistance 30 4 true");
        cmd("effect @p fire_resistance 30 0 true");
        cmd("effect @p instant_health 1 5 true");
        cmd("effect @p saturation 1 10 true");
        int x = 400 + place * 300, y = deep ? 12 : 35;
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
        for (String[] a : new String[][] {{"head", "helmet"}, {"chest", "chestplate"}, {"legs", "leggings"}, {"feet", "boots"}}) slot("armor." + a[0], m + "_" + a[1]);
        slot("hotbar.0", m + "_sword");
        // 32 is efficiency, 34 unbreaking.
        for (int i = 1; i < (diamond ? 3 : 5); i++) slot("hotbar." + i, m + "_pickaxe 1 0 {ench:[{id:32s,lvl:3s},{id:34s,lvl:3s}]}");
        slot("hotbar.5", "cooked_beef 32");
        slot("hotbar.6", "cobblestone 64");
        slot("hotbar.7", "golden_apple 4");
        slot("weapon.offhand", diamond ? "totem_of_undying" : "shield");
        // Without a totem AfkMining refuses to start, unless told otherwise.
        set("afkmining", "ohnetotem", !diamond);
        cmd("effect @p clear");
        sleep(20);
    }

    /** Dark open floor in a natural cave near the player. */
    private static BlockPos cave() {
        net.minecraft.world.World world = MC().world;
        BlockPos at = new BlockPos(p()), best = null;
        int most = 60;
        for (BlockPos pos : BlockPos.getAllInBox(at.add(-40, -20, -40), at.add(40, 15, 40))) {
            if (!world.isAirBlock(pos) || !world.isAirBlock(pos.up()) || !world.getBlockState(pos.down()).isFullCube() || world.canSeeSky(pos)) continue;
            int air = 0;
            boolean liquid = false;
            for (BlockPos near : BlockPos.getAllInBox(pos.add(-4, -1, -4), pos.add(4, 3, 4))) {
                if (world.isAirBlock(near)) air++;
                liquid |= world.getBlockState(near).getMaterial().isLiquid();
            }
            if (!liquid && air > most) {
                most = air;
                best = pos;
            }
        }
        return best;
    }

    private double drift(String scene, int ticks) throws InterruptedException {
        cmd("tp @p 0.5 4 0.5 0 0");
        sleep(10);
        Vec3d from = position();
        if (scene != null) cmd(scene);
        sleep(ticks);
        return position().distanceTo(from);
    }

    /** Everything the server has charged so far, read from the server itself: 4 are one food point. */
    private static double charged() {
        return get(() -> {
            var f = MC().getIntegratedServer().getPlayerList().getPlayers().get(0).getFoodStats();
            float e = ReflectionHelper.<Float, net.minecraft.util.FoodStats>getPrivateValue(net.minecraft.util.FoodStats.class, f, "foodExhaustionLevel", "field_75126_c");
            return e - 4.0 * (f.getSaturationLevel() + f.getFoodLevel());
        });
    }

    private void walk(String name, boolean on) throws InterruptedException {
        key(MC().gameSettings.keyBindForward, on); key(MC().gameSettings.keyBindSprint, on && !name.equals("walk")); key(MC().gameSettings.keyBindJump, on && name.equals("sprint and jump"));
    }

    private void hunger() throws Exception {
        for (String name : Arrays.asList("sprint", "sprint and jump", "walk", "dig", "hit", "heal")) {
            double[] cost = new double[2], did = new double[2];
            for (int i = 0; i < 2; i++) {
                reset();
                equip(false);
                turn("antihunger", i == 1);
                if (name.equals("hit")) cmd("summon husk 0.5 4 2.5 {NoAI:1b,Health:1000f,Attributes:[{Name:\"generic.maxHealth\",Base:1000}]}");
                cmd("effect @p saturation 1 20 true");
                sleep(30);
                if (name.equals("heal")) cmd("effect @p instant_damage 1 1 true");
                double before = charged(), z = get(() -> p().posZ);
                if (name.equals("dig")) {
                    on(() -> p().inventory.currentItem = 1);
                    for (int n = 0; n < 10; n++) did[i] += dig(new BlockPos(2, 5, 1));
                } else if (name.equals("hit") || name.equals("heal")) {
                    if (name.equals("hit")) turn("killaura", true);
                    sleep(160);
                    turn("killaura", false);
                } else {
                    walk(name, true);
                    sleep(160);
                    walk(name, false);
                    sleep(10);
                    did[i] = get(() -> p().posZ) - z;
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
        cmd("tp @p 0.5 4 0.5 0 0");
        // The server reports saturation only when it runs out, so use that up first and count food points.
        cmd("effect @p saturation 1 20 true");
        sleep(30);
        cmd("effect @p hunger 20 255 true");
        until(() -> p().getFoodStats().getFoodLevel() <= 16, 20);
        cmd("effect @p clear");
        sleep(10);
        int before = get(() -> p().getFoodStats().getFoodLevel());
        key(MC().gameSettings.keyBindForward, true);
        key(MC().gameSettings.keyBindSprint, true);
        sleep(ticks);
        key(MC().gameSettings.keyBindForward, false);
        key(MC().gameSettings.keyBindSprint, false);
        sleep(10);
        return before - get(() -> p().getFoodStats().getFoodLevel());
    }

    private int dig(BlockPos pos) throws InterruptedException {
        cmd("setblock " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " iron_block");
        sleep(10);
        int ticks = 0;
        on(() -> MC().playerController.clickBlock(pos, EnumFacing.NORTH));
        while (ticks++ < 200 && !get(() -> MC().world.isAirBlock(pos))) {
            on(() -> MC().playerController.onPlayerDamageBlock(pos, EnumFacing.NORTH));
            Thread.sleep(50);
        }
        sleep(20);
        return get(() -> MC().world.isAirBlock(pos)) ? ticks : -1;
    }

    private int place(boolean fast) throws InterruptedException {
        reset();
        turn("fastplace", fast);
        set("speed", "mehr", 3.0);
        turn("speed", true);
        slot("hotbar.0", "cobblestone 64");
        cmd("tp @p 0.5 4 0.5 0 50");
        sleep(10);
        on(() -> p().inventory.currentItem = 0);
        key(MC().gameSettings.keyBindUseItem, true);
        key(MC().gameSettings.keyBindBack, true);
        sleep(30);
        key(MC().gameSettings.keyBindUseItem, false);
        key(MC().gameSettings.keyBindBack, false);
        sleep(20);
        turn("speed", false);
        set("speed", "mehr", 0.5);
        return 64 - count("cobblestone");
    }

    /** Average brightness of the picture without its lower quarter, 0 to 255. */
    private static double light() throws Exception {
        sleep(30);
        return get(() -> {
            java.awt.image.BufferedImage image = ScreenShotHelper.createScreenshot(MC().displayWidth, MC().displayHeight, MC().getFramebuffer());
            double sum = 0;
            int n = 0;
            for (int x = 0; x < image.getWidth(); x += 16) for (int y = 0; y < image.getHeight() * 3 / 4; y += 16, n++) {
                int c = image.getRGB(x, y);
                sum += ((c >> 16 & 255) + (c >> 8 & 255) + (c & 255)) / 3.0;
            }
            return sum / n;
        });
    }

    private void sight() throws Exception {
        reset();
        cmd("fill -6 4 -6 6 10 12 stone 0 hollow");
        double dark = light();
        turn("fullbright", true);
        double bright = light();
        turn("fullbright", false);
        check("fullbright lights a closed room", bright > dark + 20 && bright > dark * 2, String.format("%.0f without, %.0f with", dark, bright));

        reset();
        cmd("time set 6000");
        double day = light();
        cmd("effect @p blindness 60 0 true");
        double blind = light();
        turn("antiblind", true);
        double seeing = light();
        turn("antiblind", false);
        cmd("effect @p clear");
        check("antiblind against blindness", blind < day * 0.8 && Math.abs(seeing - day) < day * 0.1, String.format("%.0f normal, %.0f without, %.0f with", day, blind, seeing));
        cmd("effect @p nausea 60 0 true");
        sleep(10);
        boolean ill = get(() -> p().isPotionActive(net.minecraft.init.MobEffects.NAUSEA));
        turn("antiwobble", true);
        sleep(5);
        check("antiwobble removes nausea", ill && !get(() -> p().isPotionActive(net.minecraft.init.MobEffects.NAUSEA)), "had it before " + ill);
        turn("antiwobble", false);
        cmd("effect @p clear");

        if (!BaritoneLink.loaded()) return;
        // No second person here: a player that only this client knows, which is all Baritone looks at.
        reset();
        net.minecraft.client.entity.EntityOtherPlayerMP other = get(() -> {
            net.minecraft.client.entity.EntityOtherPlayerMP o = new net.minecraft.client.entity.EntityOtherPlayerMP(MC().world, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "Zielperson"));
            o.setPosition(12.5, 4, 12.5);
            MC().world.addEntityToWorld(-99, o);
            return o;
        });
        set("folgen", "spieler", "zielperson");
        on(() -> m("folgen").run(p()));
        boolean came = until(() -> p().getDistance(other) < 5, 20);
        on(() -> other.setPosition(-10.5, 4, 12.5));
        check("baritone follows a player who moves", came && until(() -> p().getDistance(other) < 5, 20), "first " + came + ", distance " + get(() -> p().getDistance(other)));
        on(() -> m("stopp").run(p()));
        on(() -> MC().world.removeEntityFromWorld(-99));
    }

    // ---- Clicks and keys, handed to the menu and the key bindings, nothing global ----

    private static void key(int key) throws InterruptedException {
        on(() -> {
            if (MC().currentScreen instanceof MenuScreen) ((MenuScreen) MC().currentScreen).keyTyped((char) 0, key);
            else net.minecraft.client.settings.KeyBinding.onTick(key);
        });
        sleep(6);
    }

    private static Object call(Object on, String name) {
        try {
            var method = on.getClass().getDeclaredMethod(name);
            method.setAccessible(true);
            return method.invoke(on);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** x, y, w, h of a control of the open menu, in pixels. */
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
                for (Object z : (List<?>) field.get(MC().currentScreen))
                    if (call(z, "id").equals(id)) return new int[] {(int) call(z, "x"), (int) call(z, "y"), (int) call(z, "w"), (int) call(z, "h")};
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            throw new IllegalStateException("no control " + id);
        });
    }

    private static void click(String id) throws InterruptedException {
        int[] z = zone(id);
        on(() -> ((MenuScreen) MC().currentScreen).click(z[0] + z[2] / 2.0, z[1] + z[3] / 2.0));
        sleep(8);
    }

    /** The mouse itself is read from LWJGL here, so only the click on the far end of the slider is tried. */
    private static void drag(String id) throws InterruptedException {
        int[] z = zone(id);
        on(() -> ((MenuScreen) MC().currentScreen).click(z[0] + z[2] * 0.95, z[1] + z[3] / 2.0));
        sleep(3);
    }

    private void input() throws Exception {
        reset();
        key(org.lwjgl.input.Keyboard.KEY_INSERT);
        check("insert opens the menu", get(() -> MC().currentScreen instanceof MenuScreen), get(() -> String.valueOf(MC().currentScreen)));
        click("tab.BEWEGEN");
        click("on.step");
        check("a click switches a function on", get(() -> m("step").enabled.value), "");
        click("on.step");
        check("a second click switches it off", !get(() -> m("step").enabled.value), "");

        click("key.step");
        key(org.lwjgl.input.Keyboard.KEY_F9);
        check("a key can be chosen", get(() -> m("step").key.getDisplayName()).equals("F9"), get(() -> m("step").key.getDisplayName()));

        click("tab.KAMPF");
        click("card.autofight");
        Setting.Num range = (Setting.Num) m("autofight").settings.stream().filter(v -> v instanceof Setting.Num).findFirst().orElseThrow(IllegalStateException::new);
        double before = range.value;
        set("autofight", "mutauto", false);
        drag("set." + range.key);
        check("the slider follows a click", range.value > before + (range.max - before) * 0.5, range.key + " " + before + " -> " + range.value);
        range.value = before;
        set("autofight", "mutauto", true);
        key(org.lwjgl.input.Keyboard.KEY_ESCAPE);
        check("escape closes only the panel", get(() -> MC().currentScreen instanceof MenuScreen), "");
        key(org.lwjgl.input.Keyboard.KEY_ESCAPE);
        check("escape closes the menu", get(() -> MC().currentScreen == null), get(() -> String.valueOf(MC().currentScreen)));

        key(org.lwjgl.input.Keyboard.KEY_F9);
        check("the chosen key switches the function in the game", get(() -> m("step").enabled.value), "");
        turn("step", false);
        on(() -> { m("step").key.setKeyCode(0); net.minecraft.client.settings.KeyBinding.resetKeyBindingArrayAndHash(); });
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
        java.lang.reflect.Field lines = ReflectionHelper.findField(GuiNewChat.class, "chatLines", "field_146252_h");
        for (int i = 0; i < 5; i++) { cmd("tellraw @a \"spam\""); sleep(4); }
        String top = get(() -> ((ChatLine) ((List<?>) lines.get(MC().ingameGUI.getChatGUI())).get(0)).getChatComponent().getUnformattedText());
        check("antispam folds 5 equal messages", top.equals("spam [x5]"), top);
        turn("antispam", false);

        int few = place(false), many = place(true);
        turn("fastplace", false);
        check("fastplace", many > few, few + " blocks in 1.5 s without, " + many + " with");
    }

    private void rest() throws Exception {
        set("antiafk", "sekunden", 10.0);
        turn("antiafk", true);
        check("antiafk moves after 10 s", until(() -> p().rotationYaw != 0, 14), get(() -> p().rotationYaw));
        turn("antiafk", false);

        String cow = "summon cow 0.7 4 0.7";
        double pushed = drift(cow, 40);
        cmd("kill @e[type=cow]");
        turn("antientitypush", true);
        double held = drift(cow, 40);
        turn("antientitypush", false);
        check("antientitypush", pushed > 0.1 && held < 0.02, String.format("%.2f without, %.2f with", pushed, held));

        reset();
        cmd("fill -1 4 -4 1 5 20 stone");
        cmd("fill 0 4 -3 0 5 19 air");
        cmd("setblock 0 4 -3 flowing_water");
        sleep(80);
        pushed = drift(null, 40);
        turn("antiwaterpush", true);
        held = drift(null, 40);
        turn("antiwaterpush", false);
        check("antiwaterpush", pushed > 0.3 && held < 0.05, String.format("%.2f without, %.2f with", pushed, held));

        reset();
        slot("hotbar.0", "dirt");
        slot("hotbar.1", "diamond_pickaxe");
        slot("hotbar.2", "diamond_shovel");
        cmd("setblock 0 5 2 stone");
        cmd("tp @p 0.5 4 0.5 0 20");
        on(() -> p().inventory.currentItem = 0);
        turn("autotool", true);
        sleep(6);
        key(MC().gameSettings.keyBindAttack, true);
        sleep(6);
        int slot = get(() -> p().inventory.currentItem);
        key(MC().gameSettings.keyBindAttack, false);
        check("autotool takes the pickaxe for stone", slot == 1, "slot " + slot);
        turn("autotool", false);

        reset();
        slot("hotbar.0", "iron_pickaxe");
        sleep(6);
        on(() -> p().inventory.currentItem = 0);
        int slow = dig(new BlockPos(0, 5, 2));
        turn("fastbreak", true);
        int fast = dig(new BlockPos(0, 5, 2));
        turn("fastbreak", false);
        check("fastbreak, accepted by the server", slow > 0 && fast > 0 && fast < slow * 0.85, slow + " ticks without, " + fast + " with (-1 = put back)");

        reset();
        set("muell", "liste", new ArrayList<>(Arrays.asList("minecraft:dirt")));
        // The largest stack of blocks stays for the shelter.
        cmd("give @p cobblestone 40");
        cmd("give @p dirt 20");
        cmd("give @p stone 20");
        cmd("give @p dirt 1 0 {display:{Name:\"Andenken\"}}");
        sleep(10);
        on(() -> m("muell").run(p()));
        sleep(20);
        check("trash throws only plain dirt away", count("dirt") == 1 && count("stone") == 20, count("dirt") + " dirt, " + count("stone") + " stone");

        reset();
        slot("inventory.5", "cobblestone 64");
        slot("hotbar.0", "cobblestone 6");
        sleep(6);
        turn("nachfuellen", true);
        sleep(20);
        int bar = get(() -> p().inventory.getStackInSlot(0).getCount());
        check("refill", bar == 64, bar + " in the hotbar slot");
        turn("nachfuellen", false);

        if (!BaritoneLink.loaded()) return;
        reset();
        cmd("fill -6 4 5 6 6 5 stone");
        set("ziel", "ziel", "8 4 14");
        on(() -> m("ziel").run(p()));
        check("baritone reaches a goal behind a wall", until(() -> p().getPositionVector().distanceTo(new Vec3d(8.5, 4, 14.5)) < 1.5, 30), position());
        on(BaritoneLink::stop);
    }

    /** Bow, potions. */
    private void tactics() throws Exception {
        set("autofight", "umkreis", 16.0);
        equip(false);
        slot("hotbar.5", "bow");
        slot("inventory.0", "arrow 32");
        summon("zombie", "0 4 15", "iron_helmet", "");
        cmd("time set 18000");
        turn("autofight", true);
        boolean gone = until(() -> alive0("zombie") == 0, 40);
        check("autofight uses the bow at a distance", gone && count("arrow") < 32, (32 - count("arrow")) + " arrows, health " + health());
        turn("autofight", false);

        reset();
        slot("hotbar.0", "iron_sword");
        slot("armor.chest", "iron_chestplate");
        slot("hotbar.5", "potion 1 0 {Potion:\"minecraft:strength\"}");
        slot("hotbar.6", "potion 1 0 {Potion:\"minecraft:strong_healing\"}");
        slot("hotbar.7", "splash_potion 1 0 {Potion:\"minecraft:strong_healing\"}");
        for (int i = 0; i < 3; i++) summon("zombie", (i * 2 - 2) + " 4 15", "iron_helmet", "");
        hurt(player -> DamageSource.MAGIC, 12);
        turn("autofight", true);
        boolean[] strong = new boolean[1];
        int before = deaths;
        until(() -> {
            strong[0] |= p().isPotionActive(net.minecraft.init.MobEffects.STRENGTH);
            return alive0("zombie") == 0 || deaths > before;
        }, 60);
        check("autofight with potions", deaths == before && (strong[0] || count("potion") + count("splash_potion") < 3),
                "strength " + strong[0] + ", potions left " + (count("potion") + count("splash_potion")) + ", zombies left " + alive("zombie") + ", health " + health());
        turn("autofight", false);
        set("autofight", "umkreis", 8.0);
        cmd("time set 6000");
    }

    /** Three zombies: a sword and a chest plate have to win, nearly dead without blocks only shows how it ends. */
    private void group() throws Exception {
        cmd("time set 18000");
        for (int run = 1; run <= 7; run++) {
            boolean weak = run > 4;
            reset();
            slot("hotbar.0", weak ? "wooden_sword" : "iron_sword");
            if (!weak) slot("armor.chest", "iron_chestplate");
            slot("hotbar.2", "cooked_beef 16");
            for (int i = 0; i < 3; i++) summon("zombie", (i * 2 - 2) + " 4 7", "iron_helmet", "");
            if (weak) hurt(player -> DamageSource.MAGIC, 14);
            sleep(5);
            float[] low = {20};
            int before = deaths;
            long start = System.currentTimeMillis();
            turn("autofight", true);
            boolean over = until(() -> { low[0] = Math.min(low[0], p().getHealth()); return deaths > before || alive0("zombie") == 0; }, weak ? 25 : 60);
            check((weak ? "no blocks, run " : "group with iron sword, run ") + run, deaths == before && (weak || over),
                    String.format("%.0f s, lowest health %.1f, zombies left %d", (System.currentTimeMillis() - start) / 1000.0, low[0], alive("zombie")));
            turn("autofight", false);
        }
        cmd("time set 6000");
    }

    /** Longer than the 4 seconds a server tolerates without allow-flight. */
    private void flight() throws Exception {
        cmd("tp @p 0.5 14 0.5");
        turn("flight", true);
        boolean kicked = until(() -> p() == null, 10);
        check("flight for 10 s", !kicked, kicked ? "kicked" : position().y);
        if (!kicked) turn("flight", false);
    }
}
