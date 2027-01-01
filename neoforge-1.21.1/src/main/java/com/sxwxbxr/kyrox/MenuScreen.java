package com.sxwxbxr.kyrox;

import com.mojang.blaze3d.platform.InputConstants;
import com.sxwxbxr.kyrox.Ui.Area;
import com.sxwxbxr.kyrox.Ui.Type;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.Advanced;
import com.sxwxbxr.kyrox.core.Find;
import com.sxwxbxr.kyrox.core.Notes;
import com.sxwxbxr.kyrox.core.ToolChoice;
import com.sxwxbxr.kyrox.modules.Items;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import com.mojang.math.Axis;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

/** The whole menu. Every frame draws the widgets and records where they are, input then looks into that list. */
public final class MenuScreen extends Screen {
    /** @param top and bottom of the visible part @param drag 0 to 1 along the width, for sliders @param step keyboard steps of a slider */
    private record Zone(String id, int x, int y, int w, int h, int top, int bottom, Runnable click, DoubleConsumer drag, Consumer<Integer> step) {
        boolean at(double mx, double my) {
            return mx >= x && mx < x + w && my >= Math.max(y, top) && my < Math.min(y + h, bottom);
        }
    }

    record Field(String id, Supplier<String> get, Consumer<String> set, boolean secret) {
        Field(String id, Supplier<String> get, Consumer<String> set) {
            this(id, get, set, false);
        }
    }

    /** The pages that are more than cards with functions. */
    enum Page { BASE, CRAFT }

    /** A tab: a page or the functions of an area. */
    private record Tab(Page page, Module.Category category) {
        String label() {
            return page == Page.BASE ? "Base" : page == Page.CRAFT ? "Craft" : category.label;
        }
    }

    private static final List<Tab> TABS = java.util.stream.Stream.concat(java.util.Arrays.stream(Page.values()).map(p -> new Tab(p, Module.Category.ALLTAG)),
            java.util.stream.Stream.of(Module.Category.BARITONE, Module.Category.KAMPF, Module.Category.SEHEN, Module.Category.BEWEGEN, Module.Category.ALLTAG, Module.Category.ANTI).map(c -> new Tab(null, c))).toList();

    private static Module.Category category = Module.Category.ALLTAG;
    private static Page page = Page.BASE;
    private final BasePage base = new BasePage(this);
    private final CraftPage craft = new CraftPage(this);
    /** The miniature is held with this button, or -1; and when it was clicked last. */
    private int held = -1;
    private long clicked;

    private final List<Zone> zones = new ArrayList<>();
    private String search = "", query = "";
    private Module open;
    private Setting.Ids picking;
    private Setting.Tool choosing;
    /** Whether «Advanced» is unfolded in the open panel. */
    private boolean advanced;
    /** The setting of the open panel that the search was about, or null. */
    private Setting<?> found;
    private Module waitingForKey;
    private Field editing;
    private String focus;
    /** Version whose notes are shown, or -1. */
    private int version = -1;
    private double listScroll;
    private int listScrollMax, listRight;
    private Zone dragging;
    private double scroll, panelScroll;
    private int scrollMax, panelScrollMax, clipTop, clipBottom;
    private long lastFrame = Util.getMillis();
    private double mx, my;
    private boolean covered;

    MenuScreen() {
        super(Component.literal("Kyrox Client"));
    }

