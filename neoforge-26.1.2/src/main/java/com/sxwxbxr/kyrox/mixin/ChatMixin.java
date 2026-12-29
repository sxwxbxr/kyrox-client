package com.sxwxbxr.kyrox.mixin;

import com.sxwxbxr.kyrox.Modules;
import java.util.List;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Folds repeated lines into one with a counter. */
@Mixin(ChatComponent.class)
abstract class ChatMixin {
    @Shadow @Final private List<GuiMessage> allMessages;
    @Unique private String kyrox$last;
    @Unique private int kyrox$times;

    @Shadow protected abstract void refreshTrimmedMessages();

    @ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD"), argsOnly = true)
    private Component kyrox$fold(Component contents) {
        String text = contents.getString();
        if (!Modules.ANTI_SPAM.active() || !text.equals(kyrox$last) || allMessages.isEmpty()) {
            kyrox$last = text;
            kyrox$times = 1;
            return contents;
        }
        allMessages.removeFirst();
        refreshTrimmedMessages();
        return contents.copy().append(" [x" + ++kyrox$times + "]");
    }
}
