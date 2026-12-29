package com.sxwxbxr.hausclient.modules;

import com.sxwxbxr.hausclient.Module;
import com.sxwxbxr.hausclient.core.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;

public final class Movement {
    private Movement() {}

    /** The surface is made solid in mixin.LivingEntityMixin; this brings the player up to it. */
    public static final class Jesus extends Module {
        public Jesus() {
            super(Category.BEWEGUNG, "jesus", "Jesus");
        }

        public boolean stands(LocalPlayer p) {
            return active() && !p.isShiftKeyDown() && !p.isUnderWater() && p.fallDistance < 3;
        }

        @Override protected void tick(LocalPlayer p) {
            if (stands(p) && p.isInWater() && p.getFluidHeight(FluidTags.WATER) > 0.05 && !p.getAbilities().flying)
                p.setDeltaMovement(p.getDeltaMovement().x, 0.11, p.getDeltaMovement().z);
        }
    }

    public static final class Flight extends Module {
        private final Setting.Num speed = num("tempo", "Tempo", 0.05, 0.02, 0.3, 0.01);
        private float oldSpeed;
        private boolean oldFlying;

        public Flight() {
            super(Category.BEWEGUNG, "flight", "Flight");
        }

        @Override protected void onEnable(LocalPlayer p) {
            oldSpeed = p.getAbilities().getFlyingSpeed();
            oldFlying = p.getAbilities().flying;
        }

        @Override protected void tick(LocalPlayer p) {
            p.getAbilities().flying = true;
            p.getAbilities().setFlyingSpeed(speed.value.floatValue());
        }

        @Override protected void onDisable(LocalPlayer p) {
            if (p == null) return;
            p.getAbilities().flying = oldFlying && p.getAbilities().mayfly;
            p.getAbilities().setFlyingSpeed(oldSpeed);
        }
    }

    /** An attribute changed only in the client, renewed because the server overwrites the modifiers. */
    public static final class Boost extends Module {
        private final Holder<Attribute> attribute;
        private final AttributeModifier.Operation operation;
        private final Setting.Num amount;
        private final Identifier modifier;

        private Boost(String id, String name, Holder<Attribute> attribute, AttributeModifier.Operation operation, String label, double value, double max) {
            super(Category.BEWEGUNG, id, name);
            this.attribute = attribute;
            this.operation = operation;
            amount = num("mehr", label, value, 0.1, max, 0.1);
            modifier = Identifier.fromNamespaceAndPath("hausclient", id);
        }

        public static Boost speed() {
            return new Boost("speed", "Speed", Attributes.MOVEMENT_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, "Zusätzliches Tempo (1 = doppelt)", 0.5, 3);
        }

        public static Boost step() {
            return new Boost("step", "Step", Attributes.STEP_HEIGHT, AttributeModifier.Operation.ADD_VALUE, "Zusätzliche Stufenhöhe", 0.5, 1.5);
        }

        @Override protected void tick(LocalPlayer p) {
            var a = p.getAttribute(attribute);
            if (a != null) a.addOrUpdateTransientModifier(new AttributeModifier(modifier, amount.value, operation));
        }

        @Override protected void onDisable(LocalPlayer p) {
            if (p != null && p.getAttribute(attribute) != null) p.getAttribute(attribute).removeModifier(modifier);
        }
    }
}
