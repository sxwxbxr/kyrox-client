package com.sxwxbxr.hausclient;

import com.mojang.logging.LogUtils;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

@Mod(value = "hausclient", dist = Dist.CLIENT)
public final class Hausclient {
    public static final Logger LOG = LogUtils.getLogger();
    static final KeyMapping MENU = new KeyMapping("key.hausclient.menu", GLFW.GLFW_KEY_INSERT, Modules.KEYS);

    public Hausclient(IEventBus modBus) {
        Modules.load();
        modBus.addListener(RegisterKeyMappingsEvent.class, e -> {
            e.registerCategory(Modules.KEYS);
            e.register(MENU);
            for (Module m : Modules.ALL) e.register(m.key);
        });
        // Own mouse hits; gameMode.attack sends its packet before the attack event of the loader.
        NeoForge.EVENT_BUS.addListener(InputEvent.InteractionKeyMappingTriggered.class, e -> {
            Minecraft mc = Minecraft.getInstance();
            if (e.isAttack() && mc.hitResult instanceof EntityHitResult hit) Modules.CRITICALS.before(mc.player, hit.getEntity());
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
