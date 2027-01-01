package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Stores;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonPacketListenerImpl.class)
class AnswerMixin {
    /** Network thread. Refined Storage itself passes the answer only to its own window for orders. */
    @Inject(method = "handleCustomPayload(Lnet/minecraft/network/protocol/common/ClientboundCustomPayloadPacket;)V", at = @At("HEAD"))
    private void kyrox$answered(ClientboundCustomPayloadPacket packet, CallbackInfo ci) {
        Stores.heard(packet.payload());
    }
}
