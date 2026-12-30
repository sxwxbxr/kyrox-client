package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import com.sxwxbxr.kyrox.core.TotemPlan.Step;
import java.util.*;
import org.junit.jupiter.api.Test;

class SmallLogicTest {
    @Test void targets() {
        assertTrue(Kind.HOSTILE.isTarget(false, false));
        assertFalse(Kind.PLAYER.isTarget(false, true));
        assertTrue(Kind.PLAYER.isTarget(true, false));
        assertFalse(Kind.NEUTRAL.isTarget(true, false));
        assertFalse(Kind.PET.isTarget(true, true));
        assertFalse(Kind.VILLAGER.isTarget(true, true));
    }

    @Test void courageFallsAtOnceAndComesBackSlowly() {
        Courage c = new Courage();
        Courage.Kit full = new Courage.Kit(true, 5, true, true), none = new Courage.Kit(false, 0, false, false);
        double v = 0;
        for (int i = 0; i < 2000; i++) v = c.tick(full, 0, 20, 1);
        assertEquals(0.75, v, 1e-6);
        double hurt = c.tick(full, 8, 20, 1);
        assertEquals(0.35, hurt, 0.01);
        assertTrue(c.tick(full, 0, 20, 1) - hurt < 0.0011);
        assertEquals(Courage.UNATTENDED, run(c, full, Courage.UNATTENDED), 1e-6, "limit of unattended mining");
        assertEquals(0.3, c.tick(none, 0, 20, 1), 0.01);
    }

    private static double run(Courage c, Courage.Kit k, double limit) {
        double v = 0;
        for (int i = 0; i < 2000; i++) v = c.tick(k, 0, 20, limit);
        return v;
    }

    /** One text per layer from the floor up, # solid, rows are z, columns x. */
    private static Set<Reach.Cell> reach(int length, String... layers) {
        Reach.World w = new Reach.World() {
            boolean solid(int x, int y, int z) {
                if (y < 0) return true;
                if (y >= layers.length) return y >= 4;
                String[] rows = layers[y].split("/");
                return z < 0 || z >= rows.length || x < 0 || x >= rows[z].length() || rows[z].charAt(x) == '#';
            }
            @Override public boolean free(int x, int y, int z) { return !solid(x, y, z); }
            @Override public boolean carries(int x, int y, int z) { return solid(x, y - 1, z); }
        };
        return Reach.from(w, new Reach.Cell(0, 0, 0), length);
    }

    @Test void enemiesBehindWallsDoNotCountUntilThereIsAWay() {
        String closed = "..#../..#..", gap = "..#../.....";
        assertFalse(reach(8, closed, closed, closed, closed).contains(new Reach.Cell(4, 0, 0)));
        assertTrue(reach(8, gap, gap, gap, gap).contains(new Reach.Cell(4, 0, 0)));
        assertFalse(reach(4, gap, gap, gap, gap).contains(new Reach.Cell(4, 0, 0)), "the way is too long");
        assertTrue(reach(8, closed, ".....", ".....", ".....").contains(new Reach.Cell(4, 0, 0)), "one block is jumped");
        assertFalse(reach(8, closed, closed, ".....", ".....").contains(new Reach.Cell(4, 0, 0)), "two blocks are not");
    }

    @Test void totem() {
        assertEquals(Step.NOTHING, TotemPlan.next(true, true, false, true));
        assertEquals(Step.WEAR, TotemPlan.next(false, true, true, true));
        assertEquals(Step.OFFHAND, TotemPlan.next(false, false, false, true));
        assertEquals(Step.NOTHING, TotemPlan.next(false, false, true, true));
        assertEquals(Step.NOTHING, TotemPlan.next(false, false, false, false));
    }

    @Test void sortSwapsReachTheSortedOrder() {
        List<Integer> slots = new ArrayList<>(Arrays.asList(3, null, 1, 3, null, 2, 0));
        for (int[] s : SortPlan.swaps(slots, Comparator.<Integer>naturalOrder())) Collections.swap(slots, s[0], s[1]);
        assertEquals(Arrays.asList(0, 1, 2, 3, 3, null, null), slots);
        assertTrue(SortPlan.swaps(slots, Comparator.<Integer>naturalOrder()).isEmpty());
    }

    @Test void placesKeepTheNewestFirst() {
        String fortune = ToolChoice.of("minecraft:diamond_pickaxe", java.util.Map.of("minecraft:unbreaking", 3, "minecraft:fortune", 2));
        assertEquals("minecraft:diamond_pickaxe minecraft:fortune=2 minecraft:unbreaking=3", fortune);
        assertEquals(2, ToolChoice.fits(fortune, fortune));
        assertEquals(1, ToolChoice.fits(fortune, "minecraft:diamond_pickaxe"));
        assertEquals(0, ToolChoice.fits(fortune, "minecraft:iron_pickaxe"));
        assertEquals(0, ToolChoice.fits("", "minecraft:iron_pickaxe"));
        var l = new Setting.Places("a", "a", p -> {});
        l.load("1 2 3 overworld, 4 5 6 overworld");
        l.add("7 8 9 the_nether");
        l.add("4 5 6 overworld");
        assertEquals("4 5 6 overworld,7 8 9 the_nether,1 2 3 overworld", l.save());
        l.load("");
        assertTrue(l.value.isEmpty());
    }

    @Test void damagedSettingsKeepTheDefault() {
        var n = new Setting.Num("a", "a", 4, 1, 6, 1);
        n.load("quatsch");
        assertEquals(4, n.value);
        n.load("NaN");
        assertEquals(4, n.value);
        n.load("99");
        assertEquals(6, n.value);
        var ids = new Setting.Ids("b", "b", true, "a:b");
        ids.load("");
        assertEquals(List.of(), ids.value);
        ids.load("a:b, c:d");
        assertEquals("a:b,c:d", ids.save());
    }

    @Test void memoryRisesAtOnceAndFallsSlowly() {
        DamageMemory m = new DamageMemory();
        Damage.Defence none = Damage.Defence.NONE, iron = new Damage.Defence(15, 0, 0, 0);
        assertEquals(-1, m.get("x", none));
        m.learn("x", 4, none, false);
        m.learn("x", 10, none, false);
        assertEquals(10, m.get("x", none), 1e-6);
        m.learn("x", 0, none, false);
        assertEquals(9, m.get("x", none), 1e-6);
        // Learned in good armour, taken off afterwards.
        m.learn("y", Damage.taken(12, iron), iron, false);
        assertEquals(12, m.get("y", none), 1e-6);
        m.learn("z", 6, iron, true);
        assertEquals(6, m.get("z", iron), 1e-9);
        assertEquals(3, Damage.raw(3, new Damage.Defence(0, 0, 0, 5)), 1e-9);
    }
}
