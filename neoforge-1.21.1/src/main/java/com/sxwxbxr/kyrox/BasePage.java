package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.Ui.Area;
import com.sxwxbxr.kyrox.Ui.Type;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.Zone;
import com.sxwxbxr.kyrox.modules.Survey;
import com.sxwxbxr.kyrox.modules.Survey.Kind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

/** The base from above with everything that Kyrox has found in it. The player only sets two corners. */
final class BasePage {
    static final Map<Kind, Integer> COLORS = new EnumMap<>(Map.of(Kind.NETWORK, 0xFFB69CFF, Kind.MACHINES, 0xFFFF9F4D, Kind.CHESTS, 0xFF5AA9FF, Kind.FIELD, 0xFF4FD67A, Kind.TABLE, 0xFFF2F1EE));
    private static final Map<Kind, String> LETTERS = Map.of(Kind.NETWORK, "G", Kind.MACHINES, "M", Kind.CHESTS, "C", Kind.FIELD, "F", Kind.TABLE, "T");

    private final MenuScreen menu;
    final Miniature mini = new Miniature();
    /** Of the miniature in the last frame. */
    private int left, top, wide, high;
    private int next;
    private Integer floor;
    private List<Miniature.Mark> marked;
    private List<Object> shown;

    BasePage(MenuScreen menu) {
        this.menu = menu;
    }

    boolean over(double x, double y) {
        return x >= left && x < left + wide && y >= top && y < top + high;
    }

    void draw(Ui ui, int y, int bottom, double mx, double my) {
        int pad = ui.px(20), w = (ui.width - 3 * pad) * 57 / 100;
        view(ui, pad, y, w, bottom - pad - y, mx, my);
        found(ui, 2 * pad + w, y, ui.width - 3 * pad - w, bottom - pad - y);
    }

    private void view(Ui ui, int x, int y, int w, int h, double mx, double my) {
        int pad = ui.px(16), head = ui.px(68), foot = ui.px(104);
        ui.box(x, y, w, h, Ui.BG, Ui.BORDER);
        String why = Modules.HOME.trouble();
        int color = why == null ? Ui.GOOD : Ui.BAD;
        ui.fill(x, y, ui.px(3), head, color);
        ui.text(Type.NAME, why == null ? "Ready" : "Not ready", x + pad, y + ui.px(31), color);
        ui.text(Type.BODY, ui.shorten(Type.BODY, why == null ? "Nothing inside your base is ever broken." : why, w - 2 * pad), x + pad, y + ui.px(52), why == null ? Ui.MUTED : Ui.TEXT);
        ui.fill(x, y + head, w, ui.line(), Ui.BORDER);

        Zone base = Modules.HOME.base();
        left = x + ui.line();
        top = y + head + ui.line();
        wide = w - 2 * ui.line();
        high = h - head - foot;
        if (base == null || Modules.HOME.vast()) {
            if (base == null) guide(ui, x + pad, top, w - 2 * pad);
            wide = 0;
        } else {
            mini.show(base, marks(), at(1), at(2), Modules.HOME.exit());
            mini.floor(floor);
            menu.zone("miniature", left, top, wide, high, () -> {});
            mini.draw(ui, left, top, wide, high, mx, my);
            String note = mini.building() ? "Building the picture" : mini.gaps() || Modules.HOME.survey.gaps() ? "Parts of your base are too far away to be seen" : "Drag to turn, right drag to move, wheel to zoom, double click to reset";
            ui.text(Type.SMALL, ui.shorten(Type.SMALL, note, w - 2 * pad), x + pad, top + high - ui.px(10), Ui.MUTED);
        }

        int row = y + h - foot, bw = ui.px(130), bh = ui.px(34), gap = ui.px(8);
        ui.fill(x, row, w, ui.line(), Ui.BORDER);
        row += ui.px(12);
        int bx = x + pad;
        for (int i = 1; i <= 2; i++, bx += bw + gap) corner(ui, "corner" + i, Modules.HOME.corner(i), (at(i) == null ? "SET CORNER " : "MOVE CORNER ") + i, bx, row, bw, bh);
        if (base == null) return;
        ui.text(Type.BODY, base.size().replace(" x ", " \u00d7 ") + " blocks", bx + gap, row, 0, bh, 0, Ui.MUTED);

        row += ui.px(44);
        stepper(ui, "floor", "FLOOR", floor == null ? "All" : String.valueOf(floor - base.y1()), x + pad, row, up -> {
            int now = floor == null ? base.y2() : floor;
            int to = now + (up ? 1 : -1);
            floor = to >= base.y2() ? null : Math.max(base.y1(), to);
        });
        int tx = x + w - pad - ui.px(36);
        menu.toggle(ui, "xray.view", tx, row + ui.px(5), mini.xray, true, Area.ALLTAG, () -> mini.xray = !mini.xray);
        ui.text(Type.LABEL, "X-RAY VIEW", tx - gap - ui.width(Type.LABEL, "X-RAY VIEW"), row, 0, ui.px(30), 0, Ui.MUTED);
    }

