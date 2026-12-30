package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
class MinecraftMixin {
    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void kyrox$keepDigging(boolean down, CallbackInfo ci) {
        if (down && Modules.fighting() || Modules.SHELTER.digging() || Modules.RESTOCK.digging() || Modules.AFK_MINING.digging() || Modules.AUTO_FIGHT.digging()) ci.cancel();
    }
}
