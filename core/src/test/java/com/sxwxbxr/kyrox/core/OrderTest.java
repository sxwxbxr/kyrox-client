package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OrderTest {
    private final Map<String, List<Order.Recipe>> book = new HashMap<>();
    private final Set<String> machines = new HashSet<>(Set.of("table", "oven"));
    private final Map<String, Double> wild = new HashMap<>(Map.of("raw", 10.0, "log", 10.0));

    /** in: "3 ingot", alternatives "1 a|b" */
    private void recipe(String result, int count, String machine, String... in) {
        List<Order.Input> list = new ArrayList<>();
        for (String i : in) list.add(new Order.Input(List.of(i.split(" ")[1].split("\\|")), Integer.parseInt(i.split(" ")[0])));
        book.computeIfAbsent(result, k -> new ArrayList<>()).add(new Order.Recipe(result, count, machine, list));
    }

    private Order.Plan plan(String target, long n, Map<String, Integer> have) {
        return new Order(i -> book.getOrDefault(i, List.of()), machines::contains, i -> wild.getOrDefault(i, 0.0)).plan(target, n, have);
    }

    private void iron() {
        recipe("ingot", 9, "table", "1 block");
        recipe("block", 1, "table", "9 ingot");
        recipe("ingot", 1, "oven", "1 raw");
        recipe("raw", 9, "table", "1 rawblock");
        recipe("rawblock", 1, "table", "9 raw");
        recipe("plank", 4, "table", "1 log");
        recipe("stick", 4, "table", "2 plank");
        recipe("pick", 1, "table", "3 ingot", "2 stick");
    }

    @Test void makesEverythingInOrderFromWhatIsGathered() {
        iron();
        Order.Plan p = plan("pick", 2, Map.of());
        assertEquals(Map.of("raw", 6L, "log", 1L), p.missing());
        assertEquals("pick", p.steps().get(p.steps().size() - 1).result());
        Set<String> made = new HashSet<>(p.missing().keySet());
        for (Order.Step s : p.steps()) {
            assertTrue(made.containsAll(s.uses().keySet()), s.toString());
            made.add(s.result());
        }
        assertTrue(p.machines().isEmpty());
    }

    @Test void whatTheTableNeedsComesFirst() {
        iron();
        recipe("bench", 1, "pocket", "4 plank");
        machines.add("pocket");
        recipe("all", 1, "table", "1 pick", "1 bench");
        List<Order.Step> steps = Order.toolsFirst(plan("all", 1, Map.of()).steps(), List.of("bench"));
        List<String> made = steps.stream().map(Order.Step::result).toList();
        assertEquals(plan("all", 1, Map.of()).steps().size(), made.size());
        assertEquals(List.of("plank", "bench"), made.subList(0, 2));
        assertEquals("all", made.get(made.size() - 1));
    }

    @Test void stockGoesFirstAndOnlyTheRestIsMade() {
        iron();
        Order.Plan p = plan("pick", 1, Map.of("ingot", 2, "stick", 5));
        assertEquals(Map.of("ingot", 2L, "stick", 2L), p.taken());
        assertEquals(Map.of("raw", 1L), p.missing());
        assertEquals(Map.of("pick", 1L), plan("pick", 1, Map.of("pick", 1)).taken());
        assertEquals(Map.of("block", 1L, "stick", 2L), plan("pick", 1, Map.of("block", 1, "stick", 2)).taken());
    }

    @Test void circlesEnd() {
        recipe("a", 9, "table", "1 b");
        recipe("b", 1, "table", "9 a");
        assertEquals(Map.of("a", 5L), plan("a", 5, Map.of()).missing());
        recipe("c", 1, "table", "1 a");
        assertEquals(1, plan("c", 1, Map.of()).missing().size());
        assertEquals(Map.of("x", 3L), plan("x", 3, Map.of()).missing());
    }

    @Test void machinesThatStandReadyGoFirst() {
        recipe("dust", 2, "crusher", "1 raw");
        recipe("dust", 1, "table", "1 raw");
        Order.Plan p = plan("dust", 4, Map.of());
        assertEquals("table", p.steps().get(0).machine());
        machines.add("crusher");
        p = plan("dust", 4, Map.of());
        assertEquals(Map.of("raw", 2L), p.missing());
        recipe("plate", 1, "press", "1 dust");
        assertEquals(Set.of("press"), plan("plate", 1, Map.of()).machines());
    }

    /** What two recipes need is counted together, and the same stock is not used twice. */
    @Test void sharedPartsAreAddedUp() {
        iron();
        recipe("tool", 1, "table", "1 pick", "3 ingot", "1 stick");
        Order.Plan p = plan("tool", 1, Map.of("ingot", 4));
        assertEquals(Map.of("ingot", 4L), p.taken());
        assertEquals(Map.of("raw", 2L, "log", 1L), p.missing());
        assertEquals(1, p.steps().stream().filter(s -> s.result().equals("stick")).count());
    }

    @Test void takesTheAlternativeThatIsThere() {
        recipe("chest", 1, "table", "8 oak|birch");
        assertEquals(Map.of("birch", 8L), plan("chest", 1, Map.of("birch", 8)).taken());
        assertEquals(Map.of("birch", 8L), plan("chest", 1, Map.of("birch", 9, "oak", 2)).taken());
    }

    /** A recipe without material is an order; the stock still goes first. */
    @Test void ordersBeforeItMakes() {
        machines.add("network");
        recipe("oak", 1, "network");
        recipe("birch", 4, "table", "1 log");
        recipe("chest", 1, "table", "8 oak|birch");
        Order.Plan p = plan("chest", 1, Map.of("oak", 3));
        assertEquals(Map.of("oak", 3L), p.taken());
        assertEquals(Map.of(), p.missing());
        assertEquals(new Order.Step("oak", 5, "network", Map.of(), 5), p.steps().get(0));
    }

    @Test void anInfuserTakesTheItemForItsChemical() {
        machines.addAll(Set.of("infuser", ""));
        recipe("gas", 80, "", "1 dust");
        recipe("alloy", 1, "infuser", "1 ingot", "10 gas");
        recipe("steel", 1, "infuser", "1 alloy", "50 gas");
        List<Order.Step> all = Order.infuse(plan("steel", 2, Map.of("dust", 9, "ingot", 9)).steps(), "infuser", "");
        // 20 of the chemical are one dust with 60 left, the 100 after that only need one more.
        assertEquals(List.of(new Order.Step("alloy", 2, "infuser", Map.of("ingot", 2L, "dust", 1L), 2), new Order.Step("steel", 2, "infuser", Map.of("alloy", 2L, "dust", 1L), 2)), all);
        assertEquals(List.of("ingot", "dust"), List.copyOf(all.get(0).uses().keySet()));
        // What is left in the machine is enough for the second one.
        recipe("plating", 1, "infuser", "1 alloy", "10 gas");
        assertEquals(List.of(Map.of("ingot", 2L, "dust", 1L), Map.of("alloy", 2L, "dust", 0L)), Order.infuse(plan("plating", 2, Map.of("dust", 9, "ingot", 9)).steps(), "infuser", "").stream().map(Order.Step::uses).toList());
        // Another machine takes the chemical in another way.
        recipe("plate", 1, "press", "1 ingot", "10 gas");
        machines.add("press");
        List<Order.Step> other = plan("plate", 1, Map.of("dust", 9, "ingot", 9)).steps();
        assertEquals(other, Order.infuse(other, "infuser", ""));
    }

    @Test void someOfTheStorageStays() {
        assertEquals(80, Order.usable(100, 20));
        assertEquals(0, Order.usable(1, 20));
        assertEquals(1, Order.usable(1, 0));
    }

    @Test void aHugeBookEndsInTime() {
        for (int i = 0; i < 30000; i++) recipe("i" + i, 1, "table", "1 i" + (i * 7L + 1) % 30000, "2 i" + (i * 13L + 5) % 30000);
        assertTimeout(java.time.Duration.ofSeconds(5), () -> plan("i0", 64, Map.of("i8", 3)));
    }

    @Test
    void everySlotOfAFactoryGetsWholeGoes() {
        assertEquals(3, Order.share(6, 2, 3, 64));
        assertEquals(3, Order.share(18, 6, 9, 64));
        assertEquals(6, Order.share(12, 4, 3, 64));
        assertEquals(11, Order.share(96, 96, 9, 64));
        assertEquals(63, Order.share(300, 100, 1, 64));
        assertEquals(15, Order.share(300, 100, 1, 16));
    }
}
