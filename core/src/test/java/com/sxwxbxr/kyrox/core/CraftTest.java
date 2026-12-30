package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.sxwxbxr.kyrox.core.Craft.Kind;
import com.sxwxbxr.kyrox.core.Craft.Recipe;
import com.sxwxbxr.kyrox.core.Craft.Rules;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CraftTest {
    private static final String PICK = "iron_pickaxe", STICK_TABLE = "stick:table";
    private static final List<String> NO = List.of(), IRON = List.of("iron"), STICK = List.of("stick"), PLANKS = List.of("oak_planks", "birch_planks"), COBBLE = List.of("cobble");
    private static final List<Recipe> ALL = List.of(
            grid(PICK, 1, 3, IRON, IRON, IRON, NO, STICK, NO, NO, STICK, NO),
            grid("stick", 4, 1, PLANKS, PLANKS),
            grid("oak_planks", 4, 0, List.of("oak_log")),
            grid("birch_planks", 4, 0, List.of("birch_log")),
            grid(Craft.TABLE, 1, 2, PLANKS, PLANKS, PLANKS, PLANKS),
            grid(Craft.FURNACE, 1, 3, COBBLE, COBBLE, COBBLE, COBBLE, NO, COBBLE, COBBLE, COBBLE, COBBLE),
            grid("iron", 9, 0, List.of("iron_block")),
            grid("iron_block", 1, 3, IRON, IRON, IRON, IRON, IRON, IRON, IRON, IRON, IRON),
            new Recipe("iron s", "iron", 1, Kind.SMELT, 1, List.of(List.of("raw_iron"))),
            new Recipe("iron b", "iron", 1, Kind.BLAST, 1, List.of(List.of("raw_iron"))));

    @SafeVarargs private static Recipe grid(String result, int count, int width, List<String>... slots) {
        return new Recipe(result, result, count, Kind.GRID, width, List.of(slots));
    }

    private static Craft.Plan plan(int steps, boolean smelt, boolean makeOven, Map<String, Integer> have) {
        return new Craft(i -> ALL.stream().filter(r -> r.result().equals(i)).toList(), new Rules(steps, smelt, makeOven, List.of(STICK_TABLE, Craft.TABLE),
                Map.of(Craft.FURNACE, Kind.SMELT, "blast", Kind.BLAST), Map.of("coal", 1600, "oak_planks", 300), 0)).plan(PICK, have);
    }

    private static List<String> made(Craft.Plan p) {
        return p.steps().stream().map(s -> s.recipe().result() + " " + s.times()).toList();
    }

    @Test void finishedMaterials() {
        var p = plan(0, false, false, Map.of("iron", 3, "stick", 2, Craft.TABLE, 1, STICK_TABLE, 1));
        assertEquals(List.of(PICK + " 1"), made(p));
        assertEquals(STICK_TABLE, p.bench());
        assertEquals(Map.of("iron", 3, "stick", 2, STICK_TABLE, 1), p.required(PICK));
        assertNull(plan(0, true, true, Map.of("iron", 2, "stick", 2, Craft.TABLE, 1)));
        assertNull(plan(0, false, false, Map.of("iron", 3, "oak_planks", 2, Craft.TABLE, 1)));
    }

    @Test void stepsAreLimited() {
        Map<String, Integer> logs = Map.of("iron", 3, "oak_log", 1, STICK_TABLE, 1);
        assertNull(plan(1, false, false, logs));
        assertEquals(List.of("oak_planks 1", "stick 1", PICK + " 1"), made(plan(2, false, false, logs)));
    }

    @Test void makesTheTableAndLeavesNothingUncounted() {
        // Six planks: four for the table, two for the sticks.
        assertNotNull(plan(1, false, false, Map.of("iron", 3, "oak_planks", 6)));
        assertNull(plan(1, false, false, Map.of("iron", 3, "oak_planks", 5)));
        assertEquals(Map.of("iron", 3, "oak_log", 2), plan(2, false, false, Map.of("iron", 3, "oak_log", 2)).required(PICK));
    }

    @Test void mixesPlanks() {
        var p = plan(1, false, false, Map.of("iron", 3, "oak_planks", 1, "birch_planks", 1, STICK_TABLE, 1));
        assertEquals(List.of("oak_planks", "birch_planks").stream().sorted().toList(), p.steps().get(0).items().stream().sorted().toList());
    }

    @Test void smeltsOnlyWhatIsMissing() {
        Map<String, Integer> have = Map.of("iron", 1, "raw_iron", 5, "stick", 2, STICK_TABLE, 1, Craft.FURNACE, 1, "coal", 3);
        assertNull(plan(1, false, false, have));
        var p = plan(1, true, false, have);
        assertEquals(List.of("iron 2", PICK + " 1"), made(p));
        assertEquals("coal 1", p.fuel() + " " + p.fuelCount());
        assertEquals(Map.of("iron", 1, "raw_iron", 2, "stick", 2, STICK_TABLE, 1, Craft.FURNACE, 1, "coal", 1), p.required(PICK));
    }

    @Test void makesTheOven() {
        Map<String, Integer> have = Map.of("raw_iron", 3, "stick", 2, STICK_TABLE, 1, "cobble", 8, "coal", 1);
        assertNull(plan(1, true, false, have));
        assertEquals(List.of(Craft.FURNACE + " 1", "iron 3", PICK + " 1"), made(plan(1, true, true, have)));
        assertNull(plan(1, true, true, Map.of("raw_iron", 3, "stick", 2, STICK_TABLE, 1, "cobble", 8)), "no fuel");
    }

    @Test void blastFurnaceTakesItsOwnRecipes() {
        var p = plan(1, true, true, Map.of("raw_iron", 3, "stick", 2, STICK_TABLE, 1, "blast", 1, "coal", 1));
        assertEquals("blast", p.oven());
        assertEquals(Kind.BLAST, p.steps().get(0).recipe().kind());
    }

    @Test void loopsEnd() {
        assertNull(plan(5, true, true, Map.of("stick", 2)));
        assertEquals(List.of("iron 1", PICK + " 1"), made(plan(3, false, false, Map.of("iron_block", 1, "stick", 2, STICK_TABLE, 1))));
    }

    @Test void aFinishedOneIsOnlyFetched() {
        assertEquals(Map.of(PICK, 1), plan(0, false, false, Map.of(PICK, 1)).required(PICK));
    }

    @Test void coalBeforeWoodAndWoodIsKept() {
        Map<String, Integer> have = new java.util.HashMap<>(Map.of("raw_iron", 3, "stick", 2, STICK_TABLE, 1, Craft.FURNACE, 1, "coal", 1, "oak_planks", 5));
        assertEquals("coal", craft(4).plan(PICK, have).fuel());
        have.remove("coal");
        assertNull(craft(4).plan(PICK, have));
        have.put("oak_planks", 6);
        assertEquals("oak_planks 2", craft(4).plan(PICK, have).fuel() + " " + craft(4).plan(PICK, have).fuelCount());
    }

    @Test void namesWhatToLookFor() {
        List<String> raw = List.of("coal", "raw_iron");
        assertEquals(Map.of("coal", 1), craft(4).missing(PICK, Map.of("raw_iron", 3, "stick", 2, STICK_TABLE, 1, Craft.FURNACE, 1), raw));
        assertEquals(Map.of("coal", 1, "raw_iron", 3), craft(4).missing(PICK, Map.of("raw_iron", 1, "stick", 2, STICK_TABLE, 1, Craft.FURNACE, 1), raw));
        assertNull(craft(4).missing(PICK, Map.of(), raw), "no wood for the handle");
    }

    private static Craft craft(int wood) {
        return new Craft(i -> ALL.stream().filter(r -> r.result().equals(i)).toList(), new Rules(1, true, true, List.of(STICK_TABLE, Craft.TABLE),
                Map.of(Craft.FURNACE, Kind.SMELT, "blast", Kind.BLAST), Map.of("coal", 1600, "oak_planks", 300), wood));
    }
}
