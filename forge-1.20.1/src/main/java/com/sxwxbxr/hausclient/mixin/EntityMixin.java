package com.sxwxbxr.hausclient.mixin;

import com.sxwxbxr.hausclient.Modules;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
class EntityMixin {
    @Inject(method = "push(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"), cancellable = true)
    private void hausclient$noPush(Entity other, CallbackInfo ci) {
        if (!Modules.ANTI_ENTITY_PUSH.active()) return;
        Entity me = Minecraft.getInstance().player;
        if ((Object) this == me || other == me) ci.cancel();
    }
}
