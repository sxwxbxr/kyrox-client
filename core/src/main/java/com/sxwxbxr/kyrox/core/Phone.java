package com.sxwxbxr.kyrox.core;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Short messages to a phone, through a Discord webhook or an ntfy topic. The address is a secret: it appears in no message, log or error. */
public final class Phone {
    public static final int BLUE = 0x2D81FF, GREEN = 0x3FD6B8, YELLOW = 0xFFC14D, RED = 0xFF6259;

    public enum Event {
        STOPPED(YELLOW), DISCONNECTED(RED), DEATH(RED), LOW(YELLOW), FULL(YELLOW), DONE(GREEN);

        public final int color;

        Event(int color) {
            this.color = color;
        }
    }

    /** @param brief what the notification on the phone shows @param facts side by side below the text, in their order */
    public record Note(String brief, String title, String text, int color, Map<String, String> facts, String version, java.time.Instant at) {}

    /** Milliseconds between two messages about the same. */
    static final int PAUSE = 30000;
    private static final int TIMEOUT = 5_000;
    /** The connection that broke is often the one the message needs, so it tries again. Seconds before each attempt. */
    private static final int[] WAITS = {0, 10, 60, 300};

    /** One thread of its own, which never keeps the game from closing. */
    private static final ThreadPoolExecutor SENDER = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(20), r -> {
        Thread t = new Thread(r, "Kyrox phone");
        t.setDaemon(true);
        return t;
    }, new ThreadPoolExecutor.DiscardPolicy());

    static {
        SENDER.allowCoreThreadTimeOut(true);
    }

    private final Map<Event, Long> last = new EnumMap<>(Event.class);

    /** Whether there is something new to tell about this. */
    public boolean due(Event event, long now) {
        Long before = last.get(event);
        if (before != null && now - before < PAUSE) return false;
        last.put(event, now);
        return true;
    }

    /** What is wrong with the address, or null. */
    public static String problem(String address) {
        if (address.trim().isEmpty()) return "ADRESSE FEHLT";
        URI uri = uri(address);
        if (uri == null || uri.getHost() == null || uri.getPath() == null) return "ADRESSE FALSCH";
        if (!"https".equalsIgnoreCase(uri.getScheme())) return "NUR HTTPS";
        return discord(uri) || uri.getPath().matches("/[-_A-Za-z0-9]{1,64}") ? null : "ADRESSE FALSCH";
    }

    private static URI uri(String address) {
        try {
            return URI.create(address.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static boolean discord(URI uri) {
        return uri.getHost().toLowerCase(java.util.Locale.ROOT).matches("(.+\\.)?discord(app)?\\.com") && uri.getPath().startsWith("/api/webhooks/");
    }

    private static String quoted(String text) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c < 32) out.append(' ');
            else out.append(c);
        }
        return out.append('"').toString();
    }

    /** A card in Discord, with the name and the picture of the webhook. @param user Discord id to mention, may be empty */
    static String json(Note note, String user) {
        boolean mention = user.matches("\\d{5,25}");
        StringBuilder fields = new StringBuilder();
        note.facts.forEach((name, value) -> fields.append(fields.length() == 0 ? "" : ",").append("{\"name\":").append(quoted(name)).append(",\"value\":").append(quoted(value)).append(",\"inline\":true}"));
        return "{\"content\":" + quoted((mention ? "<@" + user + "> " : "") + note.brief) + ",\"embeds\":[{\"title\":" + quoted(note.title) + ",\"description\":" + quoted(note.text) + ",\"color\":" + note.color
                + ",\"fields\":[" + fields + "],\"footer\":{\"text\":" + quoted("Kyrox " + note.version) + "},\"timestamp\":" + quoted(note.at.toString()) + "}]"
                + ",\"allowed_mentions\":{\"parse\":[]" + (mention ? ",\"users\":[\"" + user + "\"]" : "") + "}}";
    }

    /** The same in one line, for ntfy. */
    static String plain(Note note) {
        StringBuilder out = new StringBuilder("Kyrox: " + note.brief + ". " + note.text);
        note.facts.forEach((name, value) -> out.append(' ').append(name).append(": ").append(value).append('.'));
        return out.toString();
    }

    /** Returns at once. @param result told on the sending thread how it went, in capitals for a button */
    public static void send(String address, String user, Note note, Consumer<String> result) {
        String problem = problem(address);
        if (problem != null) {
            result.accept(problem);
            return;
        }
        URI uri = uri(address);
        SENDER.execute(() -> deliver(uri, discord(uri) ? json(note, user.trim()) : plain(note), discord(uri), WAITS, result));
    }

    static void deliver(URI uri, String body, boolean json, int[] waits, Consumer<String> result) {
        for (int wait : waits) {
            try {
                Thread.sleep(wait * 1000L);
                int code = post(uri.toURL(), body, json);
                result.accept(code / 100 == 2 ? "ANGEKOMMEN" : "FEHLER " + code);
                // Anything but «too often» and trouble at the other end stays as it is.
                if (code != 429 && code < 500) return;
            } catch (IOException e) {
                // Its message can hold the address.
                result.accept("KEINE VERBINDUNG");
            } catch (InterruptedException e) {
                return;
            } catch (RuntimeException e) {
                result.accept("FEHLER");
                return;
            }
        }
    }

    private static int post(URL url, String body, boolean json) throws IOException {
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        try {
            c.setConnectTimeout(TIMEOUT);
            c.setReadTimeout(TIMEOUT);
            // Elsewhere the address is nobody's business.
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setRequestMethod("POST");
            // Discord refuses the name Java gives itself.
            c.setRequestProperty("User-Agent", "Kyrox-Client");
            c.setRequestProperty("Content-Type", json ? "application/json" : "text/plain; charset=utf-8");
            c.setDoOutput(true);
            try (java.io.OutputStream out = c.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            return c.getResponseCode();
        } finally {
            c.disconnect();
        }
    }
}
