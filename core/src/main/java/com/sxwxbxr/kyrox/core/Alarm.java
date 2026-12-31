package com.sxwxbxr.kyrox.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Warns once when something turns bad, not all the time while it stays so. */
public final class Alarm {
    /** Milliseconds before the same warning can come again, for what goes back and forth. */
    static final long GAP = 30_000;

    private final Set<String> bad = new HashSet<>();
    private final Map<String, Long> said = new HashMap<>();

    public boolean due(String what, boolean isBad, long now) {
        if (!isBad) {
            bad.remove(what);
            return false;
        }
        if (!bad.add(what)) return false;
        Long last = said.get(what);
        if (last != null && now - last < GAP) return false;
        said.put(what, now);
        return true;
    }
}
