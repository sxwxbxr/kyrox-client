package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ReturnedTest {
    private final Map<Long, String> world = new HashMap<>();
    private final Returned<String> r = new Returned<>();
    private long now;

    private boolean run(long until) {
        boolean closed = false;
        for (; now <= until; now += 50) closed |= r.look(b -> world.getOrDefault(b, "air"), now);
        return closed;
    }

    private void dig(long block) {
        world.put(block, "air");
        r.broke(block, 7, "ore", now);
    }

    @Test void aLateServerIsNoForeignLand() {
        for (long b = 0; b < 20; b++) {
            dig(b);
            run(now + 200);
            world.put(b, "ore");
            run(now + 400);
            world.put(b, "air");
            assertFalse(run(now + 300));
        }
        run(now + 3000);
        assertFalse(r.any());
    }

    @Test void blocksThatStayAreForeignLand() {
        for (long b = 0; b < 3; b++) {
            dig(b);
            world.put(b, "ore");
            run(now + 2100);
        }
        assertTrue(r.has(7));
        assertFalse(r.has(8));
    }

    @Test void diggingTheSameBlockAgainAndAgainCountsToo() {
        boolean closed = false;
        for (int i = 0; i < 20 && !closed; i++) {
            dig(1);
            closed = run(now + 100);
            world.put(1L, "ore");
            closed |= run(now + 600);
        }
        assertTrue(closed && now < 12000, "after " + now);
    }

    @Test void oneBlockGoneForGoodStartsAnew() {
        for (long b = 0; b < 6; b++) {
            dig(b);
            if (b % 3 != 2) world.put(b, "ore");
            run(now + 2200);
        }
        assertFalse(r.any());
    }

    @Test void aChunkOpensAgainWhenABlockStaysAway() {
        blocksThatStayAreForeignLand();
        dig(9);
        run(now + 2200);
        assertFalse(r.any());
    }
}
