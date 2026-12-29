package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.GroundFlag;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Changes the on-ground flag only for the packet that is about to be sent. */
@Mixin(LocalPlayer.class)
class LocalPlayerMixin {
    @Unique private final GroundFlag kyrox$flag = new GroundFlag();
    @Unique private boolean kyrox$real;

    @Inject(method = "sendPosition", at = @At("HEAD"))
    private void kyrox$claim(CallbackInfo ci) {
        LocalPlayer p = (LocalPlayer) (Object) this;
        kyrox$real = p.onGround();
        boolean fly = Modules.FLIGHT.active();
        // The server adds up fall distance during a descending flight, which the client does not see.
        boolean flag = kyrox$flag.next(kyrox$real, p.getY(), fly ? 99 : p.fallDistance, Modules.ANTI_HUNGER.active(), fly || Modules.NO_FALL.active());
        if (flag != kyrox$real) p.setOnGround(flag);
    }

    @Inject(method = "sendPosition", at = @At("RETURN"))
    private void kyrox$restore(CallbackInfo ci) {
        LocalPlayer p = (LocalPlayer) (Object) this;
        if (p.onGround() != kyrox$real) p.setOnGround(kyrox$real);
    }
}
