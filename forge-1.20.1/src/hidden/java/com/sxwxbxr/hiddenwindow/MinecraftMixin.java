package com.sxwxbxr.hiddenwindow;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Minecraft assumes focus until told otherwise and would grab the mouse. */
@Mixin(Minecraft.class)
class MinecraftMixin {
    @Inject(method = "isWindowActive", at = @At("HEAD"), cancellable = true)
    private void neverFocused(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}
