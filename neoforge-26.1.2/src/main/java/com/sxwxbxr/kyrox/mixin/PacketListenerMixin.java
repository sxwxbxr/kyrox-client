package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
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
            target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
    private void kyrox$noHitKnockback(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
        var me = Minecraft.getInstance().player;
        if (Modules.ANTI_KNOCKBACK.active() && me != null && packet.id() == me.getId()) ci.cancel();
    }

    @Inject(method = "handleAnimate", at = @At("TAIL"))
    private void kyrox$critSeen(ClientboundAnimatePacket packet, CallbackInfo ci) {
        if (packet.getAction() == ClientboundAnimatePacket.CRITICAL_HIT) Modules.CRITICALS.seen(packet.getId());
    }

    @Redirect(method = "handleExplosion", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/network/protocol/game/ClientboundExplodePacket;playerKnockback()Ljava/util/Optional;"))
    private Optional<Vec3> kyrox$noBlastKnockback(ClientboundExplodePacket packet) {
        return Modules.ANTI_KNOCKBACK.active() ? Optional.empty() : packet.playerKnockback();
    }
}
