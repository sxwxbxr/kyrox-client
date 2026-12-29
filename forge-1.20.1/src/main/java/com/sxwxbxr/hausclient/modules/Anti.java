package com.sxwxbxr.hausclient.modules;

import com.sxwxbxr.hausclient.Module;
import com.sxwxbxr.hausclient.core.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.common.MinecraftForge;

public final class Anti {
    private Anti() {}

    /** Functions that consist of a mixin asking {@link #active()}. */
    public static final class Flag extends Module {
        public Flag(Category category, String id, String name) {
            super(category, id, name);
        }
    }

    public static final class Afk extends Module {
        private final Setting.Num seconds = num("sekunden", "Bewegen nach Sekunden ohne Eingabe", 60, 10, 600, 10);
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
                p.setYRot(p.getYRot() + p.getRandom().nextInt(81) - 40);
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
            MinecraftForge.EVENT_BUS.addListener((TickEvent.RenderTickEvent e) -> {
                if (e.phase == TickEvent.Phase.START) {
                    if (!active() || MC.player == null) return;
                    now = MC.player.spinningEffectIntensity;
                    before = MC.player.oSpinningEffectIntensity;
                    MC.player.spinningEffectIntensity = MC.player.oSpinningEffectIntensity = 0;
                    hidden = true;
                } else {
                    if (hidden && MC.player != null) {
                        MC.player.spinningEffectIntensity = now;
                        MC.player.oSpinningEffectIntensity = before;
                    }
                    hidden = false;
                }
            });
        }

        @Override protected void tick(LocalPlayer p) {
            p.removeEffectNoUpdate(MobEffects.CONFUSION);
        }
    }
}
