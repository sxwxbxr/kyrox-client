package com.sxwxbxr.hausclient;

import com.sxwxbxr.hausclient.core.Setting;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

final class SettingsScreen extends Screen {
    private final Screen parent;
    private final Module module;

    SettingsScreen(Screen parent, Module module) {
        super(Component.literal(module.name));
        this.parent = parent;
        this.module = module;
    }

    @Override protected void init() {
        int w = Math.min(260, width - 20), x = (width - w) / 2, y = 24;
        for (Setting<?> s : module.settings) {
            switch (s) {
                case Setting.Bool b -> addRenderableWidget(Button.builder(label(b), button -> {
                    b.value = !b.value;
                    button.setMessage(label(b));
                }).bounds(x, y, w, 18).build());
                case Setting.Num n -> addRenderableWidget(new Slider(x, y, w, n));
                case Setting.Text t -> {
                    EditBox box = addRenderableWidget(new EditBox(font, x + 1, y, w - 2, 18, Component.literal(t.label)));
                    box.setMaxLength(200);
                    box.setHint(Component.literal(t.label));
                    box.setValue(t.value);
                    box.setResponder(v -> t.value = v);
                }
                case Setting.Ids ids -> addRenderableWidget(Button.builder(Component.literal(ids.label + " (" + ids.value.size() + ")"),
                        b -> minecraft.setScreen(new Picker(this, ids))).bounds(x, y, w, 18).build());
                default -> throw new IllegalStateException(s.key);
            }
            y += 20;
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(x, Math.min(y + 4, height - 22), w, 18).build());
    }

    private static Component label(Setting.Bool b) {
        return Component.literal(b.label + (b.value ? ": AN" : ": aus"));
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float a) {
        super.extractRenderState(g, mouseX, mouseY, a);
        g.centeredText(font, title, width / 2, 8, 0xFFFFFFFF);
    }

    @Override public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override public void removed() {
        Modules.save();
    }

    @Override public boolean isPauseScreen() {
        return false;
    }

    private static final class Slider extends AbstractSliderButton {
        private final Setting.Num n;

        Slider(int x, int y, int w, Setting.Num n) {
            super(x, y, w, 18, Component.empty(), (n.value - n.min) / (n.max - n.min));
            this.n = n;
            updateMessage();
        }

        @Override protected void updateMessage() {
            setMessage(Component.literal(n.label + ": " + (n.step >= 1 ? String.valueOf(n.asInt()) : String.format(Locale.GERMANY, "%.2f", n.value))));
        }

        @Override protected void applyValue() {
            n.value = Math.min(n.max, n.min + Math.round(value * (n.max - n.min) / n.step) * n.step);
        }
    }

    /** Searchable list of all blocks or items; chosen ones stand on top. */
    private static final class Picker extends Screen {
        private final Screen parent;
        private final Setting.Ids ids;
        private EditBox search;
        private Rows rows;

        Picker(Screen parent, Setting.Ids ids) {
            super(Component.literal(ids.label));
            this.parent = parent;
            this.ids = ids;
        }

        @Override protected void init() {
            search = addRenderableWidget(new EditBox(font, width / 2 - 130, 20, 260, 16, Component.literal("Suche")));
            search.setHint(Component.literal("Suche, oder Tag wie #c:ores und Enter"));
            search.setMaxLength(200);
            search.setResponder(t -> fill());
            rows = addRenderableWidget(new Rows());
            addRenderableWidget(Button.builder(Component.literal("Tag hinzufügen"), b -> {
                String tag = search.getValue().trim();
                if (tag.matches("#[a-z0-9_.-]+:[a-z0-9_./-]+") && !ids.value.contains(tag)) ids.value.add(tag);
                fill();
            }).bounds(width / 2 - 130, height - 22, 128, 18).build()).active = ids.blocks;
            addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(width / 2 + 2, height - 22, 128, 18).build());
            setInitialFocus(search);
            fill();
        }

        private void fill() {
            String text = search.getValue().trim().toLowerCase(Locale.ROOT);
            List<String> all = new ArrayList<>(ids.value);
            (ids.blocks ? BuiltInRegistries.BLOCK : BuiltInRegistries.ITEM).keySet().stream().map(Object::toString)
                    .filter(id -> !ids.value.contains(id) && id.contains(text)).sorted().limit(300).forEach(all::add);
            rows.replaceEntries(all.stream().map(rows::row).toList());
        }

        @Override public void onClose() {
            minecraft.setScreen(parent);
        }

        @Override public void removed() {
            Modules.save();
        }

        @Override public boolean isPauseScreen() {
            return false;
        }

        private final class Rows extends ObjectSelectionList<Rows.Row> {
            Rows() {
                super(Picker.this.minecraft, Picker.this.width, Picker.this.height - 66, 40, 14);
            }

            Row row(String id) {
                return new Row(id);
            }

            private final class Row extends ObjectSelectionList.Entry<Row> {
                private final String id;

                Row(String id) {
                    this.id = id;
                }

                @Override public Component getNarration() {
                    return Component.literal(id);
                }

                @Override public void extractContent(GuiGraphicsExtractor g, int mouseX, int mouseY, boolean hovered, float a) {
                    boolean on = ids.value.contains(id);
                    g.text(Picker.this.font, (on ? "[x] " : "[ ] ") + id, getContentX(), getContentY(), on ? 0xFF55FF55 : hovered ? 0xFFFFFFFF : 0xFFAAAAAA);
                }

                @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
                    if (!ids.value.remove(id)) ids.value.add(id);
                    return true;
                }
            }
        }
    }
}
