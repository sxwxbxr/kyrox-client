package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.BaseGuard;
import com.sxwxbxr.kyrox.Modules;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Changes the on-ground flag only for the packet that is about to be sent. */
@Mixin(LocalPlayer.class)
class LocalPlayerMixin {
    @Unique private boolean kyrox$real;

    @Inject(method = "sendPosition", at = @At("HEAD"))
    private void kyrox$claim(CallbackInfo ci) {
        LocalPlayer p = (LocalPlayer) (Object) this;
        kyrox$real = p.onGround();
        boolean fly = Modules.FLIGHT.active();
        // The server adds up fall distance during a descending flight, which the client does not see.
        if (fly || Modules.NO_FALL.active() && p.fallDistance > 2 || BaseGuard.landsOnField(p)) p.setOnGround(true);
    }

    /** AntiHunger: the server charges sprinting only if it knows of it. Swimming needs it, for the size of the player. */
    @ModifyVariable(method = "sendIsSprintingIfNeeded", at = @At("STORE"), ordinal = 0)
    private boolean kyrox$secret(boolean sprinting) {
        return sprinting && (!Modules.ANTI_HUNGER.active() || ((LocalPlayer) (Object) this).isInWater());
    }

    @Inject(method = "sendPosition", at = @At("RETURN"))
    private void kyrox$restore(CallbackInfo ci) {
        LocalPlayer p = (LocalPlayer) (Object) this;
        if (p.onGround() != kyrox$real) p.setOnGround(kyrox$real);
    }
}
