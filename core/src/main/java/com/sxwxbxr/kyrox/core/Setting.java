package com.sxwxbxr.kyrox.core;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** One stored value with its German label. */
public abstract class Setting<T> {
    public final String key, label;
    public T value;
    /** Belongs to one world, such as a place in it. */
    public boolean perWorld;
    /** Not in the list of the settings: it has a place of its own in the menu, or is no longer used and only kept in the file. */
    public boolean hidden;
    /** Only the player changes it, never a profile. */
    public boolean byHand;
    private final T first;

    Setting(String key, String label, T value) {
        this.key = key;
        this.label = label;
        this.value = value;
        first = value;
    }

    /** Only for values that are replaced, not for lists that are filled. */
    public void reset() {
        value = first;
    }

    abstract T parse(String text);

    String write() {
        return value.toString();
    }

    public static final class Bool extends Setting<Boolean> {
        public Bool(String key, String label, boolean value) {
            super(key, label, value);
        }

        @Override Boolean parse(String text) {
            return Boolean.parseBoolean(text);
        }
    }

    public static final class Num extends Setting<Double> {
        public final double min, max, step;
        /** While true the value is set by the function itself and only shown. */
        public BooleanSupplier locked = () -> false;

        public Num(String key, String label, double value, double min, double max, double step) {
            super(key, label, value);
            this.min = min;
            this.max = max;
            this.step = step;
        }

        @Override Double parse(String text) {
            double v = Double.parseDouble(text);
            if (Double.isNaN(v)) throw new NumberFormatException(text);
            return Damage.clamp(v, min, max);
        }

        public int asInt() {
            return (int) Math.round(value);
        }
    }

    /** A button with a caption that tells how it went; nothing is stored. */
    public static final class Press extends Setting<String> {
        public final Runnable run;

        public Press(String key, String label, String caption, Runnable run) {
            super(key, label, caption);
            this.run = run;
        }

        @Override String parse(String text) {
            return value;
        }

        @Override String write() {
            return "";
        }
    }

    public static final class Text extends Setting<String> {
        /** Shown as dots. */
        public boolean secret;

        public Text(String key, String label, String value) {
            super(key, label, value);
        }

        @Override String parse(String text) {
            return text;
        }
    }

    /** A place marked by standing on it, see {@link Zone.Spot}; empty when there is none. */
    public static final class Spot extends Setting<String> {
        public Spot(String key, String label) {
            super(key, label, "");
        }

        @Override String parse(String text) {
            return Zone.Spot.read(text) == null ? "" : text.trim();
        }
    }

    /** A carried tool, see {@link ToolChoice}; empty chooses automatically. */
    public static final class Tool extends Setting<String> {
        public Tool(String key, String label) {
            super(key, label, "");
        }

        @Override String parse(String text) {
            return text.trim();
        }
    }

    /** Registry ids chosen in the menu. */
    public static final class Ids extends Setting<List<String>> {
        public final boolean blocks;

        public Ids(String key, String label, boolean blocks, String... values) {
            super(key, label, new ArrayList<>(List.of(values)));
            this.blocks = blocks;
        }

        @Override List<String> parse(String text) {
            return new ArrayList<>(text.isBlank() ? List.of() : List.of(text.trim().split("\\s*,\\s*")));
        }

        @Override String write() {
            return String.join(",", value);
        }
    }

    /** Places the function has noted itself, newest first; only shown. */
    public static final class Places extends Setting<List<String>> {
        /** Walks to one of them. */
        public final Consumer<String> go;
        /** What the menu shows for an empty list and on the button of an entry. */
        public String none = "Noch keine Kiste gesetzt", act = "HINGEHEN";
        /** Filled by the player, who can empty it as well. */
        public boolean own = true;

        public Places(String key, String label, Consumer<String> go) {
            super(key, label, new ArrayList<>());
            this.go = go;
        }

        /** Otherwise the list of one world would be the start of the next one. */
        @Override public void reset() {
            value = new ArrayList<>();
        }

        public void add(String place) {
            value.remove(place);
            value.add(0, place);
        }

        @Override List<String> parse(String text) {
            return new ArrayList<>(text.isBlank() ? List.of() : List.of(text.trim().split("\\s*,\\s*")));
        }

        @Override String write() {
            return String.join(",", value);
        }
    }

    /** Keeps the default when the stored text is damaged. */
    public void load(String text) {
        if (text == null) return;
        try {
            value = parse(text);
        } catch (NumberFormatException ignored) {
        }
    }

    public String save() {
        return write();
    }
}