    private void stepper(Ui ui, String id, String label, String value, int x, int y, java.util.function.Consumer<Boolean> step) {
        int size = ui.px(30), vw = ui.px(44);
        ui.text(Type.LABEL, label, x, y, 0, size, 0, Ui.MUTED);
        x += ui.px(68);
        menu.button(ui, id + ".less", "-", x, y, size, size, true, () -> step.accept(false));
        ui.text(Type.BUTTON, value, x + size, y, vw, size, 0.5, Ui.STRONG);
        menu.button(ui, id + ".more", "+", x + size + vw, y, size, size, true, () -> step.accept(true));
    }

    private void guide(Ui ui, int x, int y, int w) {
        String[] lines = {"Stand at one corner of your base and press «Set corner 1».", "Walk to the opposite corner and press «Set corner 2».", "Kyrox finds your storage, machines, chests and fields by itself."};
        for (int i = 0; i < lines.length; i++) {
            int top = y + ui.px(34 + 44 * i);
            ui.border(x, top, ui.px(28), ui.px(28), Area.ALLTAG.solid);
            ui.text(Type.BUTTON, String.valueOf(i + 1), x, top, ui.px(28), ui.px(28), 0.5, Ui.STRONG);
            ui.paragraph(Type.BODY, lines[i], x + ui.px(42), top + ui.px(18), w - ui.px(42), 2, ui.px(18), Ui.TEXT);
        }
    }

    /** Sets the place where the player stands. */
    private void corner(Ui ui, String id, Setting.Spot s, String label, int x, int y, int w, int h) {
        menu.button(ui, id, label, x, y, w, h, true, () -> {
            var p = Minecraft.getInstance().player;
            if (p == null) return;
            s.value = p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ() + " " + p.level().dimension().location().getPath();
            Modules.save();
        });
    }

    private static BlockPos at(int corner) {
        Zone.Spot s = Zone.Spot.read(Modules.HOME.corner(corner).value);
        return s == null ? null : new BlockPos(s.x(), s.y(), s.z());
    }

    /** The same list until something changes, the miniature goes by that. */
    private List<Miniature.Mark> marks() {
        List<Object> now = new ArrayList<>(List.of(Modules.HOME.survey.all()));
        for (Kind k : COLORS.keySet()) now.add(Modules.HOME.uses(k));
        if (marked != null && shown.get(0) == now.get(0) && shown.subList(1, shown.size()).equals(now.subList(1, now.size()))) return marked;
        shown = now;
        List<Miniature.Mark> out = new ArrayList<>();
        for (Survey.Found f : Modules.HOME.survey.all()) if (f.kind() != Kind.LINK) out.add(new Miniature.Mark(f.at(), COLORS.get(f.kind()), f.block().getName().getString(), Modules.HOME.uses(f.kind()), f.kind() == Kind.FIELD));
        return marked = List.copyOf(out);
    }

