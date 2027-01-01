package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StockTest {
    private static String name(String id) {
        return id.equals("minecraft:bread") ? "Brot" : id;
    }

    @Test void findsByNameOrIdAndTheMostFirst() {
        Stock s = new Stock();
        s.put("1 2 3 overworld", Map.of("minecraft:bread", 5, "minecraft:stone", 9));
        s.put("4 5 6 overworld", Map.of("minecraft:bread", 64));
        assertEquals(List.of("4 5 6 overworld · 64 Brot", "1 2 3 overworld · 5 Brot"), s.find("bro", StockTest::name, 5));
        assertEquals(1, s.find("STONE", StockTest::name, 5).size());
        assertEquals(1, s.find("brot", StockTest::name, 1).size());
        assertTrue(s.find(" ", StockTest::name, 5).isEmpty());
    }

    @Test void survivesSavingAndForgetsWhatIsGone() {
        Stock s = new Stock(), t = new Stock();
        s.put("1 2 3 overworld", Map.of("minecraft:bread", 5));
        s.put("4 5 6 overworld", Map.of("minecraft:bread", 6));
        s.put("4 5 6 overworld", Map.of());
        var saved = s.save();
        saved.setProperty("damaged", "x");
        t.load(saved);
        assertEquals(s.find("bread", StockTest::name, 5), t.find("bread", StockTest::name, 5));
        assertTrue(t.knows("4 5 6 overworld"));
        assertFalse(t.knows("7 8 9 overworld"));
        s.put("7 8 9 overworld", Map.of("minecraft:stone" + Stock.OWN, 1, "minecraft:bread", 2));
        assertEquals(Map.of("minecraft:bread", 7), s.total(List.of("1 2 3 overworld", "7 8 9 overworld", "nowhere")));
        t.keep(p -> false);
        assertTrue(t.find("bread", StockTest::name, 5).isEmpty());
    }
}
