package com.sxwxbxr.hausclient.mixin;

import com.sxwxbxr.hausclient.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
class PacketListenerMixin {
    @Inject(method = "handleSetEntityMotion", cancellable = true, at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/util/thread/BlockableEventLoop;)V"))
    private void hausclient$noHitKnockback(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        var me = Minecraft.getInstance().player;
        if (Modules.ANTI_KNOCKBACK.active() && me != null && packet.getId() == me.getId()) ci.cancel();
    }

    @Inject(method = "handleAnimate", at = @At("TAIL"))
    private void hausclient$critSeen(ClientboundAnimatePacket packet, CallbackInfo ci) {
        if (packet.getAction() == ClientboundAnimatePacket.CRITICAL_HIT) Modules.CRITICALS.seen(packet.getId());
    }

    @Redirect(method = "handleExplosion", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/phys/Vec3;add(DDD)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 hausclient$noBlastKnockback(Vec3 movement, double x, double y, double z) {
        return Modules.ANTI_KNOCKBACK.active() ? movement : movement.add(x, y, z);
    }
}
