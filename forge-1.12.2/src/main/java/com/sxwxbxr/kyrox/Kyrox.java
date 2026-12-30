package com.sxwxbxr.kyrox;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.KeyBinding;
import net.minecraftforge.client.event.InputUpdateEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.client.registry.ClientRegistry;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.input.Keyboard;

@Mod(modid = "kyrox", name = "Kyrox Client", clientSideOnly = true, acceptableRemoteVersions = "*", acceptedMinecraftVersions = "[1.12.2]")
public final class Kyrox {
    public static final Logger LOG = LogManager.getLogger("kyrox");
    static final KeyBinding MENU = new KeyBinding("key.kyrox.menu", Keyboard.KEY_INSERT, Modules.KEYS);

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        Modules.load();
        ClientRegistry.registerKeyBinding(MENU);
        for (Module m : Modules.ALL) ClientRegistry.registerKeyBinding(m.key);
        MinecraftForge.EVENT_BUS.register(this);
        MinecraftForge.EVENT_BUS.register(new Hooks());
    }

    /** Before the first hit at every new block, from the player or from Baritone. */
    @SubscribeEvent
    public void onDig(PlayerInteractEvent.LeftClickBlock e) {
        if (e.getEntityPlayer() instanceof EntityPlayerSP p) Modules.AUTO_TOOL.before(p, e.getPos());
    }

    @SubscribeEvent
    public void onInput(InputUpdateEvent e) {
        Control.apply(e);
    }

    @SubscribeEvent
    public void onHud(RenderGameOverlayEvent.Post e) {
        if (e.getType() == RenderGameOverlayEvent.ElementType.ALL) Hud.draw();
    }

    @SubscribeEvent
    public void onWorldDrawn(RenderWorldLastEvent e) {
        Hud.project(e.getPartialTicks());
        Modules.XRAY.draw();
        Modules.ESP.draw(e.getPartialTicks());
    }

    @SubscribeEvent
    public void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        while (MENU.isPressed()) if (mc.player != null) mc.displayGuiScreen(new MenuScreen());
        Modules.tick(mc.world == null ? null : mc.player);
    }
}
