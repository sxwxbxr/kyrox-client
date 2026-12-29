package com.sxwxbxr.hausclient;

import com.sxwxbxr.hausclient.core.ServerLock;
import com.sxwxbxr.hausclient.core.Setting;
import com.sxwxbxr.hausclient.modules.Render;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.neoforged.fml.loading.FMLPaths;

/** All modules, their tick, the server lock and the settings file. */
public final class Modules {
    static final KeyMapping.Category KEYS = new KeyMapping.Category(Identifier.fromNamespaceAndPath("hausclient", "main"));
    static final Path FILE = FMLPaths.CONFIGDIR.get().resolve("hausclient.properties");

    public static final Render.Xray XRAY = new Render.Xray();
    public static final Render.Esp ESP = new Render.Esp();
    public static final Render.Fullbright FULLBRIGHT = new Render.Fullbright();

    public static final List<Module> ALL = List.of(
            XRAY, ESP, FULLBRIGHT
    );

    private static Connection checked;
    private static boolean allowed;

    private Modules() {}

    /** Own world or own server, decided once per connection from the address that is really connected. */
    public static boolean allowed() {
        var listener = Minecraft.getInstance().getConnection();
        Connection now = listener == null ? null : listener.getConnection();
        if (now != checked) {
            checked = now;
            allowed = now != null && ServerLock.allowed(now.isMemoryConnection(), now.getRemoteAddress());
        }
        return allowed;
    }

    static void tick(LocalPlayer p) {
        boolean ok = p != null && allowed();
        for (Module m : ALL) {
            while (m.key.consumeClick()) if (p != null) pressed(m, p, ok);
            try {
                boolean on = ok && m.enabled.value && !m.action;
                if (on != m.active) {
                    m.active = on;
                    if (on) m.onEnable(p);
                    else m.onDisable(p);
                }
                if (on) m.tick(p);
            } catch (RuntimeException | LinkageError e) {
                Hausclient.LOG.error("{} switched off after an error", m.id, e);
                m.enabled.value = false;
                message(p, m.name + " nach einem Fehler ausgeschaltet, siehe Log");
            }
        }
    }

    private static void pressed(Module m, LocalPlayer p, boolean ok) {
        if (!ok) {
            message(p, "Hausclient ist auf diesem Server gesperrt");
        } else if (m.action) {
            m.run(p);
        } else {
            m.enabled.value = !m.enabled.value;
            message(p, m.name + (m.enabled.value ? " an" : " aus"));
            save();
        }
    }

    public static void message(LocalPlayer p, String text) {
        if (p != null) p.sendOverlayMessage(Component.literal(text));
    }

    static void load() {
        Properties stored = read(FILE);
        for (Module m : ALL) {
            m.enabled.load(stored.getProperty(m.id + ".an"));
            for (Setting<?> s : m.settings) s.load(stored.getProperty(m.id + "." + s.key));
        }
    }

    static void save() {
        Properties out = new Properties();
        for (Module m : ALL) {
            out.setProperty(m.id + ".an", m.enabled.save());
            for (Setting<?> s : m.settings) out.setProperty(m.id + "." + s.key, s.save());
        }
        write(FILE, out);
    }

    public static Properties read(Path file) {
        Properties out = new Properties();
        if (Files.exists(file)) {
            try (var in = Files.newBufferedReader(file)) {
                out.load(in);
            } catch (IOException | IllegalArgumentException e) {
                Hausclient.LOG.warn("Cannot read {}", file, e);
            }
        }
        return out;
    }

    public static void write(Path file, Properties values) {
        try (var out = Files.newBufferedWriter(file)) {
            values.store(out, "Hausclient");
        } catch (IOException e) {
            Hausclient.LOG.warn("Cannot write {}", file, e);
        }
    }
}
