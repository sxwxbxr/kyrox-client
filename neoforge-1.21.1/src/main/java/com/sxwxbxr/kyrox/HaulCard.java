package com.sxwxbxr.kyrox;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.sxwxbxr.kyrox.Ui.Type;
import com.sxwxbxr.kyrox.core.Haul;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.ClientHooks;
import org.joml.Matrix4f;

/** The picture of a phone message: what was gathered, drawn apart from the window. It holds no place and no name of a player or server. */
public final class HaulCard {
    private static final int WIDTH = 960, COLUMNS = 2, MOST = 16;

    private HaulCard() {}

    /** @param facts below the items, in their order @param note in small letters at the end, or empty @return a PNG, or null when this computer cannot draw it */
    public static byte[] draw(String title, int color, String time, List<Haul.Line> lines, Map<String, String> facts, String note) {
        Minecraft mc = Minecraft.getInstance();
        int shown = lines.size() > MOST ? MOST - 1 : lines.size(), cells = Math.min(MOST, lines.size());
        int rows = (cells + COLUMNS - 1) / COLUMNS, height = 2 * (84 + rows * 44 + 56 + 8 + (note.isEmpty() ? 0 : 22));
        TextureTarget target = null;
        boolean set = false;
        var stack = RenderSystem.getModelViewStack();
        try {
            target = new TextureTarget(WIDTH, height, true, Minecraft.ON_OSX);
            target.setClearColor(0, 0, 0, 1);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.backupProjectionMatrix();
            stack.pushMatrix();
            set = true;
            float far = ClientHooks.getGuiFarPlane();
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, WIDTH, height, 0, 1000, far), VertexSorting.ORTHOGRAPHIC_Z);
            stack.identity();
            stack.translate(0, 0, 10000 - far);
            RenderSystem.applyModelViewMatrix();
            Lighting.setupFor3DItems();
            GuiGraphics g = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            card(new Ui(g, WIDTH, height, 2), title, 0xFF000000 | color, time, lines, shown, cells, rows, facts, note);
            g.flush();
            try (NativeImage image = Screenshot.takeScreenshot(target)) {
                return image.asByteArray();
            }
        } catch (Exception | LinkageError e) {
            Kyrox.LOG.warn("No picture for the phone message", e);
            return null;
        } finally {
            if (set) {
                stack.popMatrix();
                RenderSystem.applyModelViewMatrix();
                RenderSystem.restoreProjectionMatrix();
            }
            if (target != null) target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }

    private static void card(Ui ui, String title, int color, String time, List<Haul.Line> lines, int shown, int cells, int rows, Map<String, String> facts, String note) {
        int w = ui.width, pad = ui.px(20), head = ui.px(84), row = ui.px(44), l = ui.line();
        ui.fill(0, 0, w, ui.height, Ui.BG);
        ui.fill(0, 0, ui.px(3), head, color);
        ui.text(Type.NAME, "Kyrox ", pad, ui.px(32), Ui.STRONG);
        ui.text(Type.NAME, "Client", pad + ui.width(Type.NAME, "Kyrox "), ui.px(32), Ui.Area.ALLTAG.text);
        ui.text(Type.TITLE, title, pad, ui.px(62), color);
        ui.text(Type.LABEL, "RUNNING TIME", 0, ui.px(14), w - pad, ui.px(20), 1, Ui.MUTED);
        ui.text(Type.TITLE, time, 0, ui.px(44), w - pad, ui.px(24), 1, Ui.TEXT);
        ui.fill(0, head - l, w, l, Ui.BORDER);
        int cell = w / COLUMNS;
        for (int i = 0; i < cells; i++) {
            int x = i % COLUMNS * cell, y = head + i / COLUMNS * row;
            if (i == shown) {
                ui.text(Type.BODY, "and " + (lines.size() - shown) + " more kinds", x + pad, y, 0, row, 0, Ui.MUTED);
                break;
            }
            Haul.Line line = lines.get(i);
            boolean rubble = line.id.isEmpty();
            ItemStack s = rubble ? new ItemStack(Items.COBBLESTONE) : CraftPage.stack(line.id);
            ui.item(s, x + pad, y + ui.px(6), ui.px(32));
            String n = String.format(java.util.Locale.ENGLISH, "%,d", line.count);
            int end = x + cell - pad, wide = ui.width(Type.TITLE, n), from = x + pad + ui.px(44);
            ui.text(Type.TITLE, n, end - wide, y, 0, row, 0, rubble ? Ui.MUTED : Ui.STRONG);
            ui.text(Type.BODY, ui.shorten(Type.BODY, rubble ? "Stone and dirt" : s.getItem().getDescription().getString(), end - wide - ui.px(10) - from), from, y, 0, row, 0, rubble ? Ui.MUTED : Ui.TEXT);
        }
        for (int i = 1; i < rows; i++) ui.fill(pad, head + i * row, w - 2 * pad, l, Ui.BORDER);
        int y = head + rows * row, x = pad;
        if (!note.isEmpty()) ui.text(Type.BODY, note, pad, y + ui.px(70), Ui.MUTED);
        ui.fill(0, y, w, l, Ui.BORDER);
        for (var f : facts.entrySet()) {
            ui.text(Type.LABEL, f.getKey().toUpperCase(java.util.Locale.ROOT), x, y + ui.px(24), Ui.MUTED);
            ui.text(Type.BODY, f.getValue(), x, y + ui.px(46), Ui.TEXT);
            x += (w - 2 * pad) / Math.max(1, facts.size());
        }
    }
}
