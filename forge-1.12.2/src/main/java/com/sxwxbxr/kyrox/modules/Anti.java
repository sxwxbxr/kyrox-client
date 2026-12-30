package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.core.Setting;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.init.MobEffects;
import net.minecraft.network.play.client.CPacketEntityAction;
import net.minecraft.util.EnumHand;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

public final class Anti {
    private Anti() {}

    /** Functions that consist of a hook asking {@link #active()}. */
    public static final class Flag extends Module {
        public Flag(Category category, String id, String name) {
            super(category, id, name);
        }
    }

    public static final class EntityPush extends Module {
        public EntityPush() {
            super(Category.ANTI, "antientitypush", "AntiEntityPush");
        }

        @Override protected void tick(EntityPlayerSP p) {
            p.entityCollisionReduction = 1;
        }

        @Override protected void onDisable(EntityPlayerSP p) {
            if (p != null) p.entityCollisionReduction = 0;
        }
    }

    /** Keeps the sprinting to itself; the packet is held back in a hook. */
    public static final class Hunger extends Module {
        public Hunger() {
            super(Category.ANTI, "antihunger", "AntiHunger");
        }

        @Override protected void onEnable(EntityPlayerSP p) {
            if (p.isSprinting()) p.connection.sendPacket(new CPacketEntityAction(p, CPacketEntityAction.Action.STOP_SPRINTING));
        }

        /** The server sends the speed without the sprint it does not know of, for example after a potion. */
        @Override protected void tick(EntityPlayerSP p) {
            if (p.isSprinting()) p.setSprinting(true);
        }
    }

    public static final class Afk extends Module {
        private final Setting.Num seconds = num("sekunden", "Bewegen nach Sekunden ohne Eingabe", 60, 10, 600, 10);
        private int idle;
        private float yaw;

        public Afk() {
            super(Category.ANTI, "antiafk", "AntiAFK");
        }

        @Override protected void onEnable(EntityPlayerSP p) {
            idle = 0;
        }

        @Override protected void tick(EntityPlayerSP p) {
            boolean still = p.motionX * p.motionX + p.motionZ * p.motionZ < 1e-4 && p.rotationYaw == yaw;
            idle = still ? idle + 1 : 0;
            if (idle >= seconds.value * 20) {
                p.rotationYaw += p.getRNG().nextInt(81) - 40;
                if (p.onGround) p.jump();
                p.swingArm(EnumHand.MAIN_HAND);
                idle = 0;
            }
            yaw = p.rotationYaw;
        }
    }

    public static final class Blind extends Module {
        public Blind() {
            super(Category.ANTI, "antiblind", "AntiBlind");
        }

        @Override protected void tick(EntityPlayerSP p) {
            p.removeActivePotionEffect(MobEffects.BLINDNESS);
        }
    }

    /** Nausea and the swirl inside a portal. */
    public static final class Wobble extends Module {
        private float now, before;
        private boolean hidden;

        public Wobble() {
            super(Category.ANTI, "antiwobble", "AntiWobble");
            MinecraftForge.EVENT_BUS.register(this);
        }

        /** Only hidden while drawing: the tick needs the real value for the portal sound. */
        @SubscribeEvent
        public void frame(TickEvent.RenderTickEvent e) {
            if (MC == null || MC.player == null) return;
            if (e.phase == TickEvent.Phase.START) {
                if (!active()) return;
                now = MC.player.timeInPortal;
                before = MC.player.prevTimeInPortal;
                MC.player.timeInPortal = MC.player.prevTimeInPortal = 0;
                hidden = true;
            } else if (hidden) {
                MC.player.timeInPortal = now;
                MC.player.prevTimeInPortal = before;
                hidden = false;
            }
        }

        @Override protected void tick(EntityPlayerSP p) {
            p.removeActivePotionEffect(MobEffects.NAUSEA);
        }
    }
}
