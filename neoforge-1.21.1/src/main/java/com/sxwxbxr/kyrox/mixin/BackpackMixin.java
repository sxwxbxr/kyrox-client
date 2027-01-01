package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.p3pp3rf1y.sophisticatedbackpacks.network.BackpackContentsPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What is in a worn backpack, each time the server answers. */
@Pseudo
@Mixin(targets = "net.p3pp3rf1y.sophisticatedbackpacks.network.BackpackContentsPayload", remap = false)
class BackpackMixin {
    @Inject(method = "handlePayload", at = @At("HEAD"))
    private static void kyrox$contents(BackpackContentsPayload payload, IPayloadContext context, CallbackInfo ci) {
        if (payload.backpackContents() != null) Modules.MESSAGE.contents(payload.backpackUuid().toString(), payload.backpackContents());
    }
}
