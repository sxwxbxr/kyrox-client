package com.sxwxbxr.kyrox.core;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongFunction;

/** Finds the chunks where the server puts broken blocks back. A late server shows a block again for a moment before it goes for good, so only what is there after a while counts. */
public final class Returned<S> {
    static final long WAIT = 2000;
    private static final int TIMES = 3;

    private record Broken<S>(S state, long chunk, long first, long last) {}

    private final Map<Long, Broken<S>> broken = new HashMap<>();
    private final Map<Long, Integer> times = new HashMap<>();
    /** Read by Baritone's search thread too. */
    private final Set<Long> chunks = ConcurrentHashMap.newKeySet();

    public void broke(long block, long chunk, S state, long now) {
        Broken<S> old = broken.get(block);
        broken.put(block, new Broken<>(state, chunk, old == null || !old.state.equals(state) ? now : old.first, now));
    }

    /** @param there what is at a block now @return whether another chunk is left out from now on */
    public boolean look(LongFunction<S> there, long now) {
        int before = chunks.size();
        broken.entrySet().removeIf(e -> {
            Broken<S> b = e.getValue();
            if (!b.state.equals(there.apply(e.getKey()))) {
                if (now - b.last <= WAIT) return false;
                times.remove(b.chunk);
                chunks.remove(b.chunk);
                return true;
            }
            if (now - b.first <= WAIT) return false;
            if (times.merge(b.chunk, 1, Integer::sum) >= TIMES) chunks.add(b.chunk);
            return true;
        });
        return chunks.size() > before;
    }

    public boolean has(long chunk) {
        return !chunks.isEmpty() && chunks.contains(chunk);
    }

    public boolean any() {
        return !chunks.isEmpty();
    }

    public void clear() {
        broken.clear();
        times.clear();
        chunks.clear();
    }
}
