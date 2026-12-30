package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.Ui.Type;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GLAllocation;
import net.minecraft.entity.EntityLivingBase;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.glu.GLU;

/** Notices at the bottom right and the numbers of the current fight beside the target. */
final class Hud {
    private static final double IN = 0.22, HOLD = 3.5;
    private static final FloatBuffer MODEL = GLAllocation.createDirectFloatBuffer(16), PROJECTION = GLAllocation.createDirectFloatBuffer(16),
            POINT = GLAllocation.createDirectFloatBuffer(3);
    private static final IntBuffer VIEW = GLAllocation.createDirectIntBuffer(16);
    private static String notice;
    private static long since;
    /** Where the target of the fight was on the screen in the last frame, in pixels from the top left; null when not visible. */
    private static int[] target;

    private Hud() {}

    static void notice(String text) {
        notice = text;
        since = Minecraft.getSystemTime();
    }

    /** Stays as long as it is given again every tick. */
    static void hold(String text) {
        notice = text;
        since = Minecraft.getSystemTime() - (long) (IN * 1000);
    }

    /** While the world is drawn, because only then the matrices of the camera are set. */
    static void project(float partial) {
        target = null;
        EntityLivingBase t = Modules.AUTO_FIGHT.shownTarget();
        if (t == null) return;
        var view = Minecraft.getMinecraft().getRenderManager();
        MODEL.clear();
        PROJECTION.clear();
        VIEW.clear();
        POINT.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MODEL);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, PROJECTION);
        GL11.glGetInteger(GL11.GL_VIEWPORT, VIEW);
        float x = (float) (t.lastTickPosX + (t.posX - t.lastTickPosX) * partial - view.viewerPosX);
        float y = (float) (t.lastTickPosY + (t.posY - t.lastTickPosY) * partial - view.viewerPosY + t.height + 0.5);
        float z = (float) (t.lastTickPosZ + (t.posZ - t.lastTickPosZ) * partial - view.viewerPosZ);
        // A depth beyond 1 lies behind the camera.
        if (GLU.gluProject(x, y, z, MODEL, PROJECTION, VIEW, POINT) && POINT.get(2) < 1)
            target = new int[] {(int) POINT.get(0), Minecraft.getMinecraft().displayHeight - (int) POINT.get(1)};
    }

    static void draw() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.player == null || mc.gameSettings.hideGUI) return;
        if (notice == null && target == null) return;
        Ui ui = new Ui(0);
        if (target != null) fight(ui, target);
        if (!(mc.currentScreen instanceof MenuScreen)) notice(ui, ui.px(20));
        ui.end();
    }

    static void notice(Ui ui, int bottom) {
        if (notice == null) return;
        double t = (Minecraft.getSystemTime() - since) / 1000.0;
        if (t > HOLD + 2 * IN) {
            notice = null;
            return;
        }
        float a = Ui.calm ? 1 : (float) Math.max(0, Math.min(1, Math.min(t / IN, (HOLD + 2 * IN - t) / IN)));
        int w = Math.min(ui.width - ui.px(40), Math.max(ui.px(340), ui.width(Type.BODY, notice) + ui.px(36))), h = ui.px(52);
        int x = ui.width - w - ui.px(20), y = ui.height - bottom - h + ui.px(16 * (1 - a));
        ui.box(x, y, w, h, Ui.fade(Ui.SUNKEN, a), Ui.fade(Ui.BORDER_STRONG, a));
        ui.fill(x, y, ui.px(3), h, Ui.fade(Ui.ACCENT, a));
        ui.text(Type.LABEL, "HINWEIS", x + ui.px(18), y + ui.px(20), Ui.fade(Ui.MUTED, a));
        ui.text(Type.BODY, ui.shorten(Type.BODY, notice, w - ui.px(36)), x + ui.px(18), y + ui.px(39), Ui.fade(Ui.TEXT, a));
    }

    private static void fight(Ui ui, int[] at) {
        var o = Modules.AUTO_FIGHT.outlook();
        if (o.style() == null) return;
        String about = o.estimated() ? "~" : "";
        String numbers = "S " + about + o.hitsToKill() + "   T " + about + o.hitsToDie(), style = o.style().label.toUpperCase(java.util.Locale.GERMAN);
        String guess = o.estimated() ? "GESCHÄTZT" : "";
        int color = switch (o.style()) {
            case BOLD -> Ui.GOOD;
            case TIGHT -> Ui.WARN;
            case BAD -> Ui.BAD;
        };
        int gap = ui.px(14), h = ui.px(26);
        int a = ui.width(Type.BUTTON, numbers), b = ui.width(Type.LABEL, style), c = guess.isEmpty() ? 0 : ui.width(Type.LABEL, guess) + gap;
        int w = ui.px(3) + 3 * gap + a + b + c;
        int x = Math.max(0, Math.min(ui.width - w, at[0] - w / 2)), y = Math.max(0, Math.min(ui.height - h, at[1] - h));
        ui.box(x, y, w, h, Ui.fade(Ui.SUNKEN, 0.85f), Ui.BORDER_STRONG);
        ui.fill(x, y, ui.px(3), h, color);
        x += ui.px(3) + gap;
        ui.text(Type.BUTTON, numbers, x, y, a, h, 0, Ui.STRONG);
        ui.text(Type.LABEL, style, x + a + gap, y, b, h, 0, color);
        if (c > 0) ui.text(Type.LABEL, guess, x + a + b + 2 * gap, y, c, h, 0, Ui.FAINT);
    }
}
