package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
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
    private void kyrox$stand(FluidState fluid, CallbackInfoReturnable<Boolean> cir) {
        if (kyrox$walks() && fluid.is(FluidTags.WATER)) cir.setReturnValue(true);
    }

    private boolean kyrox$walks() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p != null && (Object) this == p && Modules.JESUS.stands(p);
    }
}
