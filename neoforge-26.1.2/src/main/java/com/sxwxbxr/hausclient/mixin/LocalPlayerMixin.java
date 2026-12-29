package com.sxwxbxr.hausclient.mixin;

import com.sxwxbxr.hausclient.Modules;
import com.sxwxbxr.hausclient.core.GroundFlag;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Changes the on-ground flag only for the packet that is about to be sent. */
@Mixin(LocalPlayer.class)
class LocalPlayerMixin {
    @Unique private final GroundFlag hausclient$flag = new GroundFlag();
    @Unique private boolean hausclient$real;

    @Inject(method = "sendPosition", at = @At("HEAD"))
    private void hausclient$claim(CallbackInfo ci) {
        LocalPlayer p = (LocalPlayer) (Object) this;
        hausclient$real = p.onGround();
        boolean fly = Modules.FLIGHT.active();
        // The server adds up fall distance during a descending flight, which the client does not see.
        boolean flag = hausclient$flag.next(hausclient$real, p.getY(), fly ? 99 : p.fallDistance, Modules.ANTI_HUNGER.active(), fly || Modules.NO_FALL.active());
        if (flag != hausclient$real) p.setOnGround(flag);
    }

    @Inject(method = "sendPosition", at = @At("RETURN"))
    private void hausclient$restore(CallbackInfo ci) {
        LocalPlayer p = (LocalPlayer) (Object) this;
        if (p.onGround() != hausclient$real) p.setOnGround(hausclient$real);
    }
}
