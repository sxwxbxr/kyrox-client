package com.sxwxbxr.hausclient;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

/** Tabs per category, one row per module: switch, key, settings. */
final class MenuScreen extends Screen {
    private final Module.Category category;
    private Module waitingForKey;

    MenuScreen(Module.Category category) {
        super(Component.literal("Hausclient"));
        this.category = category;
    }

    @Override protected void init() {
        boolean ok = Modules.allowed();
        var tabs = Module.Category.values();
        int tab = Math.min(80, (width - 8) / tabs.length), left = (width - tab * tabs.length) / 2;
        for (var c : tabs) {
            Button b = addRenderableWidget(Button.builder(Component.literal(c.label), x -> minecraft.setScreen(new MenuScreen(c)))
                    .bounds(left + c.ordinal() * tab, 18, tab - 2, 18).build());
            b.active = c != category;
        }
        int column = Math.min(210, (width - 12) / 2), i = 0, perColumn = Math.max(1, (height - 74) / 20);
        for (Module m : Modules.ALL) {
            if (m.category != category) continue;
            int x = width / 2 + (i / perColumn == 0 ? -column - 2 : 2), y = 42 + i % perColumn * 20;
            i++;
            Button toggle = addRenderableWidget(Button.builder(label(m), b -> {
                if (m.action) {
                    onClose();
                    m.run(minecraft.player);
                } else {
                    m.enabled.value = !m.enabled.value;
                    b.setMessage(label(m));
                }
            }).bounds(x, y, column - 74, 18).build());
            toggle.active = ok;
            addRenderableWidget(Button.builder(m == waitingForKey ? Component.literal("> ? <") : m.key.getTranslatedKeyMessage(), b -> {
                waitingForKey = m;
                rebuildWidgets();
            }).bounds(x + column - 72, y, 50, 18).build());
            Button more = addRenderableWidget(Button.builder(Component.literal("..."), b -> minecraft.setScreen(new SettingsScreen(this, m)))
                    .bounds(x + column - 20, y, 18, 18).build());
            more.active = !m.settings.isEmpty();
        }
    }

    private static Component label(Module m) {
        return Component.literal(m.action ? m.name : m.name + (m.enabled.value ? ": AN" : ": aus"));
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (waitingForKey == null) return super.keyPressed(event);
        waitingForKey.key.setKey(event.key() == InputConstants.KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(event));
        KeyMapping.resetMapping();
        minecraft.options.save();
        waitingForKey = null;
        rebuildWidgets();
        return true;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractRenderState(g, mouseX, mouseY, a);
        g.centeredText(font, title, width / 2, 5, 0xFFFFFFFF);
        String line = Modules.allowed() ? "Taste: anklicken und drücken, Esc löscht sie" : "Auf diesem Server gesperrt";
        if (category == Module.Category.KAMPF) g.centeredText(font, Modules.AUTO_FIGHT.status(), width / 2, height - 26, 0xFFFFFF55);
        g.centeredText(font, line, width / 2, height - 14, Modules.allowed() ? 0xFFAAAAAA : 0xFFFF5555);
    }

    @Override public void removed() {
        Modules.save();
    }

    @Override public boolean isPauseScreen() {
        return false;
    }
}
