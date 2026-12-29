package com.sxwxbxr.hiddenwindow;

import com.mojang.blaze3d.platform.Window;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The test game never shows its window, so it can take neither focus nor mouse. Needs earlyWindowControl = false. */
@Mixin(Window.class)
class WindowMixin {
    /** Only sets hints, because Sodium already replaces the call that creates the window. */
    @Inject(method = "createGlfwWindow", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/GpuBackend;setWindowHints()V", shift = At.Shift.AFTER))
    private static void hidden(CallbackInfoReturnable<Long> cir) {
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
    }

    /** Minecraft assumes focus until told otherwise and would grab the mouse. */
    @Inject(method = "isFocused", at = @At("HEAD"), cancellable = true)
    private void neverFocused(CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(false);
    }
}
