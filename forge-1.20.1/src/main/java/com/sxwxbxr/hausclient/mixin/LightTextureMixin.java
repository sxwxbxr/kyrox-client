package com.sxwxbxr.hausclient.mixin;

import com.sxwxbxr.hausclient.Modules;
import net.minecraft.client.renderer.LightTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Every entry of the lightmap is white. */
@Mixin(LightTexture.class)
class LightTextureMixin {
    @ModifyArg(method = "updateLightTexture", index = 2,
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/NativeImage;setPixelRGBA(III)V"))
    private int hausclient$bright(int color) {
        return Modules.FULLBRIGHT.active() ? -1 : color;
    }
}
