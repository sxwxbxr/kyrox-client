package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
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

    @Inject(method = "maybeBackOffFromEdge", at = @At("HEAD"), cancellable = true)
    private void kyrox$edge(Vec3 step, MoverType type, CallbackInfoReturnable<Vec3> cir) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || (Object) this != p || type != MoverType.SELF && type != MoverType.PLAYER) return;
        Vec3 to = Modules.ANTI_FALL.guard(p, step);
        if (to != step) cir.setReturnValue(to);
    }
}
