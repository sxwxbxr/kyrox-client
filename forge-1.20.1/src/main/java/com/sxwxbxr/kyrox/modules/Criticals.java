package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.CritRate;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/** Makes the server believe in a tiny hop right before a hit, so the hit counts as a critical one. */
public final class Criticals extends Module {
    private static final double HOP = 0.0625;

    private final CritRate rate = new CritRate();
    private long now;
    private boolean pending;

    public Criticals() {
        super(Category.KAMPF, "criticals", "Criticals");
    }

    /** Share of critical hits really seen lately. */
    public double share() {
        return active() ? rate.share() : 0;
    }

    /** This server counts its hits as critical ones, so jumping for them is not needed. */
    public boolean works() {
        return active() && !rate.refused();
    }

    /** The next hit from here will be a critical one. */
    public boolean replacesLeap(LocalPlayer p) {
        return works() && p.onGround() && safe(p);
    }

    private static boolean safe(LocalPlayer p) {
        if (p.isInWater() || p.isInLava() || p.onClimbable() || p.isPassenger() || p.hasEffect(MobEffects.BLINDNESS) || p.getAbilities().flying) return false;
        if (Modules.SHELTER.running() || !p.level().noCollision(p, p.getBoundingBox().move(0, HOP, 0))) return false;
        // Beside a cliff: nothing within three blocks below one of the neighbouring places.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++)
            if (p.level().noCollision(p, p.getBoundingBox().move(x, 0, z).expandTowards(0, -3, 0))) return false;
        return true;
    }

    /** Called right before the attack packet of a hit leaves. */
    public void before(LocalPlayer p, Entity target) {
        if (!active() || !(target instanceof LivingEntity) || p.getAttackStrengthScale(0.5f) <= 0.9f) return;
        // Already falling after a real jump: only sprinting would still prevent it.
        boolean falling = !p.onGround() && p.getDeltaMovement().y < 0;
        if (!falling && !(p.onGround() && safe(p))) return;
        if (p.isSprinting()) command(p, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING);
        if (!falling) {
            move(p, HOP);
            move(p, 0);
        }
        pending = true;
        rate.hit(target.getId(), now);
    }

    public void seen(int entity) {
        rate.seen(entity);
    }

    private static void move(LocalPlayer p, double up) {
        p.connection.send(new ServerboundMovePlayerPacket.Pos(p.getX(), p.getY() + up, p.getZ(), false));
    }

    private static void command(LocalPlayer p, ServerboundPlayerCommandPacket.Action action) {
        p.connection.send(new ServerboundPlayerCommandPacket(p, action));
    }

    /** After the hit: the server hears the truth again. A client standing still would not say it by itself. */
    private void restore(LocalPlayer p) {
        if (!pending) return;
        pending = false;
        p.connection.send(new ServerboundMovePlayerPacket.StatusOnly(p.onGround()));
        if (p.isSprinting() && !Modules.ANTI_HUNGER.active()) command(p, ServerboundPlayerCommandPacket.Action.START_SPRINTING);
    }

    @Override protected void tick(LocalPlayer p) {
        now++;
        rate.tick(now);
        restore(p);
    }

    @Override protected void onDisable(LocalPlayer p) {
        if (p != null) restore(p);
        pending = false;
    }
}
