package com.sxwxbxr.kyrox;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.resources.ResourceLocation;

/** Drawing in real pixels with the tokens of the design kit. One design point is {@link #u} pixels. */
final class Ui {
    static final int BG = 0xFF121316, SUNKEN = 0xFF060607, TEXT = 0xFFF2F1EE, STRONG = 0xFFFFFFFF, MUTED = 0x99F2F1EE, FAINT = 0x61F2F1EE,
            BORDER = 0x26F2F1EE, BORDER_STRONG = 0x66F2F1EE, ACCENT = 0xFF2D81FF, ON_ACCENT = 0xFF0B0B0C,
            GOOD = 0xFF3FD6B8, WARN = 0xFFFFC14D, BAD = 0xFFFF6259, SCRIM = 0xAA000000;

    /** Accent of an area: light for text, saturated for lines. */
    enum Area {
        SEHEN(0xFF7CC8FF, 0xFF3EA6E8), BEWEGEN(0xFF74AAFF, 0xFF4E7BFB), ANTI(0xFFFF7AB8, 0xFFE0368F),
        KAMPF(0xFF4FE8B6, 0xFF1FB98A), ALLTAG(0xFFB69CFF, 0xFF8A63F0), BARITONE(0xFF8FBFFF, 0xFF3D7FE6);

        final int text, solid;

        Area(int text, int solid) {
            this.text = text;
            this.solid = solid;
        }

        static Area of(Module.Category c) {
            return values()[c.ordinal()];
        }
    }

    enum Type { BODY, SMALL, TITLE, NAME, BIG, LABEL, BUTTON }

    private static final double[] SCALES = {3, 2, 1.5};
    private static final Map<String, Float> ANIMATIONS = new HashMap<>();
    static boolean calm;

    final GuiGraphics g;
    final Font font = Minecraft.getInstance().font;
    final int width, height;
    final double u;
    private final float seconds;

    /** Switches the graphics to pixel coordinates; {@link #end} switches back. */
    Ui(GuiGraphics g, float seconds) {
        this.g = g;
        this.seconds = seconds;
        var window = Minecraft.getInstance().getWindow();
        width = window.getWidth();
        height = window.getHeight();
        int gui = (int) window.getGuiScale();
        u = scale(width, height, gui);
        g.pose().pushPose();
        g.pose().scale(1f / gui, 1f / gui, 1);
    }

    /** Follows Minecraft's GUI scale (4 is large) as long as the window has room for the layout. */
    static double scale(int width, int height, int guiScale) {
        for (double s : SCALES) if (s <= guiScale / 2.0 && width / s >= 1120 && height / s >= 640) return s;
        return 1;
    }

    void end() {
        g.pose().popPose();
    }

    int px(double points) {
        return (int) Math.round(points * u);
    }

    int line() {
        return Math.max(1, (int) u);
    }

