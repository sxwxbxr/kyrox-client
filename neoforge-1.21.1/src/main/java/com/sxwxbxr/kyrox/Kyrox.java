package com.sxwxbxr.kyrox;

import com.mojang.logging.LogUtils;
import com.sxwxbxr.kyrox.modules.Render;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

@Mod(value = "kyrox", dist = Dist.CLIENT)
public final class Kyrox {
    public static final Logger LOG = LogUtils.getLogger();
    static final KeyMapping MENU = new KeyMapping("key.kyrox.menu", GLFW.GLFW_KEY_INSERT, Modules.KEYS);

    public Kyrox(IEventBus modBus) {
        Modules.load();
        Recipes.listen();
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> {
            e.register(MENU);
            for (Module m : Modules.ALL) e.register(m.key);
        });
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, e -> {
            if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
            Hud.capture(e);
            Render.draw(e);
        });
        // Own mouse hits; gameMode.attack sends its packet before the attack event of the loader.
        NeoForge.EVENT_BUS.addListener(InputEvent.InteractionKeyMappingTriggered.class, e -> {
            Minecraft mc = Minecraft.getInstance();
            if (!e.isAttack() || !(mc.hitResult instanceof EntityHitResult hit)) return;
            if (Modules.TIMING.refuses(mc.player, hit.getEntity())) {
                e.setSwingHand(false);
                e.setCanceled(true);
            } else Modules.CRITICALS.before(mc.player, hit.getEntity());
        });
        // Before the first hit at every new block, from the player or from Baritone.
        NeoForge.EVENT_BUS.addListener(PlayerInteractEvent.LeftClickBlock.class, e -> {
            if (e.getEntity() instanceof LocalPlayer p) Modules.AUTO_TOOL.before(p, e.getPos());
        });
        // Over an item in the recipe view of JEI.
        NeoForge.EVENT_BUS.addListener(ScreenEvent.KeyPressed.Pre.class, e -> {
            if (!(e.getScreen() instanceof MenuScreen) && Modules.PROCURE.key.matches(e.getKeyCode(), e.getScanCode()) && Modules.PROCURE.point()) e.setCanceled(true);
        });
        // Another program in front opens the pause menu by itself; work that goes on alone does not want it.
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Opening.class, e -> {
            if (e.getNewScreen() instanceof net.minecraft.client.gui.screens.PauseScreen && !Minecraft.getInstance().isWindowActive()
                    && (Modules.AFK_MINING.enabled.value || Modules.PROCURE.running())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(MovementInputUpdateEvent.class, Control::apply);
        NeoForge.EVENT_BUS.addListener(RenderGuiEvent.Post.class, e -> Hud.draw(e.getGuiGraphics(), e.getPartialTick().getGameTimeDeltaPartialTick(true)));
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, e -> {
            Minecraft mc = Minecraft.getInstance();
            while (MENU.consumeClick()) if (mc.player != null) mc.setScreen(new MenuScreen());
            if (mc.level != null && mc.player != null) BaritoneLink.warmUp();
            Modules.tick(mc.level == null ? null : mc.player);
        });
    }
}