    // ---- Drawing ----

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float a) {
        long now = Util.getMillis();
        Ui ui = new Ui(g, (now - lastFrame) / 1000f);
        lastFrame = now;
        mx = minecraft.mouseHandler.xpos() * ui.width / Math.max(1, minecraft.getWindow().getScreenWidth());
        my = minecraft.mouseHandler.ypos() * ui.height / Math.max(1, minecraft.getWindow().getScreenHeight());
        zones.clear();
        clipTop = 0;
        clipBottom = ui.height;
        covered = open != null || version >= 0;

        ui.fill(0, 0, ui.width, ui.height, Ui.fade(Ui.BG, 0.94f));
        int bar = ui.px(48), status = ui.px(33), tools = bar + ui.px(20), top = tools + ui.px(34 + 24);
        if (page == null || !search.isBlank()) cards(ui, top, ui.height - status);
        ui.fill(0, 0, ui.width, top - ui.px(12), Ui.BG);
        titleBar(ui, bar);
        toolbar(ui, tools);
        statusBar(ui, ui.height - status, status);
        if (search.isBlank() && page == Page.BASE) safely(ui, top, () -> base.draw(ui, top, ui.height - status, mx, my));
        if (search.isBlank() && page == Page.CRAFT) safely(ui, top, () -> craft.draw(ui, top, ui.height - status));
        if (open != null) {
            zones.clear();
            covered = false;
            panel(ui);
        } else if (version >= 0) {
            zones.clear();
            covered = false;
            notes(ui);
        }
        Hud.notice(ui, status + ui.px(12));
        ui.end();
    }

    /** A page that fails must not end the game. */
    private void safely(Ui ui, int top, Runnable page) {
        try {
            page.run();
        } catch (RuntimeException | LinkageError e) {
            if (!failed) Kyrox.LOG.error("The page cannot be shown", e);
            failed = true;
            ui.text(Type.BODY, "This page cannot be shown right now, see log", ui.px(20), top + ui.px(20), Ui.BAD);
        }
    }

    private boolean failed;

    private void titleBar(Ui ui, int h) {
        int pad = ui.px(20), l = ui.line();
        ui.text(Type.NAME, "Kyrox ", pad, 0, 0, h, 0, Ui.STRONG);
        ui.text(Type.NAME, "Client", pad + ui.width(Type.NAME, "Kyrox "), 0, 0, h, 0, Area.of(category).text);
        int x = pad * 2 + ui.width(Type.NAME, "Kyrox Client");
        ui.fill(x, 0, l, h, Ui.BORDER);
        long on = Modules.ALL.stream().filter(m -> !m.action && m.enabled.value).count();
        ui.text(Type.LABEL, on == 0 ? "NOTHING TURNED ON" : on + " TURNED ON", x + pad, 0, 0, h, 0, Ui.MUTED);
        ui.fill(0, h - l, ui.width, l, Ui.BORDER);
        int w = ui.px(48);
        float hover = hover(ui, "close", ui.width - w, 0, w, h - l, this::onClose);
        ui.fill(ui.width - w, 0, w, h - l, Ui.fade(0xFFC42B1C, hover));
        cross(ui, ui.width - w / 2, h / 2, Ui.mix(Ui.MUTED, Ui.STRONG, hover));
    }

    private void toolbar(Ui ui, int y) {
        int h = ui.px(34), x = ui.px(20), pad = ui.px(12);
        int[] widths = new int[TABS.size()];
        int total = 0, before = 0, here = TABS.indexOf(new Tab(page, category));
        for (int i = 0; i < widths.length; i++) total += widths[i] = ui.width(Type.LABEL, TABS.get(i).label().toUpperCase(Locale.ROOT)) + 2 * pad;
        for (int i = 0; i < here; i++) before += widths[i];
        ui.border(x, y, total, h, Ui.BORDER);
        // The white block slides from tab to tab.
        slide = Ui.calm || slide < 0 ? before : approach(slide, before, total * ui.animateStep(0.18));
        slideWidth = Ui.calm || slideWidth < 0 ? widths[here] : approach(slideWidth, widths[here], total * ui.animateStep(0.18));
        ui.fill(x + (int) slide, y, (int) slideWidth, h, Ui.STRONG);
        for (int i = 0; i < widths.length; i++) {
            Tab t = TABS.get(i);
            int w = widths[i];
            float hover = hover(ui, "tab." + (t.page == null ? t.category : t.page), x, y, w, h, () -> {
                category = t.category;
                page = t.page;
                search = "";
                scroll = 0;
            });
            int color = i == here ? Ui.ON_ACCENT : Ui.mix(Ui.MUTED, Ui.TEXT, hover);
            ui.text(Type.LABEL, t.label().toUpperCase(Locale.ROOT), x + pad, y, w, h, 0, color);
            x += w;
        }
        int sw = Math.min(ui.px(200), ui.width - x - ui.px(28));
        if (sw > ui.px(80)) field(ui, new Field("search", () -> search, v -> {
            search = v;
            scroll = 0;
        }), "Search", ui.width - ui.px(20) - sw, y, sw, h);
    }

    private double slide = -1, slideWidth = -1;

    private static double approach(double now, double goal, double step) {
        return now < goal ? Math.min(goal, now + step) : Math.max(goal, now - step);
    }

    private void cards(Ui ui, int top, int bottom) {
        // The search looks through all areas.
        List<Module> shown = Modules.ALL.stream().filter(m -> search.isBlank() ? m.category == category && !paged(m) : Find.matches(search, about(m)) || hit(m) != null).toList();
        int pad = ui.px(20), room = ui.width - 2 * pad, columns = Math.max(1, room / ui.px(320)), h = ui.px(150), l = ui.line();
        clipTop = top;
        clipBottom = bottom;
        int rows = (shown.size() + columns - 1) / columns;
        scrollMax = Math.max(0, rows * h + pad - (bottom - top));
        scroll = Mth.clamp(scroll, 0, scrollMax);
        if (shown.isEmpty()) ui.text(Type.BODY, "Nothing found", pad, top + ui.px(20), Ui.MUTED);
        for (int i = 0; i < shown.size(); i++) {
            int x = pad + room * (i % columns) / columns, right = pad + room * (i % columns + 1) / columns;
            int y = top + i / columns * h - (int) scroll;
            if (y > bottom || y + h < top) zone("card." + shown.get(i).id, x, y, right - x, h, openAction(shown.get(i)));
            else card(ui, shown.get(i), x, y, right - x + (i % columns < columns - 1 ? l : 0), h + l);
        }
        scrollBar(ui, ui.width - ui.px(8), top, bottom - top, scroll, scrollMax);
        clipTop = 0;
        clipBottom = ui.height;
    }

    private static String about(Module m) {
        return m.name + " " + info(m);
    }

    /** The first setting that the search is about, null when the function itself fits already. */
    private Setting<?> hit(Module m) {
        if (search.isBlank() || Find.matches(search, about(m))) return null;
        return m.settings.stream().filter(s -> !s.hidden && Find.matches(search, about(m) + " " + s.label)).findFirst().orElse(null);
    }

    /** Has a page of its own. */
    private static boolean paged(Module m) {
        return m == Modules.HOME || m == Modules.PROCURE;
    }

    private Runnable openAction(Module m) {
        return () -> {
            // A search for one of its settings leads to that.
            if (paged(m) && hit(m) == null) {
                goTo(m);
                return;
            }
            panel(m);
            found = hit(m);
            advanced = found != null && Advanced.is(m.id, found.key);
        };
    }

    private void goTo(Module m) {
        page = m == Modules.HOME ? Page.BASE : m == Modules.PROCURE ? Page.CRAFT : null;
        category = page == null ? m.category : Module.Category.ALLTAG;
        search = "";
    }

    /** The settings of one function. */
    void panel(Module m) {
        open = m;
        found = null;
        advanced = false;
        picking = null;
        panelScroll = 0;
        focus = null;
        Ui.restart("panel");
    }

    private void card(Ui ui, Module m, int x, int y, int w, int h) {
        Area area = Area.of(m.category);
        int pad = ui.px(20), head = ui.px(39), l = ui.line();
        hover(ui, "card." + m.id, x, y, w, h, openAction(m));
        boolean over = !covered && in(x, y, w, h);
        float a = ui.animate("line." + m.id, over || ("card." + m.id).equals(focus), 0.3);
        ui.box(x, y, w, h, Ui.BG, Ui.mix(Ui.BORDER, area.solid, 0.05f * a));
        ui.fill(x, y + head, w, l, Ui.BORDER);
        ui.fill(x, y, Math.round(w * a), ui.px(2), area.solid);

        String state = m.action ? "ACTION" : m.enabled.value ? "ON" : "OFF";
        ui.text(Type.BUTTON, state, x + pad, y, 0, head, 0, !m.action && m.enabled.value ? area.text : Ui.FAINT);
        String key = m == waitingForKey ? "PRESS A KEY" : m.key.isUnbound() ? "NO KEY" : m.key.getTranslatedKeyMessage().getString().toUpperCase(Locale.GERMAN);
        if (m != waitingForKey && shared(m.key) != null) key += " (TWICE)";
        int kw = ui.width(Type.LABEL, key);
        float kh = hover(ui, "key." + m.id, x + w - pad - kw - ui.px(8), y, kw + ui.px(16), head, () -> waitingForKey = m);
        ui.text(Type.LABEL, key, x + w - pad - kw, y, 0, head, 0, m == waitingForKey ? area.text : Ui.mix(Ui.MUTED, Ui.STRONG, kh));

        int baseline = y + head + pad + ui.px(17);
        name(ui, Type.NAME, m, x + pad, baseline);
        if (m.action) button(ui, "run." + m.id, "START", x + w - pad - ui.px(74), y + head + ui.px(12), ui.px(74), ui.px(28), true, () -> run(m));
        else toggle(ui, "on." + m.id, x + w - pad - ui.px(36), y + head + pad - ui.px(1), m.enabled.value, m.broken == null, area, () -> Modules.toggle(m));
        String info = m == Modules.AUTO_FIGHT && m.active() ? Modules.AUTO_FIGHT.status() : info(m);
        Setting<?> hit = hit(m);
        if (hit != null) info = "Setting: " + hit.label;
        ui.paragraph(Type.BODY, info, x + pad, baseline + ui.px(27), w - 2 * pad, 2, ui.px(18), Ui.MUTED);
    }

    private void run(Module m) {
        onClose();
        m.run(minecraft.player);
    }

    /** The last part of the name carries the colour of the area. */
    private static void name(Ui ui, Type type, Module m, int x, int baseline) {
        int cut = m.name.lastIndexOf(' ') + 1;
        for (int i = m.name.length() - 1; cut == 0 && i > 0; i--)
            if (Character.isUpperCase(m.name.charAt(i)) && Character.isLowerCase(m.name.charAt(i - 1))) cut = i;
        String first = m.name.substring(0, cut == 0 ? m.name.length() : cut);
        ui.text(type, first, x, baseline, Ui.STRONG);
        if (cut > 0) ui.text(type, m.name.substring(cut), x + ui.width(type, first), baseline, Area.of(m.category).text);
    }

    private static String info(Module m) {
        return m.broken != null ? m.broken : I18n.get("kyrox.info." + m.id);
    }

    /** Name of another function on the same key, or null. */
    private String shared(KeyMapping key) {
        for (KeyMapping k : minecraft.options.keyMappings)
            if (k != key && !key.isUnbound() && k.same(key)) return I18n.get(k.getName());
        return null;
    }

    private void statusBar(Ui ui, int y, int h) {
        ui.fill(0, y, ui.width, h, Ui.BG);
        ui.fill(0, y, ui.width, ui.line(), Ui.BORDER);
        String where;
        var local = minecraft.getSingleplayerServer();
        if (local != null) where = "SINGLEPLAYER · " + local.getWorldData().getLevelName();
        else where = "SERVER · " + (minecraft.getCurrentServer() == null ? "?" : minecraft.getCurrentServer().name);
        String other = shared(Kyrox.MENU);
        where += " · MENU KEY " + Kyrox.MENU.getTranslatedKeyMessage().getString() + (other == null ? "" : ", ALSO USED BY " + other);
        int x = ui.px(20);
        int right = ui.width - ui.px(20 + 36);
        toggle(ui, "calm", right, y + (h - ui.px(20)) / 2, Ui.calm, true, Area.of(category), () -> Ui.calm = !Ui.calm);
        String calm = "REDUCE MOTION";
        int cw = ui.width(Type.LABEL, calm);
        ui.text(Type.LABEL, calm, right - ui.px(12) - cw, y, cw, h, 0, Ui.FAINT);
        String news = Modules.newVersion() ? "NEW: " + Notes.all().get(0).title().toUpperCase(Locale.GERMAN) : "RELEASE NOTES";
        int nw = ui.width(Type.LABEL, news), nx = right - ui.px(48) - cw - nw;
        float hover = hover(ui, "notes", nx - ui.px(8), y, nw + ui.px(16), h, () -> {
            Ui.restart("panel");
            focus = null;
            openNotes(0);
        });
        ui.text(Type.LABEL, news, nx, y, nw, h, 0, Modules.newVersion() ? Area.of(category).text : Ui.mix(Ui.MUTED, Ui.STRONG, hover));
        int room = nx - ui.px(28) - x;
        ui.text(Type.LABEL, ui.shorten(Type.LABEL, where.toUpperCase(Locale.GERMAN), room), x, y, 0, h, 0, Ui.FAINT);
    }

    // ---- Notes of the versions ----

    private void openNotes(int index) {
        version = index;
        panelScroll = 0;
        editing = null;
    }

    private void notes(Ui ui) {
        Area area = Area.of(category);
        float a = ui.animate("panel", true, 0.22);
        ui.fill(0, 0, ui.width, ui.height, Ui.fade(Ui.SCRIM, a));
        zone("scrim", 0, 0, ui.width, ui.height, this::closePanel);
        int w = Math.min(ui.px(1000), ui.width - ui.px(64)), h = ui.height - ui.px(80), pad = ui.px(24), head = ui.px(76), side = ui.px(210);
        int x = (ui.width - w) / 2, y = (ui.height - h) / 2 + ui.px(24 * (1 - a)), l = ui.line();
        zone("panel", x, y, w, h, () -> {});
        ui.fill(x, y, w, h, Ui.fade(Ui.BG, a));
        if (a < 0.5) return;

        List<Notes.Version> all = Notes.all();
        clipTop = y + head;
        clipBottom = y + h - l;
        ui.clip(x, clipTop, w, clipBottom - clipTop);
        int row = ui.px(48);
        listRight = x + side;
        listScrollMax = Math.max(0, all.size() * row - (clipBottom - clipTop));
        listScroll = Math.min(listScroll, listScrollMax);
        for (int i = 0; i < all.size(); i++) {
            int at = i, ry = clipTop + i * row - (int) listScroll;
            float hover = hover(ui, "version." + i, x, ry, side, row, () -> openNotes(at));
            ui.fill(x, ry, side, row, Ui.fade(Ui.TEXT, i == version ? 0.08f : 0.05f * hover));
            if (i == version) ui.fill(x, ry, ui.px(3), row, area.solid);
            ui.text(Type.BODY, all.get(i).title(), x + pad, ry + ui.px(20), i == version ? Ui.STRONG : Ui.mix(Ui.MUTED, Ui.STRONG, hover));
            ui.text(Type.LABEL, all.get(i).date(), x + pad, ry + ui.px(37), Ui.FAINT);
        }
        ui.fill(x + side, clipTop, l, h, Ui.BORDER);
        int visible = clipBottom - clipTop, top = clipTop - (int) panelScroll;
        int end = text(ui, area, all.get(version), x + side + pad, top + ui.px(12), w - side - 2 * pad);
        ui.unclip();
        panelScrollMax = Math.max(0, end - top + pad - visible);
        panelScroll = Math.min(panelScroll, panelScrollMax);
        scrollBar(ui, x + w - ui.px(8), clipTop, visible, panelScroll, panelScrollMax);
        scrollBar(ui, x + side - ui.px(5), clipTop, visible, listScroll, listScrollMax);
        clipTop = 0;
        clipBottom = ui.height;

        ui.fill(x, y, w, head, Ui.BG);
        ui.fill(x, y, w, head, Ui.fade(area.solid, 0.09f));
        ui.border(x, y, w, h, Ui.BORDER_STRONG);
        ui.fill(x, y + head - l, w, l, Ui.BORDER);
        ui.fill(x, y, w, ui.px(2), area.solid);
        ui.text(Type.NAME, "Release ", x + pad, y, 0, head, 0, Ui.STRONG);
        ui.text(Type.NAME, "Notes", x + pad + ui.width(Type.NAME, "Release "), y, 0, head, 0, area.text);
        int box = ui.px(34), cx = x + w - pad - box, cy = y + (head - box) / 2;
        float hover = hover(ui, "panel.close", cx, cy, box, box, this::back);
        ui.border(cx, cy, box, box, Ui.mix(Ui.BORDER, Ui.BORDER_STRONG, hover));
        cross(ui, cx + box / 2, cy + box / 2, Ui.mix(Ui.MUTED, Ui.STRONG, hover));
    }

    /** @return the lower end */
    private int text(Ui ui, Area area, Notes.Version v, int x, int y, int w) {
        ui.text(Type.LABEL, "MINECRAFT " + v.minecraft(), x, y + ui.px(16), Ui.FAINT);
        y = title(ui, "RELEASE NOTES", area.text, x, y + ui.px(28));
        for (String s : v.release()) y += ui.paragraph(Type.BODY, s, x, y + ui.px(14), w, 9, ui.px(18), Ui.STRONG) + ui.px(6);
        y = title(ui, "PATCH NOTES", area.text, x, y + ui.px(12));
        y = group(ui, "NEW", v.added(), x, y, w);
        y = group(ui, "CHANGED", v.changed(), x, y, w);
        y = group(ui, "FIXED", v.fixed(), x, y, w);
        y = group(ui, "KNOWN ISSUES", v.known(), x, y, w);
        y = table(ui, area, "VALUES", "SETTING", v.values(), x, y, w);
        y = table(ui, area, "INTERNAL, NOT ADJUSTABLE", "VALUE", v.internal(), x, y, w);
        y += ui.px(8);
        for (String s : v.hints()) y += ui.paragraph(Type.BODY, s, x, y + ui.px(14), w, 9, ui.px(18), Ui.MUTED) + ui.px(6);
        return y;
    }

    private static int title(Ui ui, String s, int color, int x, int y) {
        ui.text(Type.BUTTON, s, x, y + ui.px(16), color);
        return y + ui.px(28);
    }

    private static int group(Ui ui, String name, List<String> lines, int x, int y, int w) {
        if (lines.isEmpty()) return y;
        ui.text(Type.LABEL, name, x, y + ui.px(12), Ui.MUTED);
        y += ui.px(22);
        for (String s : lines) {
            ui.fill(x + ui.px(2), y + ui.px(7), ui.px(4), ui.px(4), Ui.FAINT);
            y += ui.paragraph(Type.BODY, s, x + ui.px(16), y + ui.px(14), w - ui.px(16), 9, ui.px(18), Ui.TEXT) + ui.px(5);
        }
        return y + ui.px(8);
    }

    private static int table(Ui ui, Area area, String name, String what, List<Notes.Value> rows, int x, int y, int w) {
        if (rows.isEmpty()) return y;
        y = title(ui, name, area.text, x, y + ui.px(12));
        y = values(ui, Type.LABEL, Ui.FAINT, x, y, w, "FUNCTION", what, "OLD", "NEW");
        for (Notes.Value n : rows) y = values(ui, Type.BODY, Ui.TEXT, x, y, w, n.function(), n.setting(), n.before(), n.after());
        return y;
    }

    private static int values(Ui ui, Type type, int color, int x, int y, int w, String... cells) {
        int[] from = {0, w * 30 / 100, w * 68 / 100, w * 83 / 100, w + ui.px(12)};
        int h = 0;
        for (int i = 0; i < 4; i++)
            h = Math.max(h, ui.paragraph(type, cells[i], x + from[i], y + ui.px(17), from[i + 1] - from[i] - ui.px(12), 5, ui.px(18),
                    type == Type.LABEL ? color : i == 3 ? Ui.STRONG : i == 1 ? color : Ui.MUTED));
        ui.fill(x, y + h + ui.px(7), w, ui.line(), Ui.BORDER);
        return y + h + ui.px(8);
    }

    // ---- Panel with the settings of one module ----

    private void panel(Ui ui) {
        Area area = Area.of(open.category);
        float a = ui.animate("panel", true, 0.22);
        ui.fill(0, 0, ui.width, ui.height, Ui.fade(Ui.SCRIM, a));
        zone("scrim", 0, 0, ui.width, ui.height, this::closePanel);
        int w = Math.min(ui.px(640), ui.width - ui.px(64)), pad = ui.px(24), head = ui.px(picking == null && choosing == null ? 146 : 152), row = ui.px(42);
        int content = choosing != null ? ui.px(SLOT * 4 + 72) : picking == null ? rows(open) * row + pad : ui.height;
        int h = Math.min(head + content + ui.px(8), ui.height - ui.px(40));
        int x = (ui.width - w) / 2, y = (ui.height - h) / 2 + ui.px(24 * (1 - a));
        zone("panel", x, y, w, h, () -> editing = null);
        ui.fill(x, y, w, h, Ui.fade(Ui.BG, a));
        if (a < 0.5) return;

        clipTop = y + head;
        clipBottom = y + h - ui.line();
        ui.clip(x, clipTop, w, clipBottom - clipTop);
        if (choosing != null) tools(ui, area, x + pad, clipTop, w - 2 * pad, clipBottom - clipTop);
        else if (picking == null) settings(ui, area, x + pad, y + head + ui.px(8), w - 2 * pad, row, clipBottom - clipTop);
        else picker(ui, area, x + pad, clipTop, w - 2 * pad, clipBottom - clipTop);
        ui.unclip();
        scrollBar(ui, x + w - ui.px(8), clipTop, clipBottom - clipTop, panelScroll, panelScrollMax);
        clipTop = 0;
        clipBottom = ui.height;

        ui.fill(x, y, w, head, Ui.BG);
        ui.fill(x, y, w, head, Ui.fade(area.solid, 0.09f));
        ui.border(x, y, w, h, Ui.BORDER_STRONG);
        ui.fill(x, y + head - ui.line(), w, ui.line(), Ui.BORDER);
        ui.fill(x, y, w, ui.px(2), area.solid);
        ui.text(Type.LABEL, picking == null && choosing == null ? "SETTINGS" : open.name.toUpperCase(Locale.GERMAN), x + pad, y + ui.px(41), Ui.MUTED);
        int box = ui.px(34), cx = x + w - pad - box, cy = y + ui.px(20);
        float hover = hover(ui, "panel.close", cx, cy, box, box, this::back);
        ui.border(cx, cy, box, box, Ui.mix(Ui.BORDER, Ui.BORDER_STRONG, hover));
        cross(ui, cx + box / 2, cy + box / 2, Ui.mix(Ui.MUTED, Ui.STRONG, hover));
        if (choosing != null) {
            ui.text(Type.NAME, ui.shorten(Type.NAME, choosing.label, w - 2 * pad), x + pad, y + ui.px(80), Ui.STRONG);
            int bw = ui.px(150);
            ui.text(Type.BODY, "Click a tool in the inventory", x + pad, y + ui.px(100), 0, ui.px(34), 0, Ui.MUTED);
            button(ui, "automatic", "AUTOMATIC", x + w - pad - bw, y + ui.px(100), bw, ui.px(34), true, () -> choose(""));
        } else if (picking == null) {
            name(ui, ui.width(Type.BIG, open.name) <= w - 2 * pad ? Type.BIG : Type.NAME, open, x + pad, y + ui.px(92));
            String info = open == Modules.AUTO_FIGHT && open.active() ? Modules.AUTO_FIGHT.status() : info(open);
            ui.text(Type.BODY, ui.shorten(Type.BODY, info, w - 2 * pad), x + pad, y + ui.px(122), Ui.MUTED);
        } else {
            ui.text(Type.NAME, picking.label, x + pad, y + ui.px(80), Ui.STRONG);
            int bw = picking.blocks ? ui.px(130) : 0, fy = y + ui.px(100);
            field(ui, new Field("query", () -> query, v -> {
                query = v;
                panelScroll = 0;
            }), picking.blocks ? "Search, or a tag like #c:ores" : "Search", x + pad, fy, w - 2 * pad - (bw > 0 ? bw + ui.px(8) : 0), ui.px(34));
            String tag = query.trim();
            boolean valid = tag.matches("#[a-z0-9_.-]+:[a-z0-9_./-]+");
            if (bw > 0) button(ui, "tag", "ADD TAG", x + w - pad - bw, fy, bw, ui.px(34), valid, () -> {
                if (!picking.value.contains(tag)) picking.value.add(tag);
                query = "";
            });
        }
    }

    private void settings(Ui ui, Area area, int x, int y, int w, int row, int visible) {
        panelScrollMax = Math.max(0, rows(open) * row + ui.px(16) - visible);
        panelScroll = Mth.clamp(panelScroll, 0, panelScrollMax);
        y -= (int) panelScroll;
        Module m = open;
        String other = shared(m.key);
        ui.text(Type.BODY, other == null ? "Key (Esc clears it)" : "Key, also used by: " + other, x, y, 0, row, 0, Ui.TEXT);
        String key = m == waitingForKey ? "PRESS" : m.key.isUnbound() ? "NONE" : m.key.getTranslatedKeyMessage().getString().toUpperCase(Locale.GERMAN);
        int kw = Math.max(ui.px(120), ui.width(Type.BUTTON, key) + ui.px(24));
        button(ui, "panel.key", key, x + w - kw, y + ui.px(4), kw, ui.px(34), true, () -> waitingForKey = m);
        for (Setting<?> s : shown(m)) {
            y += row;
            if (s == null) {
                int bw = ui.px(150);
                ui.text(Type.BODY, "Advanced", x, y, 0, row, 0, Ui.TEXT);
                button(ui, "panel.advanced", advanced ? "HIDE" : "SHOW", x + w - bw, y + ui.px(4), bw, ui.px(34), true, () -> advanced = !advanced);
                continue;
            }
            String id = "set." + s.key;
            ui.text(Type.BODY, s.label, x, y, 0, row, 0, s == found ? area.text : Ui.TEXT);
            switch (s) {
                case Setting.Bool b -> toggle(ui, id, x + w - ui.px(36), y + ui.px(11), b.value, true, area, () -> b.value = !b.value);
                case Setting.Num n -> slider(ui, id, n, area, x + w - ui.px(260), y, ui.px(260), row);
                case Setting.Ids ids -> {
                    String count = ids.value.size() + " CHOSEN";
                    int bw = ui.px(150);
                    button(ui, id, count, x + w - bw, y + ui.px(4), bw, ui.px(34), true, () -> {
                        picking = ids;
                        query = "";
                        panelScroll = 0;
                        editing = null;
                    });
                }
                case Setting.Text t -> field(ui, new Field(id, () -> t.value, v -> t.value = v, t.secret), "", x + w - ui.px(260), y + ui.px(4), ui.px(260), ui.px(34));
                case Setting.Press b -> {
                    int bw = ui.px(220);
                    button(ui, id, b.value, x + w - bw, y + ui.px(4), bw, ui.px(34), true, b.run);
                }
                case Setting.Spot t -> {
                    int bw = ui.px(260);
                    button(ui, id, t.value.isEmpty() ? "SET HERE" : t.value.toUpperCase(Locale.GERMAN), x + w - bw, y + ui.px(4), bw, ui.px(34), true, () -> {
                        var p = minecraft.player;
                        // A second click takes the mark away, so that none is moved by accident.
                        t.value = !t.value.isEmpty() || p == null ? "" : p.getBlockX() + " " + p.getBlockY() + " " + p.getBlockZ() + " " + p.level().dimension().location().getPath();
                    });
                }
                case Setting.Tool t -> {
                    int bw = ui.px(220);
                    button(ui, id, toolName(t).toUpperCase(Locale.GERMAN), x + w - bw, y + ui.px(4), bw, ui.px(34), true, () -> {
                        choosing = t;
                        panelScroll = 0;
                        focus = null;
                    });
                }
                case Setting.Places l -> {
                    places(ui, id, l, x, y, w, row);
                    y += Math.max(1, l.value.size()) * row;
                }
                default -> throw new IllegalStateException(s.key);
            }
        }
    }

    /** The key, one row for every setting, and the entries of a list. */
    private int rows(Module m) {
        int n = 1;
        for (Setting<?> s : shown(m)) n += s instanceof Setting.Places ? 1 + Math.max(1, ((Setting.Places) s).value.size()) : 1;
        return n;
    }

    /** The settings in their order; null stands for the row that unfolds the advanced ones behind it. */
    private List<Setting<?>> shown(Module m) {
        List<Setting<?>> out = new ArrayList<>(), rare = new ArrayList<>();
        for (Setting<?> s : m.settings) if (!s.hidden) (Advanced.is(m.id, s.key) ? rare : out).add(s);
        if (rare.isEmpty()) return out;
        out.add(null);
        if (advanced) out.addAll(rare);
        return out;
    }

    private void places(Ui ui, String id, Setting.Places l, int x, int y, int w, int row) {
        int bw = ui.px(150);
        if (l.value.isEmpty()) ui.text(Type.BODY, l.none, x + ui.px(16), y + row, 0, row, 0, Ui.MUTED);
        else if (l.own) button(ui, id, "CLEAR LIST", x + w - bw, y + ui.px(4), bw, ui.px(34), true, () -> l.value.clear());
        for (String place : new java.util.ArrayList<>(l.value)) {
            y += row;
            ui.text(Type.BODY, place, x + ui.px(16), y, 0, row, 0, Ui.MUTED);
            if (!l.act.isEmpty()) button(ui, id + "." + place, l.act, x + w - bw, y + ui.px(4), bw, ui.px(34), true, () -> {
                if (l.act.equals("GO THERE")) onClose();
                l.go.accept(place);
            });
        }
    }

    /** Side of an inventory slot in design points. */
    private static final int SLOT = 58;

    private static String toolName(Setting.Tool t) {
        if (t.value.isEmpty()) return "Automatic";
        ResourceLocation id = ResourceLocation.tryParse(ToolChoice.item(t.value));
        String name = id == null || !BuiltInRegistries.ITEM.containsKey(id) ? t.value : BuiltInRegistries.ITEM.get(id).getDefaultInstance().getHoverName().getString();
        return t.value.contains(" ") ? name + " (enchanted)" : name;
    }

    private void choose(String tool) {
        choosing.value = tool;
        choosing = null;
        focus = null;
    }

    /** The own inventory, the hotbar below; only tools can be chosen. */
    private void tools(Ui ui, Area area, int x, int y, int w, int visible) {
        int size = ui.px(SLOT), item = ui.px(32), left = x + (w - 9 * size) / 2;
        panelScrollMax = Math.max(0, ui.px(SLOT * 4 + 64) - visible);
        panelScroll = Mth.clamp(panelScroll, 0, panelScrollMax);
        y += ui.px(16) - (int) panelScroll;
        ItemStack shown = ItemStack.EMPTY;
        for (int i = 0; i < 36; i++) {
            int slot = (i + 9) % 36, sx = left + i % 9 * size, sy = y + i / 9 * size + (i >= 27 ? ui.px(8) : 0), box = size - ui.px(4);
            ItemStack s = minecraft.player.getInventory().getItem(slot);
            boolean tool = s.isDamageableItem();
            String id = "tool." + slot, described = tool ? Items.AutoTool.describe(minecraft.player, s) : "";
            float hover = tool ? hover(ui, id, sx, sy, box, box, () -> choose(described)) : 0;
            if (tool && on(id, sx, sy, box, box)) shown = s;
            boolean chosen = tool && described.equals(choosing.value);
            ui.box(sx, sy, box, box, Ui.mix(Ui.BG, Ui.SUNKEN, tool ? 1 : 0), chosen ? area.solid : tool ? Ui.mix(Ui.BORDER_STRONG, Ui.TEXT, hover) : Ui.BORDER);
            if (!s.isEmpty()) ui.item(s, sx + (box - item) / 2, sy + (box - item) / 2, item);
            if (!s.isEmpty() && !tool) ui.fill(sx + ui.line(), sy + ui.line(), box - 2 * ui.line(), box - 2 * ui.line(), Ui.fade(Ui.BG, 0.7f));
        }
        if (shown.isEmpty()) return;
        StringBuilder text = new StringBuilder(shown.getHoverName().getString()).append(", ").append(shown.getMaxDamage() - shown.getDamageValue()).append(" uses");
        for (var e : EnchantmentHelper.getEnchantmentsForCrafting(shown).entrySet()) text.append(", ").append(Enchantment.getFullname(e.getKey(), e.getIntValue()).getString());
        ui.text(Type.BODY, ui.shorten(Type.BODY, text.toString(), w), x, y + 4 * size + ui.px(8), 0, ui.px(32), 0, Ui.TEXT);
    }

    private void slider(Ui ui, String id, Setting.Num n, Area area, int x, int y, int w, int h) {
        int label = ui.px(56), track = w - label, knob = ui.px(10), mid = y + h / 2;
        double part = (n.value - n.min) / (n.max - n.min);
        zones.add(new Zone(id, x - knob, y, track + 2 * knob, h, clipTop, clipBottom, () -> {},
                v -> set(n, n.min + Mth.clamp((v * (track + 2 * knob) - knob) / track, 0, 1) * (n.max - n.min)),
                step -> set(n, n.value + step * n.step)));
        float hover = ui.animate(id, on(id, x - knob, y, track + 2 * knob, h), 0.083);
        int at = (int) Math.round(part * (track - knob));
        ui.fill(x, mid - ui.line(), track, 2 * ui.line(), Ui.BORDER_STRONG);
        ui.fill(x, mid - ui.line(), at, 2 * ui.line(), area.solid);
        ui.fill(x + at, mid - knob, knob, 2 * knob, n.locked.getAsBoolean() ? Ui.FAINT : Ui.mix(Ui.TEXT, Ui.STRONG, hover));
        if (id.equals(focus)) ui.border(x - ui.px(4), mid - knob - ui.px(4), track + ui.px(8), 2 * knob + ui.px(8), area.text);
        String text = n.step >= 1 ? String.valueOf(n.asInt()) : String.format(Locale.GERMANY, "%.2f", n.value);
        ui.text(Type.BUTTON, text, x + track, y, label, h, 1, Ui.STRONG);
    }

    private static void set(Setting.Num n, double v) {
        if (!n.locked.getAsBoolean()) n.value = Mth.clamp(n.min + Math.round((v - n.min) / n.step) * n.step, n.min, n.max);
    }

    private void picker(Ui ui, Area area, int x, int y, int w, int visible) {
        String text = query.trim().toLowerCase(Locale.ROOT);
        List<String> rows = new ArrayList<>(picking.value);
        (picking.blocks ? BuiltInRegistries.BLOCK : BuiltInRegistries.ITEM).keySet().stream().map(Object::toString)
                .filter(id -> !picking.value.contains(id) && id.contains(text)).sorted().limit(300).forEach(rows::add);
        int row = ui.px(30);
        panelScrollMax = Math.max(0, rows.size() * row + ui.px(16) - visible);
        panelScroll = Mth.clamp(panelScroll, 0, panelScrollMax);
        for (int i = 0; i < rows.size(); i++) {
            int ry = y + ui.px(8) + i * row - (int) panelScroll;
            if (ry + row < y || ry > y + visible) continue;
            String id = rows.get(i);
            boolean on = picking.value.contains(id);
            float hover = hover(ui, "pick." + id, x, ry, w, row, () -> {
                if (!picking.value.remove(id)) picking.value.add(id);
            });
            int box = ui.px(12), by = ry + (row - box) / 2;
            ui.fill(x - ui.px(8), ry, w + ui.px(16), row, Ui.fade(Ui.TEXT, 0.08f * hover));
            ui.box(x, by, box, box, on ? area.solid : Ui.SUNKEN, on ? area.solid : Ui.BORDER_STRONG);
            ui.text(Type.BODY, ui.shorten(Type.BODY, id, w - ui.px(24)), x + ui.px(24), ry, 0, row, 0, on ? Ui.STRONG : Ui.MUTED);
        }
    }

    // ---- Widgets ----

    private boolean in(int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= Math.max(y, clipTop) && my < Math.min(y + h, clipBottom);
    }

    private boolean on(String id, int x, int y, int w, int h) {
        return !covered && in(x, y, w, h) || id.equals(focus);
    }

    void zone(String id, int x, int y, int w, int h, Runnable click) {
        zones.add(new Zone(id, x, y, w, h, clipTop, clipBottom, click, null, null));
    }

    float hover(Ui ui, String id, int x, int y, int w, int h, Runnable click) {
        zone(id, x, y, w, h, click);
        float a = ui.animate(id, on(id, x, y, w, h), 0.083);
        if (id.equals(focus)) ui.border(x + ui.px(2), y + ui.px(2), w - ui.px(4), h - ui.px(4), Ui.BORDER_STRONG);
        return a;
    }

    void toggle(Ui ui, String id, int x, int y, boolean on, boolean usable, Area area, Runnable click) {
        int w = ui.px(36), h = ui.px(20), knob = ui.px(12), gap = ui.px(4);
        if (usable) zone(id, x - gap, y - gap, w + 2 * gap, h + 2 * gap, click);
        float a = ui.animate("knob." + id, on, 0.083), hover = ui.animate(id, usable && on(id, x - gap, y - gap, w + 2 * gap, h + 2 * gap), 0.083);
        float dim = usable ? 1 : 0.4f;
        ui.box(x, y, w, h, Ui.fade(Ui.mix(Ui.SUNKEN, area.solid, a), dim), Ui.fade(Ui.mix(Ui.mix(Ui.BORDER_STRONG, Ui.TEXT, hover), area.solid, a), dim));
        ui.fill(x + gap + Math.round((w - 2 * gap - knob) * a), y + gap, knob, knob, Ui.fade(Ui.mix(Ui.MUTED, Ui.STRONG, Math.max(a, hover)), dim));
        if (id.equals(focus)) ui.border(x - gap, y - gap, w + 2 * gap, h + 2 * gap, area.text);
    }

    void button(Ui ui, String id, String label, int x, int y, int w, int h, boolean usable, Runnable click) {
        if (usable) zone(id, x, y, w, h, click);
        float a = ui.animate(id, usable && on(id, x, y, w, h), 0.083);
        ui.box(x, y, w, h, Ui.mix(Ui.BG, Ui.SUNKEN, a), usable ? Ui.mix(Ui.BORDER_STRONG, Ui.TEXT, a) : Ui.BORDER);
        ui.text(Type.BUTTON, ui.shorten(Type.BUTTON, label, w - ui.px(8)), x, y, w, h, 0.5, usable ? Ui.STRONG : Ui.FAINT);
    }

    void field(Ui ui, Field f, String hint, int x, int y, int w, int h) {
        boolean active = editing != null && editing.id.equals(f.id);
        zone(f.id, x, y, w, h, () -> editing = f);
        float a = ui.animate(f.id, active || on(f.id, x, y, w, h), 0.083);
        ui.box(x, y, w, h, Ui.SUNKEN, Ui.mix(Ui.BORDER, Ui.BORDER_STRONG, a));
        String text = f.secret ? "\u2022".repeat(f.get.get().length()) : f.get.get();
        int pad = ui.px(12);
        if (text.isEmpty() && !active) {
            ui.text(Type.BODY, ui.shorten(Type.BODY, hint, w - 2 * pad), x + pad, y, 0, h, 0, Ui.MUTED);
            return;
        }
        while (!text.isEmpty() && ui.width(Type.BODY, text) > w - 2 * pad - ui.px(4)) text = text.substring(1);
        ui.text(Type.BODY, text, x + pad, y, 0, h, 0, Ui.TEXT);
        if (active && Util.getMillis() / 500 % 2 == 0) ui.fill(x + pad + ui.width(Type.BODY, text) + ui.px(1), y + ui.px(9), ui.px(1.5), h - ui.px(18), Ui.ACCENT);
    }

    private static void cross(Ui ui, int x, int y, int color) {
        ui.g.pose().pushPose();
        ui.g.pose().translate(x, y, 0);
        ui.g.pose().mulPose(Axis.ZP.rotation((float) Math.PI / 4));
        int r = ui.px(7), l = ui.line();
        ui.g.fill(-r, -l + l / 2, r, l / 2 + (l == 1 ? 1 : 0), color);
        ui.g.fill(-l + l / 2, -r, l / 2 + (l == 1 ? 1 : 0), r, color);
        ui.g.pose().popPose();
    }

    private static void scrollBar(Ui ui, int x, int y, int h, double at, int max) {
        if (max <= 0) return;
        int bar = Math.max(ui.px(30), h * h / (h + max));
        ui.fill(x, y + (int) ((h - bar) * at / max), ui.px(3), bar, Ui.BORDER_STRONG);
    }

    // ---- Input ----

    private double pixels(double gui) {
        return gui * minecraft.getWindow().getGuiScale();
    }

    @Override public boolean mouseClicked(double guiX, double guiY, int mouseButton) {
        double x = pixels(guiX), y = pixels(guiY);
        editing = null;
        waitingForKey = null;
        focus = null;
        for (int i = zones.size() - 1; i >= 0; i--) {
            Zone z = zones.get(i);
            if (!z.at(x, y)) continue;
            if (z.id.equals("miniature")) {
                if (mouseButton == 0 && Util.getMillis() - clicked < 300) base.mini.reset();
                clicked = mouseButton == 0 ? Util.getMillis() : 0;
                held = mouseButton;
            } else if (z.drag != null) {
                dragging = z;
                z.drag.accept((x - z.x) / z.w);
            } else {
                z.click.run();
            }
            return true;
        }
        return false;
    }

    @Override public boolean mouseDragged(double x, double y, int mouseButton, double dx, double dy) {
        if (held >= 0) {
            if (held == 0) base.mini.turn(pixels(dx), pixels(dy));
            else base.mini.move(pixels(dx), pixels(dy));
            return true;
        }
        if (dragging == null) return false;
        dragging.drag.accept((pixels(x) - dragging.x) / dragging.w);
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int mouseButton) {
        dragging = null;
        held = -1;
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        double step = -dy * 60 * minecraft.getWindow().getGuiScale() / 2.0;
        if (version < 0 && open == null && page == Page.BASE && search.isBlank() && base.over(mx, my)) base.mini.zoom(dy);
        else if (version < 0 && open == null) scroll = Mth.clamp(scroll + step, 0, scrollMax);
        else if (version >= 0 && mx < listRight) listScroll = Mth.clamp(listScroll + step, 0, listScrollMax);
        else panelScroll = Mth.clamp(panelScroll + step, 0, panelScrollMax);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (waitingForKey != null) {
            waitingForKey.key.setKey(key == InputConstants.KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(key, scan));
            KeyMapping.resetMapping();
            minecraft.options.save();
            waitingForKey = null;
            return true;
        }
        switch (key) {
            case InputConstants.KEY_ESCAPE -> back();
            case InputConstants.KEY_TAB -> moveFocus(hasShiftDown() ? -1 : 1);
            case InputConstants.KEY_RETURN -> {
                if (editing != null) editing = null;
                else press();
            }
            case InputConstants.KEY_BACKSPACE -> {
                if (editing == null) return false;
                String s = editing.get.get();
                if (!s.isEmpty()) editing.set.accept(s.substring(0, s.length() - 1));
            }
            case InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT -> zones.stream().filter(z -> z.id.equals(focus) && z.step != null).findFirst()
                    .ifPresent(z -> z.step.accept(key == InputConstants.KEY_LEFT ? -1 : 1));
            case InputConstants.KEY_UP, InputConstants.KEY_DOWN -> mouseScrolled(0, 0, 0, key == InputConstants.KEY_UP ? 1 : -1);
            default -> {
                if (isPaste(key) && editing != null)
                    for (char c : minecraft.keyboardHandler.getClipboard().toCharArray()) type(c);
                else return false;
            }
        }
        return true;
    }

    private void press() {
        zones.stream().filter(z -> z.id.equals(focus)).findFirst().ifPresent(z -> z.click.run());
    }

    private void moveFocus(int by) {
        editing = null;
        List<Zone> stops = zones.stream().filter(z -> !z.id.equals("scrim") && !z.id.equals("panel")).toList();
        if (stops.isEmpty()) return;
        int at = -1;
        for (int i = 0; i < stops.size(); i++) if (stops.get(i).id.equals(focus)) at = i;
        Zone z = stops.get(at < 0 ? by > 0 ? 0 : stops.size() - 1 : Math.floorMod(at + by, stops.size()));
        focus = z.id;
        double move = z.y < z.top ? z.y - z.top : z.y + z.h > z.bottom ? z.y + z.h - z.bottom : 0;
        if (version < 0 && open == null) scroll = Mth.clamp(scroll + move, 0, scrollMax);
        else if (version >= 0 && z.id.startsWith("version.")) listScroll = Mth.clamp(listScroll + move, 0, listScrollMax);
        else panelScroll = Mth.clamp(panelScroll + move, 0, panelScrollMax);
    }

    @Override public boolean charTyped(char typed, int modifiers) {
        if (waitingForKey != null || !net.minecraft.util.StringUtil.isAllowedChatCharacter(typed)) return false;
        if (editing == null) {
            if (typed == ' ') {
                press();
                return true;
            }
            // Typing without a chosen field searches.
            if (version < 0 && open == null && page == Page.CRAFT && search.isBlank()) editing = new Field("craft.search", () -> Modules.PROCURE.query().value, v -> Modules.PROCURE.query().value = v);
            else if (version < 0 && open == null) editing = new Field("search", () -> search, v -> {
                search = v;
                scroll = 0;
            });
            else if (picking != null) editing = new Field("query", () -> query, v -> {
                query = v;
                panelScroll = 0;
            });
            else return false;
        }
        type(typed);
        return true;
    }

    private void type(char c) {
        String s = editing.get.get();
        if (c >= ' ' && s.length() < 200) editing.set.accept(s + c);
    }

    private void back() {
        if (editing != null) editing = null;
        else if (choosing != null) {
            choosing = null;
            focus = null;
        } else if (picking != null) {
            picking = null;
            panelScroll = 0;
        } else if (open != null || version >= 0) closePanel();
        else onClose();
    }

    private void closePanel() {
        open = null;
        version = -1;
        picking = null;
        choosing = null;
        editing = null;
        focus = null;
    }

    /** Straight to the settings of one function. */
    public static void open(Module m) {
        MenuScreen s = new MenuScreen();
        net.minecraft.client.Minecraft.getInstance().setScreen(s);
        if (paged(m)) s.goTo(m);
        else s.show(m.category, m);
    }

    /** For the screenshots of the test. */
    void show(Module.Category area, Module panel) {
        category = area;
        page = null;
        closePanel();
        if (panel != null) panel(panel);
    }

    void showNotes(int index, double scrolled) {
        closePanel();
        openNotes(index);
        panelScroll = scrolled;
    }

    String notesAt() {
        return version + " " + (int) panelScroll;
    }

    void showTools(String key) {
        for (Setting<?> s : open.settings) if (s.key.equals(key)) choosing = (Setting.Tool) s;
    }

    void show(Page to) {
        closePanel();
        page = to;
        category = Module.Category.ALLTAG;
        search = "";
    }

    BasePage base() {
        return base;
    }

    @Override public void removed() {
        base.mini.close();
        Modules.versionSeen();
        Modules.save();
    }

    @Override public boolean isPauseScreen() {
        return false;
    }
}
