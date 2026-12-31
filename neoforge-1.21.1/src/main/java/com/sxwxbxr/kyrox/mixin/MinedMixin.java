package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
class MinedMixin {
    private String kyrox$block = "";

    @Inject(method = "destroyBlock", at = @At("HEAD"))
    private void kyrox$before(BlockPos at, CallbackInfoReturnable<Boolean> ci) {
        var level = Minecraft.getInstance().level;
        kyrox$block = level == null ? "" : net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(at).getBlock()).toString();
    }

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void kyrox$after(BlockPos at, CallbackInfoReturnable<Boolean> ci) {
        if (ci.getReturnValue()) Modules.MESSAGE.mined(kyrox$block);
    }
}
