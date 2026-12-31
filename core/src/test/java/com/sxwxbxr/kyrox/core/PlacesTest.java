package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class PlacesTest {
    @Test void anotherWorldStartsEmpty() {
        var places = new Setting.Places("orte", "Orte", p -> {});
        places.add("1 2 3 overworld");
        places.reset();
        assertEquals(List.of(), places.value);
    }

    @Test void theNewestIsFirstAndOnlyOnce() {
        var places = new Setting.Places("orte", "Orte", p -> {});
        for (String at : new String[] {"1 2 3 overworld", "4 5 6 the_nether", "1 2 3 overworld"}) places.add(at);
        assertEquals("1 2 3 overworld,4 5 6 the_nether", places.save());
    }
}
