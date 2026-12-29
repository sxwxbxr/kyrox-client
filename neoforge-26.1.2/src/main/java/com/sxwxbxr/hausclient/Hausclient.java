package com.sxwxbxr.hausclient;

import com.mojang.logging.LogUtils;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

@Mod(value = "hausclient", dist = Dist.CLIENT)
public final class Hausclient {
    public static final Logger LOG = LogUtils.getLogger();
    private static final KeyMapping MENU = new KeyMapping("key.hausclient.menu", GLFW.GLFW_KEY_INSERT, Modules.KEYS);

    public Hausclient(IEventBus modBus) {
        Modules.load();
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> {
            e.registerCategory(Modules.KEYS);
            e.register(MENU);
            for (Module m : Modules.ALL) e.register(m.key);
        });
        NeoForge.EVENT_BUS.addListener(ClientChatEvent.class, e -> {
            if (BaritoneLink.blocksChat(e.getMessage(), Modules.allowed())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(MovementInputUpdateEvent.class, Control::apply);
        NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class, e -> Hud.draw(e.getGuiGraphics(), e.getPartialTick().getGameTimeDeltaPartialTick(true)));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            Minecraft mc = Minecraft.getInstance();
            while (MENU.consumeClick()) if (mc.player != null) mc.setScreen(new MenuScreen());
            Modules.tick(mc.level == null ? null : mc.player);
        });
    }
}
