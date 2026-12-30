package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.Ui.Type;
import net.minecraft.client.Minecraft;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

/** Notices at the bottom right and the numbers of the current fight beside the target. */
final class Hud {
    private static final double IN = 0.22, HOLD = 3.5;
    private static String notice;
    private static long since;
    /** World to screen of the last frame. */
    private static final Matrix4f VIEW = new Matrix4f();
    private static Vec3 camera = Vec3.ZERO;

    private Hud() {}

    static void notice(String text) {
        notice = text;
        since = Util.getMillis();
    }

    /** Stays as long as it is given again every tick. */
    static void hold(String text) {
        notice = text;
        since = Util.getMillis() - (long) (IN * 1000);
    }

    static void capture(RenderLevelStageEvent e) {
        VIEW.set(e.getProjectionMatrix()).mul(e.getPoseStack().last().pose());
        camera = e.getCamera().getPosition();
    }

    static void draw(GuiGraphics g, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        LivingEntity target = Modules.AUTO_FIGHT.shownTarget();
        if (notice == null && target == null) return;
        Ui ui = new Ui(g, 0);
        if (target != null) fight(ui, mc, target, partial);
        if (mc.screen == null || !(mc.screen instanceof MenuScreen)) notice(ui, ui.px(20));
        ui.end();
    }

    static void notice(Ui ui, int bottom) {
        if (notice == null) return;
        double t = (Util.getMillis() - since) / 1000.0;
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

    private static void fight(Ui ui, Minecraft mc, LivingEntity target, float partial) {
        Vec3 at = target.getPosition(partial).add(0, target.getBbHeight() + 0.5, 0);
        Vec3 from = at.subtract(camera);
        Vector4f screen = VIEW.transform(new Vector4f((float) from.x, (float) from.y, (float) from.z, 1));
        // Behind the camera.
        if (screen.w <= 0) return;
        screen.div(screen.w);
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
        int x = (int) ((screen.x + 1) / 2 * ui.width) - w / 2, y = (int) ((1 - screen.y) / 2 * ui.height) - h;
        x = Math.max(0, Math.min(ui.width - w, x));
        y = Math.max(0, Math.min(ui.height - h, y));
        ui.box(x, y, w, h, Ui.fade(Ui.SUNKEN, 0.85f), Ui.BORDER_STRONG);
        ui.fill(x, y, ui.px(3), h, color);
        x += ui.px(3) + gap;
        ui.text(Type.BUTTON, numbers, x, y, a, h, 0, Ui.STRONG);
        ui.text(Type.LABEL, style, x + a + gap, y, b, h, 0, color);
        if (c > 0) ui.text(Type.LABEL, guess, x + a + b + 2 * gap, y, c, h, 0, Ui.FAINT);
    }
}
