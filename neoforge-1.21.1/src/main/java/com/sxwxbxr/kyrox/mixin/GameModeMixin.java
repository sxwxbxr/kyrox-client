package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.BaseGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
class GameModeMixin {
    @Inject(method = {"startDestroyBlock", "continueDestroyBlock"}, at = @At("HEAD"), cancellable = true)
    private void kyrox$keepBase(BlockPos at, Direction side, CallbackInfoReturnable<Boolean> ci) {
        if (BaseGuard.refusesDigging(at)) ci.setReturnValue(false);
    }

    @Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
    private void kyrox$keepBlock(BlockPos at, CallbackInfoReturnable<Boolean> ci) {
        if (BaseGuard.refusesDigging(at)) ci.setReturnValue(false);
        else BaseGuard.breaking(Minecraft.getInstance().level.getBlockState(at));
    }

    @Inject(method = "destroyBlock", at = @At("RETURN"))
    private void kyrox$broke(BlockPos at, CallbackInfoReturnable<Boolean> ci) {
        if (ci.getReturnValueZ()) BaseGuard.broke(at);
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void kyrox$placeNothing(LocalPlayer p, InteractionHand hand, BlockHitResult hit, CallbackInfoReturnable<InteractionResult> ci) {
        if (BaseGuard.refusesUse(p, hit.getBlockPos(), hit, p.getItemInHand(hand))) ci.setReturnValue(InteractionResult.FAIL);
    }
}
