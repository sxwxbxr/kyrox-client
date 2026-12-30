package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.CritRate;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.MobEffects;
import net.minecraft.network.play.client.CPacketEntityAction;
import net.minecraft.network.play.client.CPacketPlayer;
import net.minecraft.util.math.AxisAlignedBB;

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
    public boolean replacesLeap(EntityPlayerSP p) {
        return works() && p.onGround && safe(p);
    }

    private static boolean safe(EntityPlayerSP p) {
        if (p.isInWater() || p.isInLava() || p.isOnLadder() || p.isRiding() || p.isPotionActive(MobEffects.BLINDNESS) || p.capabilities.isFlying) return false;
        if (Modules.SHELTER.running() || !p.world.getCollisionBoxes(p, p.getEntityBoundingBox().offset(0, HOP, 0)).isEmpty()) return false;
        // Beside a cliff: nothing within three blocks below one of the neighbouring places.
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
            AxisAlignedBB beside = p.getEntityBoundingBox().offset(x, 0, z).expand(0, -3, 0);
            if (p.world.getCollisionBoxes(p, beside).isEmpty()) return false;
        }
        return true;
    }

    /** Called right before the attack packet of a hit leaves. */
    public void before(EntityPlayerSP p, Entity target) {
        if (!active() || !(target instanceof EntityLivingBase) || p.getCooledAttackStrength(0.5f) <= 0.9f) return;
        // Already falling after a real jump: only sprinting would still prevent it.
        boolean falling = !p.onGround && p.motionY < 0;
        if (!falling && !(p.onGround && safe(p))) return;
        if (p.isSprinting()) command(p, CPacketEntityAction.Action.STOP_SPRINTING);
        if (!falling) {
            move(p, HOP);
            move(p, 0);
        }
        pending = true;
        rate.hit(target.getEntityId(), now);
    }

    public void seen(int entity) {
        rate.seen(entity);
    }

    private static void move(EntityPlayerSP p, double up) {
        p.connection.sendPacket(new CPacketPlayer.Position(p.posX, p.getEntityBoundingBox().minY + up, p.posZ, false));
    }

    private static void command(EntityPlayerSP p, CPacketEntityAction.Action action) {
        p.connection.sendPacket(new CPacketEntityAction(p, action));
    }

    /** After the hit: the server hears the truth again. A client standing still would not say it by itself. */
    private void restore(EntityPlayerSP p) {
        if (!pending) return;
        pending = false;
        p.connection.sendPacket(new CPacketPlayer(p.onGround));
        if (p.isSprinting()) command(p, CPacketEntityAction.Action.START_SPRINTING);
    }

    @Override protected void tick(EntityPlayerSP p) {
        now++;
        rate.tick(now);
        restore(p);
    }

    @Override protected void onDisable(EntityPlayerSP p) {
        if (p != null) restore(p);
        pending = false;
    }
}
