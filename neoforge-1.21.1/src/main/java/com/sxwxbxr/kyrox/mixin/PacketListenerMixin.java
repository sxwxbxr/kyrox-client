package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
class PacketListenerMixin {
    /** Every packet comes twice: from the network thread, and again once the game has time for it. */
    @Inject(method = "handleLogin", at = @At("HEAD"))
    private void kyrox$joined(ClientboundLoginPacket packet, CallbackInfo ci) {
        if (!Minecraft.getInstance().isSameThread()) Modules.LOADING.login(packet.playerId());
    }

    @Inject(method = "handleDamageEvent", at = @At("HEAD"))
    private void kyrox$blowWhileLoading(ClientboundDamageEventPacket packet, CallbackInfo ci) {
        if (!Minecraft.getInstance().isSameThread()) Modules.LOADING.damage(packet.entityId());
    }

    @Inject(method = "handleSetHealth", at = @At("HEAD"))
    private void kyrox$hurtWhileLoading(ClientboundSetHealthPacket packet, CallbackInfo ci) {
        if (Minecraft.getInstance().isSameThread()) return;
        String why = Modules.LOADING.health(packet.getHealth());
        if (why != null) ((ClientPacketListener) (Object) this).getConnection().disconnect(Component.literal(why));
    }

    @Inject(method = "handleSetEntityMotion", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V"))
    private void kyrox$noHitKnockback(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        var me = Minecraft.getInstance().player;
        if (Modules.ANTI_KNOCKBACK.active() && me != null && packet.getId() == me.getId()) ci.cancel();
    }

    /** After the thread check and before the item is gone. */
    @Inject(method = "handleTakeItemEntity", at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/multiplayer/ClientLevel;getEntity(I)Lnet/minecraft/world/entity/Entity;"))
    private void kyrox$picked(ClientboundTakeItemEntityPacket packet, CallbackInfo ci) {
        var mc = Minecraft.getInstance();
        if (mc.player != null && packet.getPlayerId() == mc.player.getId() && mc.level.getEntity(packet.getItemId()) instanceof ItemEntity e) Modules.MESSAGE.picked(e.getItem(), packet.getAmount());
    }

    @Inject(method = "handleAnimate", at = @At("TAIL"))
    private void kyrox$critSeen(ClientboundAnimatePacket packet, CallbackInfo ci) {
        if (packet.getAction() == ClientboundAnimatePacket.CRITICAL_HIT) Modules.CRITICALS.seen(packet.getId());
    }

    @Redirect(method = "handleExplosion", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 kyrox$noBlastKnockback(Vec3 movement, double x, double y, double z) {
        return Modules.ANTI_KNOCKBACK.active() ? movement : movement.add(x, y, z);
    }
}
