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
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class PhoneTest {
    @Test void onlyKnownAddresses() {
        assertNull(Phone.problem("https://discord.com/api/webhooks/1/abc"));
        assertNull(Phone.problem(" https://ntfy.sh/a_long-topic1 "));
        assertEquals("NUR HTTPS", Phone.problem("http://ntfy.sh/topic"));
        assertEquals("ADRESSE FALSCH", Phone.problem("https://ntfy.sh/"));
        assertEquals("ADRESSE FALSCH", Phone.problem("https://discord.com.example.org/api/webhooks/1/abc"));
        assertEquals("ADRESSE FEHLT", Phone.problem("  "));
        assertEquals("ADRESSE FALSCH", Phone.problem("not an address"));
    }

    @Test void mentionsNobodyElse() {
        assertEquals("{\"content\":\"a \\\"b\\\" \\\\ @everyone\",\"allowed_mentions\":{\"parse\":[]}}", Phone.json("a \"b\" \\ @everyone", "me"));
        assertEquals("{\"content\":\"<@123456> Tot\",\"allowed_mentions\":{\"parse\":[],\"users\":[\"123456\"]}}", Phone.json("Tot", "123456"));
    }

    @Test void oncePerEventAndPause() {
        Phone p = new Phone();
        assertTrue(p.due(Phone.Event.LOW, 0));
        assertFalse(p.due(Phone.Event.LOW, Phone.PAUSE - 1));
        assertTrue(p.due(Phone.Event.DEATH, 1));
        assertTrue(p.due(Phone.Event.LOW, Phone.PAUSE));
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
            assertEquals(List.of("FEHLER 500", "ANGEKOMMEN"), said);
            assertEquals("text/plain; charset=utf-8 Gestorben, für dich", got.get(1));
            said.clear();
            code.set(404);
            Phone.deliver(uri, "{}", true, new int[] {0, 0, 0}, said::add);
            assertEquals(List.of("FEHLER 404"), said);
        } finally {
            server.stop(0);
        }
        said.clear();
        Phone.deliver(uri, "x", false, new int[] {0}, said::add);
        assertEquals(List.of("KEINE VERBINDUNG"), said);
    }
}
