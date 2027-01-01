package com.sxwxbxr.kyrox;

import com.mojang.blaze3d.platform.InputConstants;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** One switchable function. Everything it does must be gated by {@link #active}, which only {@link Modules} sets. */
public abstract class Module {
    /** Set by the first tick: modules are built before Minecraft is. */
    protected static Minecraft MC;

    public enum Category { SEHEN("Vision"), BEWEGEN("Movement"), ANTI("Anti"), KAMPF("Combat"), ALLTAG("Everyday"), BARITONE("Mining");

        public final String label;

        Category(String label) {
            this.label = label;
        }
    }

    public final String id, name;
    public final Category category;
    /** Runs once per key press instead of staying on. */
    public final boolean action;
    public final Setting.Bool enabled;
    public final List<Setting<?>> settings = new ArrayList<>();
    public final KeyMapping key;
    boolean active;
    /** Why this cannot be used in this pack, or null. */
    public String broken;
    /** Switched off by an error, until it is switched on again. */
    public boolean failed;

    protected Module(Category category, String id, String name, boolean action) {
        this.category = category;
        this.id = id;
        this.name = name;
        this.action = action;
        enabled = new Setting.Bool("on", name, false);
        key = new KeyMapping("key.kyrox." + id, InputConstants.UNKNOWN.getValue(), Modules.KEYS);
    }

    protected Module(Category category, String id, String name) {
        this(category, id, name, false);
    }

    /** Switched on and allowed on this server. */
    public final boolean active() {
        return active;
    }

    protected Setting.Bool bool(String key, String label, boolean value) {
        return add(new Setting.Bool(key, label, value));
    }

    protected Setting.Num num(String key, String label, double value, double min, double max, double step) {
        return add(new Setting.Num(key, label, value, min, max, step));
    }

    protected Setting.Text text(String key, String label, String value) {
        return add(new Setting.Text(key, label, value));
    }

    protected Setting.Press press(String key, String label, String caption, Runnable run) {
        return add(new Setting.Press(key, label, caption, run));
    }

    protected Setting.Spot spot(String key, String label) {
        return add(new Setting.Spot(key, label));
    }

    protected Setting.Tool tool(String key, String label) {
        return add(new Setting.Tool(key, label));
    }

    protected Setting.Places places(String key, String label, java.util.function.Consumer<String> go) {
        return add(new Setting.Places(key, label, go));
    }

    protected Setting.Ids ids(String key, String label, boolean blocks, String... values) {
        return add(new Setting.Ids(key, label, blocks, values));
    }

    private <S extends Setting<?>> S add(S setting) {
        settings.add(setting);
        return setting;
    }

    protected void tick(LocalPlayer p) {}

    protected void onEnable(LocalPlayer p) {}

    /** Takes back every change. @param p null after leaving the world */
    protected void onDisable(LocalPlayer p) {}

    /** Key press of an action. */
    protected void run(LocalPlayer p) {}
}
