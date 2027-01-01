package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PhoneTest {
    @Test void onlyKnownAddresses() {
        assertNull(Phone.problem("https://discord.com/api/webhooks/1/abc"));
        assertNull(Phone.problem(" https://ntfy.sh/a_long-topic1 "));
        assertEquals("HTTPS ONLY", Phone.problem("http://ntfy.sh/topic"));
        assertEquals("ADDRESS WRONG", Phone.problem("https://ntfy.sh/"));
        assertEquals("ADDRESS WRONG", Phone.problem("https://discord.com.example.org/api/webhooks/1/abc"));
        assertEquals("ADDRESS MISSING", Phone.problem("  "));
        assertEquals("ADDRESS WRONG", Phone.problem("not an address"));
    }

    @Test void mentionsNobodyElse() {
        String odd = Phone.json(note("a \"b\" \\ @everyone", Map.of()), "me"), mine = Phone.json(note("Tot", Map.of()), "123456");
        assertTrue(odd.startsWith("{\"content\":\"a \\\"b\\\" \\\\ @everyone\",") && odd.endsWith("\"allowed_mentions\":{\"parse\":[]}}"), odd);
        assertTrue(mine.startsWith("{\"content\":\"<@123456> Tot\",") && mine.endsWith("\"allowed_mentions\":{\"parse\":[],\"users\":[\"123456\"]}}"), mine);
    }

    private static Phone.Note note(String brief, Map<String, String> facts) {
        return new Phone.Note(brief, "Titel", "Von: \"Bob\" \\", 255, facts, "1.0", java.time.Instant.EPOCH, null);
    }

    @Test void theCardAndTheLineTellTheSame() {
        Map<String, String> facts = new java.util.LinkedHashMap<>();
        facts.put("Leben", "6 von 20");
        facts.put("Essen", "20");
        assertTrue(Phone.json(note("Tot", facts), "").contains("\"embeds\":[{\"title\":\"Titel\",\"description\":\"Von: \\\"Bob\\\" \\\\\",\"color\":255,\"fields\":[{\"name\":\"Leben\",\"value\":\"6 von 20\",\"inline\":true},"
                + "{\"name\":\"Essen\",\"value\":\"20\",\"inline\":true}],\"footer\":{\"text\":\"Kyrox 1.0\"},\"timestamp\":\"1970-01-01T00:00:00Z\"}]"));
        assertEquals("Kyrox: Tot. Von: \"Bob\" \\ Leben: 6 von 20. Essen: 20.", Phone.plain(note("Tot", facts)));
    }

    @Test void oncePerEventAndPause() {
        Phone p = new Phone();
        assertTrue(p.due(Phone.Event.LOW, 0));
        assertFalse(p.due(Phone.Event.LOW, Phone.PAUSE - 1));
        assertTrue(p.due(Phone.Event.DEATH, 1));
        assertTrue(p.due(Phone.Event.LOW, Phone.PAUSE));
    }

    /** Against a receiver on this computer only: the picture arrives whole, and the words without it when it is refused. */
    @Test void sendsThePicture() throws Exception {
        List<byte[]> got = Collections.synchronizedList(new ArrayList<>());
        List<String> types = Collections.synchronizedList(new ArrayList<>()), said = new ArrayList<>();
        AtomicInteger code = new AtomicInteger(204);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", e -> {
            types.add(e.getRequestHeaders().getFirst("Content-Type"));
            got.add(e.getRequestBody().readAllBytes());
            e.sendResponseHeaders(code.getAndSet(204), -1);
            e.close();
        });
        server.start();
        URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/hook");
        byte[] picture = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 0, (byte) 0xff};
        Phone.Note note = new Phone.Note("Done", "Title", "Text", 1, Map.of("Collected", "4 Diamond"), "1.0", java.time.Instant.EPOCH, picture);
        try {
            Phone.tell(uri, true, "", note, new int[] {0}, said::add);
            String body = new String(got.get(0), StandardCharsets.ISO_8859_1), line = "--" + types.get(0).split("boundary=")[1];
            assertEquals(List.of("ARRIVED"), said);
            assertTrue(body.startsWith(line + "\r\n") && body.endsWith("\r\n" + line + "--\r\n"), body);
            assertTrue(body.contains("name=\"payload_json\"\r\nContent-Type: application/json\r\n\r\n{") && body.contains("\"image\":{\"url\":\"attachment://kyrox.png\"}"), body);
            assertTrue(body.contains("filename=\"kyrox.png\"\r\nContent-Type: image/png\r\n\r\n" + new String(picture, StandardCharsets.ISO_8859_1) + "\r\n" + line), body);
            code.set(413);
            Phone.tell(uri, true, "", note, new int[] {0}, said::add);
            assertEquals(3, got.size());
            assertEquals("application/json", types.get(2));
            assertTrue(new String(got.get(2), StandardCharsets.UTF_8).contains("4 Diamond") && !new String(got.get(2), StandardCharsets.UTF_8).contains("image"));
        } finally {
            server.stop(0);
        }
    }

    /** Against a receiver on this computer only. */
    @Test void arrivesAndTriesAgain() throws Exception {
        List<String> got = Collections.synchronizedList(new ArrayList<>()), said = new ArrayList<>();
        AtomicInteger code = new AtomicInteger(500);
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", e -> {
            got.add(e.getRequestHeaders().getFirst("Content-Type") + " " + new String(e.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            e.sendResponseHeaders(code.getAndSet(204), -1);
            e.close();
        });
        server.start();
        URI uri = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/topic");
        try {
            Phone.deliver(uri, "Gestorben, für dich", false, new int[] {0, 0, 0}, said::add);
            assertEquals(List.of("ERROR 500", "ARRIVED"), said);
            assertEquals("text/plain; charset=utf-8 Gestorben, für dich", got.get(1));
            said.clear();
            code.set(404);
            Phone.deliver(uri, "{}", true, new int[] {0, 0, 0}, said::add);
            assertEquals(List.of("ERROR 404"), said);
        } finally {
            server.stop(0);
        }
        said.clear();
        Phone.deliver(uri, "x", false, new int[] {0}, said::add);
        assertEquals(List.of("NO CONNECTION"), said);
    }
}
