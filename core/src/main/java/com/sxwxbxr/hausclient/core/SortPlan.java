package com.sxwxbxr.hausclient.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public final class SortPlan {
    private SortPlan() {}

    /** Index pairs to swap, in order, until the list is sorted; null (empty slot) goes last. */
    public static <T> List<int[]> swaps(List<T> slots, Comparator<T> order) {
        List<T> now = new ArrayList<>(slots);
        List<T> want = new ArrayList<>(slots);
        want.sort(Comparator.nullsLast(order));
        List<int[]> swaps = new ArrayList<>();
        for (int i = 0; i < now.size(); i++) {
            if (same(now.get(i), want.get(i), order)) continue;
            for (int j = i + 1; j < now.size(); j++) {
                if (!same(now.get(j), want.get(i), order)) continue;
                T moved = now.get(i);
                now.set(i, now.get(j));
                now.set(j, moved);
                swaps.add(new int[] {i, j});
                break;
            }
        }
        return swaps;
    }

    private static <T> boolean same(T a, T b, Comparator<T> order) {
        return a == null || b == null ? Objects.equals(a, b) : order.compare(a, b) == 0;
    }
}
