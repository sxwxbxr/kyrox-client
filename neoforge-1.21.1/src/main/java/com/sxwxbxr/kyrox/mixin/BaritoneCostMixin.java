package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.BaseGuard;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Baritone 1.11.3, CalculationContext: what placing (a) and breaking (b) a block costs. The names are only right for this jar, in another one {@link GameModeMixin} remains. */
@Pseudo
@Mixin(targets = "baritone.ca", remap = false)
class BaritoneCostMixin {
    private static final double NEVER = 1_000_000;

    @Inject(method = {"a(IIILnet/minecraft/world/level/block/state/BlockState;)D", "b(IIILnet/minecraft/world/level/block/state/BlockState;)D"}, at = @At("HEAD"), cancellable = true)
    private void kyrox$aroundBase(int x, int y, int z, BlockState s, CallbackInfoReturnable<Double> ci) {
        if (BaseGuard.avoided(x, y, z)) ci.setReturnValue(NEVER);
    }
}
