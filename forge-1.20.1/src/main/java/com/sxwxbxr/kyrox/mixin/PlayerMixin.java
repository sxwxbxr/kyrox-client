package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
class PlayerMixin {
    @Inject(method = "isPushedByFluid", at = @At("HEAD"), cancellable = true)
    private void kyrox$noCurrent(CallbackInfoReturnable<Boolean> cir) {
        if (Modules.ANTI_WATER_PUSH.active() && (Object) this == Minecraft.getInstance().player) cir.setReturnValue(false);
    }
}
