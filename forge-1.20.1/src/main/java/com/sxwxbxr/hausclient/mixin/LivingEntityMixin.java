package com.sxwxbxr.hausclient.mixin;

import com.sxwxbxr.hausclient.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** What striders do on lava; mixin.LiquidBlockMixin gives the water its surface. */
@Mixin(LivingEntity.class)
class LivingEntityMixin {
    @Inject(method = "canStandOnFluid", at = @At("HEAD"), cancellable = true)
    private void hausclient$stand(FluidState fluid, CallbackInfoReturnable<Boolean> cir) {
        if (hausclient$walks() && fluid.is(FluidTags.WATER)) cir.setReturnValue(true);
    }

    private boolean hausclient$walks() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p != null && (Object) this == p && Modules.JESUS.stands(p);
    }
}