    void fill(int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0) g.fill(x, y, x + w, y + h, color);
    }

    void border(int x, int y, int w, int h, int color) {
        int l = line();
        fill(x, y, w, l, color);
        fill(x, y + h - l, w, l, color);
        fill(x, y + l, l, h - 2 * l, color);
        fill(x + w - l, y + l, l, h - 2 * l, color);
    }

    /**
     * Area with frame, drawn without overlap: Minecraft sorts layers by rounded GUI coordinates
     * and would put a one pixel line at the edge below the area.
     */
    void box(int x, int y, int w, int h, int area, int frame) {
        int l = line();
        fill(x + l, y + l, w - 2 * l, h - 2 * l, area);
        float a = (frame >>> 24) / 255f;
        border(x, y, w, h, area & 0xFF000000 | mix(area, frame, a) & 0xFFFFFF);
    }

    void item(net.minecraft.world.item.ItemStack s, int x, int y, int size) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size / 16f, size / 16f, 1);
        g.renderItem(s, 0, 0);
        g.renderItemDecorations(font, s, 0, 0);
        g.pose().popPose();
    }

    private Component styled(Type type, String text) {
        var id = new ResourceLocation("kyrox", type.name().toLowerCase(java.util.Locale.ROOT) + "_" + (int) (u * 10));
        return Component.literal(text).withStyle(Style.EMPTY.withFont(id));
    }

    int width(Type type, String text) {
        // Not Font.width: Emojiful replaces it and forgets the typeface.
        int w = net.minecraft.util.Mth.ceil(font.getSplitter().stringWidth(styled(type, text)));
        // The last letter carries its spacing too.
        return type == Type.LABEL || type == Type.BUTTON ? Math.max(0, w - px(1.8)) : w;
    }

    /** @param baseline this version draws a font with its baseline its ascent minus three units below y */
    void text(Type type, String text, int x, int baseline, int color) {
        if (color >>> 24 <= 3) return;
        // Mindful Darkness brightens dark text on every screen, so that is drawn white and darkened afterwards.
        boolean dark = (color & 0xFFFFFF) == (ON_ACCENT & 0xFFFFFF);
        if (dark) g.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, 1);
        g.drawString(font, styled(type, text), x, baseline + 3 - (int) Math.round(ascent(type) * u), dark ? color | 0xFFFFFF : color, false);
        if (dark) g.setColor(1, 1, 1, 1);
    }

    /** Text in the vertical middle of a box. @param align 0 left, 0.5 centre, 1 right */
    void text(Type type, String text, int x, int y, int w, int h, double align, int color) {
        text(type, text, x + (int) Math.round((w - width(type, text)) * align), y + h / 2 + px(capHeight(type) / 2), color);
    }

    private static double capHeight(Type t) {
        return switch (t) {
            case BODY -> 9.8;
            case SMALL -> 9.1;
            case TITLE -> 12.4;
            case NAME -> 15.8;
            case BIG -> 27.5;
            case LABEL, BUTTON -> 7.8;
        };
    }

    /** Ascent of the font cut at one pixel per point: em size of the kit times ascender per em. */
    private static double ascent(Type t) {
        return switch (t) {
            case BODY -> 13.5 * 1984 / 2048;
            case SMALL -> 12.5 * 1984 / 2048;
            case TITLE -> 17 * 1984 / 2048;
            case NAME -> 23 * 0.878;
            case BIG -> 40 * 0.878;
            case LABEL, BUTTON -> 11 * 1.005;
        };
    }

    /** Clips to a rectangle given in pixels; the clip of GuiGraphics counts in GUI units. */
    void clip(int x, int y, int w, int h) {
        g.flush();
        RenderSystem.enableScissor(x, height - y - h, Math.max(0, w), Math.max(0, h));
    }

    void unclip() {
        g.flush();
        RenderSystem.disableScissor();
    }

    String shorten(Type type, String text, int w) {
        if (width(type, text) <= w) return text;
        String s = text;
        while (!s.isEmpty() && width(type, s + "…") > w) s = s.substring(0, s.length() - 1);
        return s.stripTrailing() + "…";
    }

    /** Wrapped text, at most this many lines. @return height used */
    int paragraph(Type type, String text, int x, int baseline, int w, int lines, int lineHeight, int color) {
        String rest = text;
        for (int i = 0; i < lines && !rest.isEmpty(); i++) {
            int cut = rest.length();
            if (i == lines - 1) {
                rest = shorten(type, rest, w);
                cut = rest.length();
            } else {
                while (width(type, rest.substring(0, cut)) > w && rest.lastIndexOf(' ', cut - 1) > 0) cut = rest.lastIndexOf(' ', cut - 1);
            }
            text(type, rest.substring(0, cut), x, baseline + i * lineHeight, color);
            rest = rest.substring(cut).stripLeading();
            if (rest.isEmpty()) return (i + 1) * lineHeight;
        }
        return lines * lineHeight;
    }

    /** Linear 0 to 1 that follows a state. */
    float animate(String id, boolean on, double duration) {
        float now = ANIMATIONS.getOrDefault(id, 0f), goal = on ? 1 : 0;
        float step = calm ? 1 : (float) (seconds / duration);
        now = now < goal ? Math.min(goal, now + step) : Math.max(goal, now - step);
        if (now == 0) ANIMATIONS.remove(id);
        else ANIMATIONS.put(id, now);
        return now;
    }

    /** Part of a transition that this frame covers. */
    double animateStep(double duration) {
        return seconds / duration;
    }

    static void restart(String id) {
        ANIMATIONS.remove(id);
    }

    static int mix(int a, int b, float t) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int x = a >>> shift & 255, y = b >>> shift & 255;
            out |= Math.round(x + (y - x) * t) << shift;
        }
        return out;
    }

    static int fade(int color, float alpha) {
        return color & 0xFFFFFF | Math.round((color >>> 24) * alpha) << 24;
    }
}
