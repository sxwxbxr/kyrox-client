package com.sxwxbxr.hausclient.mixin;

import com.sxwxbxr.hausclient.Modules;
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
    @Unique private String hausclient$last;
    @Unique private int hausclient$times;

    @Shadow protected abstract void refreshTrimmedMessages();

    @ModifyVariable(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/multiplayer/chat/GuiMessageSource;Lnet/minecraft/client/multiplayer/chat/GuiMessageTag;)V",
            at = @At("HEAD"), argsOnly = true)
    private Component hausclient$fold(Component contents) {
        String text = contents.getString();
        if (!Modules.ANTI_SPAM.active() || !text.equals(hausclient$last) || allMessages.isEmpty()) {
            hausclient$last = text;
            hausclient$times = 1;
            return contents;
        }
        allMessages.removeFirst();
        refreshTrimmedMessages();
        return contents.copy().append(" [x" + ++hausclient$times + "]");
    }
}
