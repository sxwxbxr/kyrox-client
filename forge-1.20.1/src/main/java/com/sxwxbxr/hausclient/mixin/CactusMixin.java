package com.sxwxbxr.hausclient.mixin;

import com.sxwxbxr.hausclient.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A full block keeps the player far enough away to not touch the spikes. */
@Mixin(CactusBlock.class)
class CactusMixin {
    @Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
    private void hausclient$full(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        if (Modules.ANTI_CACTUS.active() && context instanceof EntityCollisionContext c && c.getEntity() != null
                && c.getEntity() == Minecraft.getInstance().player) cir.setReturnValue(Shapes.block());
    }
}
