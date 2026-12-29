package com.sxwxbxr.hausclient.mixin;

import com.sxwxbxr.hausclient.Modules;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapRenderStateExtractor.class)
class LightmapMixin {
    @Inject(method = "extract", at = @At("RETURN"))
    private void hausclient$bright(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        if (!state.needsUpdate || !Modules.FULLBRIGHT.active()) return;
        state.ambientColor = new Vector3f(1, 1, 1);
        state.brightness = 1;
        state.darknessEffectScale = 0;
        state.bossOverlayWorldDarkening = 0;
        state.nightVisionEffectIntensity = 1;
        state.nightVisionColor = new Vector3f(1, 1, 1);
    }
}
