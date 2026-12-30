package com.sxwxbxr.kyrox;

import com.mojang.logging.LogUtils;
import com.sxwxbxr.kyrox.modules.Render;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

@Mod("kyrox")
public final class Kyrox {
    public static final Logger LOG = LogUtils.getLogger();

    public Kyrox() {
        // Nothing to do on a server, and nothing of the client may be loaded there.
        if (FMLEnvironment.dist == Dist.CLIENT) Client.start();
    }

    /** Own class, because a server has no keys. */
    static final class Client {
        static final KeyMapping MENU = new KeyMapping("key.kyrox.menu", GLFW.GLFW_KEY_INSERT, Modules.KEYS);

        static void start() {
            Modules.load();
            Recipes.listen();
            FMLJavaModLoadingContext.get().getModEventBus().addListener((RegisterKeyMappingsEvent e) -> {
                e.register(MENU);
                for (Module m : Modules.ALL) e.register(m.key);
            });
        // Before the first hit at every new block, from the player or from Baritone.
        MinecraftForge.EVENT_BUS.addListener((PlayerInteractEvent.LeftClickBlock e) -> {
            if (e.getEntity() instanceof LocalPlayer p) Modules.AUTO_TOOL.before(p, e.getPos());
        });
            // Own mouse hits; gameMode.attack sends its packet before the attack event of the loader.
            MinecraftForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, InputEvent.InteractionKeyMappingTriggered.class, e -> {
                Minecraft mc = Minecraft.getInstance();
                if (!e.isAttack() || !(mc.hitResult instanceof EntityHitResult hit)) return;
                if (Modules.TIMING.refuses(mc.player, hit.getEntity())) {
                    e.setSwingHand(false);
                    e.setCanceled(true);
                } else Modules.CRITICALS.before(mc.player, hit.getEntity());
            });
            MinecraftForge.EVENT_BUS.addListener((MovementInputUpdateEvent e) -> Control.apply(e));
            MinecraftForge.EVENT_BUS.addListener((RenderLevelStageEvent e) -> {
                if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
                Hud.capture(e);
                Render.draw(e);
            });
            MinecraftForge.EVENT_BUS.addListener((RenderGuiEvent.Post e) -> Hud.draw(e.getGuiGraphics(), e.getPartialTick()));
            MinecraftForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent e) -> {
                if (e.phase != TickEvent.Phase.END) return;
                Minecraft mc = Minecraft.getInstance();
                while (MENU.consumeClick()) if (mc.player != null) mc.setScreen(new MenuScreen());
                // While a world is closing the player is still there, but nothing can be done with it any more.
                Modules.tick(mc.level == null || mc.gameMode == null ? null : mc.player);
            });
        }
    }
}
