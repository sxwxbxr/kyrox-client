package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.Ui.Area;
import com.sxwxbxr.kyrox.Ui.Type;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.modules.Procure;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Search for an item, see in plain sentences what will be done, start it. */
final class CraftPage {
    private final MenuScreen menu;

    CraftPage(MenuScreen menu) {
        this.menu = menu;
    }

    private static ItemStack stack(String id) {
        ResourceLocation at = ResourceLocation.tryParse(id);
        return at == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.get(at).getDefaultInstance();
    }

    void draw(Ui ui, int y, int bottom) {
        int pad = ui.px(20), w = (ui.width - 3 * pad) / 3, h = bottom - pad - y;
        choose(ui, pad, y, w, h);
        work(ui, 2 * pad + w, y, ui.width - 3 * pad - w, h);
    }

    private void choose(Ui ui, int x, int y, int w, int h) {
        Procure make = Modules.PROCURE;
        int pad = ui.px(16), row = ui.px(40), end = y + h;
        ui.box(x, y, w, h, Ui.BG, Ui.BORDER);
        menu.field(ui, new MenuScreen.Field("craft.search", () -> make.query().value, v -> make.query().value = v), "Search an item", x + pad, y + pad, w - 2 * pad, ui.px(36));
        y += ui.px(64);
        boolean searching = make.query().value.trim().length() > 1;
        if (searching) {
            y = items(ui, "hit.", make.hits(), x, y, w, row, end);
            if (make.hits().isEmpty()) {
                ui.text(Type.BODY, "Nothing found", x + pad, y, 0, row, 0, Ui.MUTED);
                y += row;
            }
        }
        if (y + ui.px(36) + row > end) return;
        ui.fill(x, y, w, ui.line(), Ui.BORDER);
        ui.text(Type.LABEL, "FAVORITES", x + pad, y + ui.px(25), Ui.MUTED);
        y += ui.px(36);
        if (make.favourites().isEmpty()) ui.paragraph(Type.BODY, "Choose an item and press «Add to favorites».", x + pad, y + ui.px(18), w - 2 * pad, 2, ui.px(18), Ui.MUTED);
        else items(ui, "favourite.", make.favourites(), x, y, w, row, end);
    }

    private int items(Ui ui, String kind, List<String> ids, int x, int y, int w, int row, int end) {
        int pad = ui.px(16), icon = ui.px(24);
        for (String id : ids) {
            if (y + row > end) break;
            boolean chosen = id.equals(Modules.PROCURE.wanted());
            float hover = menu.hover(ui, kind + id, x, y, w, row, () -> Modules.PROCURE.choose(id));
            ui.fill(x + ui.line(), y, w - 2 * ui.line(), row, Ui.fade(Ui.TEXT, chosen ? 0.08f : 0.05f * hover));
            if (chosen) ui.fill(x, y, ui.px(3), row, Area.ALLTAG.solid);
            ui.item(stack(id), x + pad, y + (row - icon) / 2, icon);
            ui.text(Type.BODY, ui.shorten(Type.BODY, stack(id).getHoverName().getString(), w - 2 * pad - icon - ui.px(12)), x + pad + icon + ui.px(12), y, 0, row, 0, chosen ? Ui.STRONG : Ui.TEXT);
            y += row;
        }
        return y;
    }

