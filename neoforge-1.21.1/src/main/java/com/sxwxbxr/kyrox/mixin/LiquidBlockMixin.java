package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The surface of water is solid for a player with Jesus. */
@Mixin(LiquidBlock.class)
class LiquidBlockMixin {
    @Unique private static final VoxelShape KYROX$SURFACE = Block.box(0, 0, 0, 16, 14, 16);

    @Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
    private void kyrox$surface(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
        // The context first: block states are cached during the bootstrap, before there is a Minecraft instance.
        if (context instanceof EntityCollisionContext c && c.getEntity() instanceof LocalPlayer p && p == Minecraft.getInstance().player && Modules.JESUS.stands(p)
                && state.getFluidState().is(FluidTags.WATER) && !level.getFluidState(pos.above()).is(FluidTags.WATER)
                && context.isAbove(KYROX$SURFACE, pos, true)) cir.setReturnValue(KYROX$SURFACE);
    }
}
