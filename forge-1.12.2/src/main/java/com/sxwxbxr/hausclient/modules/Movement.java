package com.sxwxbxr.hausclient.modules;

import com.sxwxbxr.hausclient.Module;
import com.sxwxbxr.hausclient.core.Setting;
import java.util.UUID;
import net.minecraft.block.material.Material;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;

public final class Movement {
    private Movement() {}

    /** The surface is made solid in Hooks; this brings the player up to it. */
    public static final class Jesus extends Module {
        public Jesus() {
            super(Category.BEWEGEN, "jesus", "Jesus");
        }

        public boolean stands(EntityPlayerSP p) {
            return active() && !p.isSneaking() && !p.isInsideOfMaterial(Material.WATER) && p.fallDistance < 3;
        }

        @Override protected void tick(EntityPlayerSP p) {
            if (stands(p) && p.isInWater() && !p.capabilities.isFlying) p.motionY = 0.11;
        }
    }

    public static final class Flight extends Module {
        private final Setting.Num speed = num("tempo", "Tempo", 0.05, 0.02, 0.3, 0.01);
        private float oldSpeed;
        private boolean oldFlying;

        public Flight() {
            super(Category.BEWEGEN, "flight", "Flight");
        }

        @Override protected void onEnable(EntityPlayerSP p) {
            oldSpeed = p.capabilities.getFlySpeed();
            oldFlying = p.capabilities.isFlying;
        }

        @Override protected void tick(EntityPlayerSP p) {
            p.capabilities.isFlying = true;
            p.capabilities.setFlySpeed(speed.value.floatValue());
        }

        @Override protected void onDisable(EntityPlayerSP p) {
            if (p == null) return;
            p.capabilities.isFlying = oldFlying && p.capabilities.allowFlying;
            p.capabilities.setFlySpeed(oldSpeed);
        }
    }

    /** An attribute changed only in the client, renewed because the server overwrites the modifiers. */
    public static final class Speed extends Module {
        private static final UUID ID = UUID.fromString("7d0c7a52-1f44-4f4b-9d2f-6b6f0a9f4a11");
        private final Setting.Num amount = num("mehr", "Zusätzliches Tempo (1 = doppelt)", 0.5, 0.1, 3, 0.1);

        public Speed() {
            super(Category.BEWEGEN, "speed", "Speed");
        }

        private static IAttributeInstance attribute(EntityPlayerSP p) {
            return p.getEntityAttribute(SharedMonsterAttributes.MOVEMENT_SPEED);
        }

        @Override protected void tick(EntityPlayerSP p) {
            attribute(p).removeModifier(ID);
            attribute(p).applyModifier(new AttributeModifier(ID, "hausclient speed", amount.value, 2).setSaved(false));
        }

        @Override protected void onDisable(EntityPlayerSP p) {
            if (p != null) attribute(p).removeModifier(ID);
        }
    }

    public static final class Step extends Module {
        private static final float VANILLA = 0.6f;
        private final Setting.Num amount = num("mehr", "Zusätzliche Stufenhöhe", 0.5, 0.1, 1.5, 0.1);

        public Step() {
            super(Category.BEWEGEN, "step", "Step");
        }

        @Override protected void tick(EntityPlayerSP p) {
            p.stepHeight = VANILLA + amount.value.floatValue();
        }

        @Override protected void onDisable(EntityPlayerSP p) {
            if (p != null) p.stepHeight = VANILLA;
        }
    }
}
