package com.sxwxbxr.hausclient;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Notes which mixins really took hold, so that another mod only costs one function and not the start of the game. */
public final class MixinCheck implements IMixinConfigPlugin {
    /** A system property, because this class may be loaded apart from the mod. */
    private static final String DONE = "hausclient.mixins";

    static boolean works(String mixin) {
        return System.getProperty(DONE, "").contains("." + mixin + ";");
    }

    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {
        // Compared with the source, because Mixin drops a handler that found no place.
        for (MethodNode m : info.getClassNode(0).methods)
            if (m.name.startsWith("hausclient$") && !called(node, m.name)) return;
        System.setProperty(DONE, System.getProperty(DONE, "") + mixin + ";");
    }

    private static boolean called(ClassNode node, String handler) {
        for (MethodNode m : node.methods)
            for (var i : m.instructions) if (i instanceof MethodInsnNode call && call.name.endsWith(handler)) return true;
        return false;
    }

    @Override public void onLoad(String mixinPackage) {}

    @Override public String getRefMapperConfig() {
        return null;
    }

    @Override public boolean shouldApplyMixin(String target, String mixin) {
        return true;
    }

    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}

    @Override public List<String> getMixins() {
        return null;
    }

    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
