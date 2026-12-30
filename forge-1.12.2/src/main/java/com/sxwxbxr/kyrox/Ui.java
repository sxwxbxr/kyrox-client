package com.sxwxbxr.kyrox;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.lwjgl.opengl.GL11;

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

    final int width, height;
    final double u;
    private final float seconds;

    /** Switches the graphics to pixel coordinates; {@link #end} switches back. */
    Ui(float seconds) {
        this.seconds = seconds;
        Minecraft mc = Minecraft.getMinecraft();
        int factor = new ScaledResolution(mc).getScaleFactor();
        width = mc.displayWidth;
        height = mc.displayHeight;
        u = scale(width, height, factor);
        GlStateManager.pushMatrix();
        GlStateManager.scale(1f / factor, 1f / factor, 1);
    }

    /** Follows Minecraft's GUI scale (4 is large) as long as the window has room for the layout. */
    static double scale(int width, int height, int guiScale) {
        for (double s : SCALES) if (s <= guiScale / 2.0 && width / s >= 1120 && height / s >= 640) return s;
        return 1;
    }

    void end() {
        GlStateManager.popMatrix();
    }

    /** Only draws inside this rectangle until {@link #unclip}. */
    void clip(int x, int y, int w, int h) {
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(x, height - y - h, w, h);
    }

    void unclip() {
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    int px(double points) {
        return (int) Math.round(points * u);
    }

    int line() {
        return Math.max(1, (int) u);
    }

    void fill(int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0) Gui.drawRect(x, y, x + w, y + h, color);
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
    void item(net.minecraft.item.ItemStack s, int x, int y, int size) {
        Minecraft mc = Minecraft.getMinecraft();
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0);
        GlStateManager.scale(size / 16f, size / 16f, 1);
        net.minecraft.client.renderer.RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemAndEffectIntoGUI(s, 0, 0);
        mc.getRenderItem().renderItemOverlays(mc.fontRenderer, s, 0, 0);
        net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting();
        GlStateManager.popMatrix();
    }

    void box(int x, int y, int w, int h, int area, int frame) {
        int l = line();
        fill(x + l, y + l, w - 2 * l, h - 2 * l, area);
        float a = (frame >>> 24) / 255f;
        border(x, y, w, h, area & 0xFF000000 | mix(area, frame, a) & 0xFFFFFF);
    }

    /** A line of text, rendered once by Java because 1.12 has no vector fonts. */
    private static final class Line {
        final DynamicTexture texture;
        final int w, h, ascent;

        Line(Type type, double u, String text) {
            Font font = font(type, u);
            FontMetrics m = metrics(type, u);
            int advance = m.stringWidth(text);
            ascent = m.getAscent();
            w = Math.max(1, advance + 4);
            h = Math.max(1, m.getAscent() + m.getDescent() + 2);
            BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = graphics(image);
            g.setFont(font);
            g.drawString(text, 1, ascent);
            g.dispose();
            texture = new DynamicTexture(image);
        }
    }

    private static Graphics2D graphics(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g;
    }

    /** Measured with the hints of the drawing, otherwise the last letters are cut off. */
    private static FontMetrics metrics(Type type, double u) {
        return METRICS.computeIfAbsent(type.name() + u, key -> graphics(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)).getFontMetrics(font(type, u)));
    }

    private static final Map<String, FontMetrics> METRICS = new HashMap<>();
    private static final Map<String, Font> FONTS = new HashMap<>();
    private static final Map<String, Line> LINES = new LinkedHashMap<String, Line>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Line> eldest) {
            if (size() <= 600) return false;
            eldest.getValue().texture.deleteGlTexture();
            return true;
        }
    };

    private static Font font(Type type, double u) {
        return FONTS.computeIfAbsent(type.name() + u, key -> {
            String file = switch (type) {
                case BODY, SMALL -> "inter";
                case TITLE -> "inter_semibold";
                case NAME, BIG -> "archivo";
                case LABEL -> "geist_mono";
                case BUTTON -> "geist_mono_bold";
            };
            float points = switch (type) {
                case BODY -> 13.5f;
                case SMALL -> 12.5f;
                case TITLE -> 17;
                case NAME -> 23;
                case BIG -> 40;
                case LABEL, BUTTON -> 11;
            };
            try (InputStream in = Ui.class.getResourceAsStream("/assets/kyrox/font/" + file + ".ttf")) {
                return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont((float) (points * u));
            } catch (java.awt.FontFormatException | IOException e) {
                throw new IllegalStateException(file, e);
            }
        });
    }

    private Line line(Type type, String text) {
        return LINES.computeIfAbsent(type.name() + u + '|' + text, key -> new Line(type, u, text));
    }

    int width(Type type, String text) {
        int w = metrics(type, u).stringWidth(text);
        // The last letter carries its spacing too.
        return type == Type.LABEL || type == Type.BUTTON ? Math.max(0, w - px(1.8)) : w;
    }

    void text(Type type, String text, int x, int baseline, int color) {
        if (color >>> 24 <= 3 || text.isEmpty()) return;
        Line line = line(type, text);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO);
        GlStateManager.color((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f);
        GlStateManager.bindTexture(line.texture.getGlTextureId());
        Gui.drawModalRectWithCustomSizedTexture(x - 1, baseline - line.ascent, 0, 0, line.w, line.h, line.w, line.h);
        GlStateManager.color(1, 1, 1, 1);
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
