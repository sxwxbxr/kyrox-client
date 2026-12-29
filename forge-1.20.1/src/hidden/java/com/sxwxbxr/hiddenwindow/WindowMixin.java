package com.sxwxbxr.hiddenwindow;

import com.mojang.blaze3d.platform.Window;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * The test game never shows its window, so it can take neither focus nor mouse.
 * Needs earlyWindowControl = false, else Forge has opened its own window before any mod is loaded.
 */
@Mixin(Window.class)
class WindowMixin {
    /** Oculus takes glfwDefaultWindowHints, others the creation itself, so this hangs on the first hint in between. */
    @Redirect(method = "<init>", at = @At(value = "INVOKE", target = "Lorg/lwjgl/glfw/GLFW;glfwWindowHint(II)V", ordinal = 0, remap = false))
    private void hidden(int hint, int value) {
        GLFW.glfwWindowHint(hint, value);
        GLFW.glfwWindowHint(GLFW.GLFW_VISIBLE, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
        GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
    }
}
