package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.core.Setting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class Anti {
    private Anti() {}

    /** Functions that consist of a mixin asking {@link #active()}. */
    public static final class Flag extends Module {
        public Flag(Category category, String id, String name) {
            super(category, id, name);
        }
    }

    /**
     * While a big pack still loads after joining, the game hangs for most of a minute and no other function can act.
     * The hooks run on the network thread, which goes on meanwhile.
     */
    public static final class Loading extends Module {
        private static final long CALM = 1_000_000_000L, HANG = CALM / 2, LONGEST = 120 * CALM;

        private final Setting.Bool leave = bool("verlassen", "Leave the server when half the health is gone while loading", true);
        private volatile boolean loading;
        private volatile long joined;
        /** Only touched by the network thread. */
        private float first;
        private int self;
        private boolean hurt;
        /** Only touched by the thread of the own server: whether the world was stopped here and not by a command. */
        private boolean stopped;
        private long last, calmSince;

        public Loading() {
            super(Category.ANTI, "ladeschutz", "Loading Protection");
            enabled.value = true;
        }

        /** Network thread, before the game has seen the packet. */
        public void login(int player) {
            first = 0;
            self = player;
            hurt = false;
            joined = System.nanoTime();
            boolean on = loading = enabled.value && broken == null;
            // The own world stands still like after /tick freeze; it is never saved that way.
            own(server -> {
                stopped = on && !server.tickRateManager().isFrozen();
                if (stopped) server.tickRateManager().setFrozen(true);
            });
        }

        /** Network thread. */
        public void damage(int entity) {
            if (entity == self) hurt = true;
        }

        /** Network thread. @return why to leave, or null */
        public String health(float now) {
            if (!loading || !leave.value || Minecraft.getInstance().hasSingleplayerServer()) return null;
            // Without a blow the server only changes the scale, such as extra hearts that end.
            if (!hurt || first == 0) first = now;
            if (now <= 0 || now > first / 2) return null;
            loading = false;
            return "Kyrox Loading Protection: attacked while loading, " + Math.round(now) + " of " + Math.round(first) + " health";
        }

        private static void own(java.util.function.Consumer<net.minecraft.server.MinecraftServer> what) {
            var server = Minecraft.getInstance().getSingleplayerServer();
            if (server != null) server.execute(() -> what.accept(server));
        }

        @Override protected void tick(LocalPlayer p) {
            if (!loading) return;
            long now = System.nanoTime();
            if (MC.screen instanceof ReceivingLevelScreen || now - last > HANG) calmSince = now;
            last = now;
            if (now - calmSince < CALM && now - joined < LONGEST) return;
            Kyrox.LOG.info("Loaded {} s after joining", (now - joined) / CALM);
            onDisable(p);
        }

        @Override protected void onDisable(LocalPlayer p) {
            loading = false;
            own(server -> {
                if (stopped) server.tickRateManager().setFrozen(false);
                stopped = false;
            });
        }
    }

    /** Keeps the sprinting to itself; the packet is held back in a hook. */
    public static final class Hunger extends Module {
        public Hunger() {
            super(Category.ANTI, "antihunger", "AntiHunger");
        }

        /** The server sends the speed without the sprint it does not know of, for example after a potion. */
        @Override protected void tick(LocalPlayer p) {
            if (p.isSprinting()) p.setSprinting(true);
        }
    }

    public static final class Afk extends Module {
        private final Setting.Num seconds = num("sekunden", "Move after seconds without input", 60, 10, 600, 10);
        private int idle;
        private float yaw;

        public Afk() {
            super(Category.ANTI, "antiafk", "AntiAFK");
        }

        @Override protected void onEnable(LocalPlayer p) {
            idle = 0;
        }

        @Override protected void tick(LocalPlayer p) {
            boolean still = p.getDeltaMovement().horizontalDistanceSqr() < 1e-4 && p.getYRot() == yaw;
            idle = still ? idle + 1 : 0;
            if (idle >= seconds.value * 20) {
                p.setYRot(p.getYRot() + p.getRandom().nextInt(-40, 41));
                if (p.onGround()) p.jumpFromGround();
                p.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                idle = 0;
            }
            yaw = p.getYRot();
        }
    }

    public static final class Blind extends Module {
        public Blind() {
            super(Category.ANTI, "antiblind", "AntiBlind");
        }

        @Override protected void tick(LocalPlayer p) {
            p.removeEffectNoUpdate(MobEffects.BLINDNESS);
            p.removeEffectNoUpdate(MobEffects.DARKNESS);
        }
    }

    /** Nausea and the swirl inside a portal. */
    public static final class Wobble extends Module {
        private float now, before;
        private boolean hidden;

        public Wobble() {
            super(Category.ANTI, "antiwobble", "AntiWobble");
            // Only hidden while drawing: the tick needs the real value for the portal sound.
            NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Pre.class, e -> {
                if (!active() || MC.player == null) return;
                now = MC.player.spinningEffectIntensity;
                before = MC.player.oSpinningEffectIntensity;
                MC.player.spinningEffectIntensity = MC.player.oSpinningEffectIntensity = 0;
                hidden = true;
            });
            NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, e -> {
                if (hidden && MC.player != null) {
                    MC.player.spinningEffectIntensity = now;
                    MC.player.oSpinningEffectIntensity = before;
                }
                hidden = false;
            });
        }

        @Override protected void tick(LocalPlayer p) {
            p.removeEffectNoUpdate(MobEffects.CONFUSION);
        }
    }
}