    private void found(Ui ui, int x, int y, int w, int h) {
        int pad = ui.px(16), row = ui.px(58), l = ui.line();
        ui.box(x, y, w, h, Ui.BG, Ui.BORDER);
        ui.text(Type.LABEL, "FOUND IN YOUR BASE", x + pad, y + ui.px(25), Ui.MUTED);
        y += ui.px(38);
        List<Survey.Found> shut = Modules.HOME.survey.unreachable();
        for (Kind k : COLORS.keySet()) {
            List<Survey.Found> all = Modules.HOME.survey.all().stream().filter(f -> f.kind() == k).toList();
            long closed = shut.stream().filter(f -> f.kind() == k).count();
            ui.fill(x, y, w, l, Ui.BORDER);
            Setting.Bool use = Modules.HOME.use(k);
            float hover = all.isEmpty() ? 0 : menu.hover(ui, "found." + k, x, y, w - ui.px(64), row, () -> mini.lookAt(all.get(next++ % all.size()).at()));
            ui.fill(x, y + l, w, row - l, Ui.fade(Ui.TEXT, 0.05f * hover));
            int box = ui.px(28), by = y + (row - box) / 2;
            boolean on = use.value && !all.isEmpty();
            ui.box(x + pad, by, box, box, Ui.mix(Ui.BG, COLORS.get(k), on ? 0.28f : 0.06f), on ? COLORS.get(k) : Ui.BORDER_STRONG);
            ui.text(Type.BUTTON, LETTERS.get(k), x + pad, by, box, box, 0.5, on ? Ui.STRONG : Ui.FAINT);
            int tx = x + pad + box + ui.px(14), room = w - 2 * pad - box - ui.px(14 + 50);
            ui.text(Type.TITLE, k.label, tx, y + ui.px(25), on ? Ui.STRONG : Ui.MUTED);
            String detail = closed > 0 && use.value ? closed + " out of reach, open a door or clear the way" : detail(k, all);
            ui.text(Type.BODY, ui.shorten(Type.BODY, detail, room), tx, y + ui.px(44), closed > 0 && use.value ? Ui.BAD : Ui.MUTED);
            menu.toggle(ui, "use." + k, x + w - pad - ui.px(36), y + (row - ui.px(20)) / 2, use.value, true, Area.ALLTAG, () -> {
                use.value = !use.value;
                Modules.save();
            });
            y += row;
        }
        ui.fill(x, y, w, l, Ui.BORDER);
        Zone hunting = Zone.between(Modules.HOME.hunt(1).value, Modules.HOME.hunt(2).value);
        ui.text(Type.TITLE, "Hunting area", x + pad, y + ui.px(25), Ui.STRONG);
        int bw = ui.px(82), bh = ui.px(30), by = y + (row - bh) / 2, bx = x + w - pad - 2 * bw - ui.px(8);
        ui.text(Type.BODY, ui.shorten(Type.BODY, hunting == null ? "Optional, only for mob drops" : hunting.size().replace(" x ", " \u00d7 ") + " blocks, Kyrox waits at corner 1", bx - x - 2 * pad), x + pad, y + ui.px(44), Ui.MUTED);
        if (hunting == null) for (int i = 1; i <= 2; i++) corner(ui, "hunt" + i, Modules.HOME.hunt(i), (Modules.HOME.hunt(i).value.isEmpty() ? "CORNER " : "\u2713 CORNER ") + i, bx + (i - 1) * (bw + ui.px(8)), by, bw, bh);
        else menu.button(ui, "hunt.clear", "REMOVE", bx + bw + ui.px(8), by, bw, bh, true, () -> {
            Modules.HOME.hunt(1).value = Modules.HOME.hunt(2).value = "";
            Modules.save();
        });
        y += row;
        y = option(ui, x, y, w, "return", "Return home from mining", Modules.HOME.enabled.value, () -> Modules.toggle(Modules.HOME));
        y = option(ui, x, y, w, "outline", "Show base outline in the world", Modules.HOME.outline().value, () -> Modules.HOME.outline().value = !Modules.HOME.outline().value);
        ui.fill(x, y, w, l, Ui.BORDER);
        ui.text(Type.BODY, "Exit, height, food and storage search", x + pad, y, 0, ui.px(44), 0, Ui.TEXT);
        menu.button(ui, "base.advanced", "ADVANCED", x + w - pad - ui.px(104), y + ui.px(7), ui.px(104), ui.px(30), true, () -> menu.panel(Modules.HOME));
    }

    private int option(Ui ui, int x, int y, int w, String id, String label, boolean on, Runnable click) {
        int pad = ui.px(16), h = ui.px(44);
        ui.fill(x, y, w, ui.line(), Ui.BORDER);
        ui.text(Type.BODY, label, x + pad, y, 0, h, 0, Ui.TEXT);
        menu.toggle(ui, id, x + w - pad - ui.px(36), y + (h - ui.px(20)) / 2, on, true, Area.ALLTAG, click);
        return y + h;
    }

    private static String detail(Kind k, List<Survey.Found> all) {
        if (all.isEmpty()) return "None found";
        if (k != Kind.CHESTS) return Modules.HOME.survey.count(k);
        int shut = Modules.HOME.unopened().size();
        long shown = all.size() - Modules.HOME.survey.of(k).size();
        boolean network = Modules.HOME.uses(Kind.NETWORK) && !Modules.HOME.survey.of(Kind.NETWORK).isEmpty();
        return all.size() + " found" + (shut > 0 ? ", " + shut + " not opened yet" : "") + (Modules.HOME.uses(k) && shown > 0 ? ", " + shown + " already in Refined Storage" : network ? ", used after Refined Storage" : "");
    }
}