    private void work(Ui ui, int x, int y, int w, int h) {
        Procure make = Modules.PROCURE;
        int pad = ui.px(24), end = y + h, l = ui.line();
        ui.box(x, y, w, h, Ui.BG, Ui.BORDER);
        String id = make.wanted();
        menu.button(ui, "craft.advanced", "ADVANCED", x + w - pad - ui.px(104), y + pad, ui.px(104), ui.px(30), true, () -> menu.panel(Modules.PROCURE));
        if (id == null && !make.running()) {
            ui.text(Type.NAME, "Craft an item", x + pad, y + pad + ui.px(20), Ui.STRONG);
            ui.paragraph(Type.BODY, "Search for it on the left. Kyrox takes what is in your storage, crafts it and brings it to you.", x + pad, y + pad + ui.px(48), w - 2 * pad, 3, ui.px(18), Ui.MUTED);
            return;
        }
        int icon = ui.px(64), tx = x + pad;
        if (id != null) {
            ui.box(x + pad, y + pad, icon + ui.px(16), icon + ui.px(16), Ui.SUNKEN, Ui.BORDER);
            ui.item(stack(id), x + pad + ui.px(8), y + pad + ui.px(8), icon);
            tx += icon + ui.px(36);
        }
        String why = make.trouble(), twice = why == null ? make.twice() : null;
        boolean running = make.running(), ready = !running && !make.planning() && why == null;
        String name = running ? make.working() : stack(id).getHoverName().getString();
        ui.text(Type.NAME, ui.shorten(Type.NAME, name, w - (tx - x) - 2 * pad - ui.px(104)), tx, y + pad + ui.px(24), Ui.STRONG);
        List<String> lacking = make.lacking();
        String state = running ? "Working on it" : make.planning() ? "Looking for the best way" : why != null ? why : twice != null ? twice : lacking.isEmpty() ? "Everything is in your storage" : "Not in your storage: " + String.join(", ", lacking);
        ui.paragraph(Type.BODY, state, tx, y + pad + ui.px(50), w - (tx - x) - pad, 2, ui.px(18), why != null || twice != null ? Ui.BAD : running || lacking.isEmpty() && !make.planning() ? Ui.GOOD : Ui.MUTED);
        y += pad + icon + ui.px(36);

        if (!running) {
            Setting.Num n = make.amount();
            int size = ui.px(34), vw = ui.px(64);
            ui.text(Type.LABEL, "AMOUNT", x + pad, y, 0, size, 0, Ui.MUTED);
            int bx = x + pad + ui.px(84);
            int[] steps = {-1, 1, 16, 64};
            menu.button(ui, "amount.less", "-", bx, y, size, size, n.value > n.min, () -> n.value = Math.max(n.min, n.value - 1));
            ui.text(Type.BUTTON, String.valueOf(n.asInt()), bx + size, y, vw, size, 0.5, Ui.STRONG);
            bx += size + vw;
            for (int i = 1; i < steps.length; i++) {
                int by = steps[i], bw = i == 1 ? size : ui.px(50);
                // From 1 it goes to 16 and 64, not to 17 and 65.
                menu.button(ui, "amount." + by, i == 1 ? "+" : "+" + by, bx, y, bw, size, n.value < n.max, () -> n.value = Math.min(n.max, n.value == 1 && by > 1 ? by : n.value + by));
                bx += bw + ui.px(8);
            }
            y += size + ui.px(20);
        }

        int foot = ui.px(74);
        ui.fill(x, y, w, l, Ui.BORDER);
        ui.text(Type.LABEL, "WHAT KYROX WILL DO", x + pad, y + ui.px(27), Ui.MUTED);
        y += ui.px(40);
        List<Procure.Line> lines = make.lines();
        int row = ui.px(36), fit = Math.max(1, (end - foot - y) / row), now = 0;
        for (int i = 0; i < lines.size(); i++) if (make.now(lines.get(i))) now = i;
        // The current step stays in sight.
        int from = Math.max(0, Math.min(lines.size() - fit, now - 1));
        for (int i = from; i < Math.min(lines.size(), from + fit); i++, y += row) {
            boolean current = make.now(lines.get(i)), more = i == from + fit - 1 && i < lines.size() - 1;
            if (current) ui.fill(x + l, y, w - 2 * l, row, Ui.fade(Area.ALLTAG.solid, 0.18f));
            if (current) ui.fill(x, y, ui.px(3), row, Area.ALLTAG.solid);
            ui.text(Type.BUTTON, String.valueOf(i + 1), x + pad, y, 0, row, 0, current ? Area.ALLTAG.text : Ui.FAINT);
            String text = more ? "and " + (lines.size() - i) + " more steps" : lines.get(i).text();
            ui.text(Type.BODY, ui.shorten(Type.BODY, text, w - 2 * pad - ui.px(32)), x + pad + ui.px(32), y, 0, row, 0, current ? Ui.STRONG : running ? Ui.MUTED : Ui.TEXT);
        }

        int by = end - foot + ui.px(14), bh = ui.px(44), star = id == null ? 0 : ui.px(200), bw = w - 2 * pad - (star == 0 ? 0 : star + ui.px(12));
        main(ui, running ? "STOP" : make.again() ? "ORDER ANYWAY" : "START", x + pad, by, bw, bh, running || ready, running ? Ui.BAD : Area.ALLTAG.solid);
        if (star > 0) menu.button(ui, "craft.favourite", make.favourites().contains(id) ? "REMOVE FAVORITE" : "ADD TO FAVORITES", x + w - pad - star, by, star, bh, true, make::favoured);
    }

    private void main(Ui ui, String label, int x, int y, int w, int h, boolean usable, int color) {
        float a = usable ? menu.hover(ui, "craft.start", x, y, w, h, Modules.PROCURE::toggle) : 0;
        ui.fill(x, y, w, h, usable ? Ui.mix(color, Ui.STRONG, 0.12f * a) : Ui.SUNKEN);
        if (!usable) ui.border(x, y, w, h, Ui.BORDER);
        ui.text(Type.BUTTON, label, x, y, w, h, 0.5, usable ? Ui.STRONG : Ui.FAINT);
    }
}
