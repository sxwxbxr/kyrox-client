package com.sxwxbxr.kyrox.core;

/** A box of blocks in one dimension, both corners belong to it. */
public record Zone(int x1, int y1, int z1, int x2, int y2, int z2, String dimension) {
    /** One place as "x y z dimension", null when damaged. */
    public record Spot(int x, int y, int z, String dimension) {
        public static Spot read(String text) {
            String[] n = text.trim().split("\\s+");
            if (n.length != 4) return null;
            try {
                return new Spot(Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2]), n[3]);
            } catch (NumberFormatException e) {
                return null;
            }
        }

        /** Written by hand: three numbers, with commas or without, and maybe a dimension. @param dimension when none is written */
        public static Spot typed(String text, String dimension) {
            String t = text.replace(',', ' ').trim();
            Spot full = read(t);
            return full != null ? full : read(t + " " + dimension);
        }

        @Override public String toString() {
            return x + " " + y + " " + z + " " + dimension;
        }
    }

    /** @return null while a corner is missing or they lie in different dimensions */
    public static Zone between(String a, String b) {
        Spot p = Spot.read(a), q = Spot.read(b);
        if (p == null || q == null || !p.dimension.equals(q.dimension)) return null;
        return new Zone(Math.min(p.x, q.x), Math.min(p.y, q.y), Math.min(p.z, q.z), Math.max(p.x, q.x), Math.max(p.y, q.y), Math.max(p.z, q.z), p.dimension);
    }

    /** What {@link #toString} wrote, null when damaged. */
    public static Zone read(String text) {
        String[] n = text.split(" ");
        try {
            return n.length != 7 ? null : new Zone(Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2]), Integer.parseInt(n[3]), Integer.parseInt(n[4]), Integer.parseInt(n[5]), n[6]);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override public String toString() {
        return x1 + " " + y1 + " " + z1 + " " + x2 + " " + y2 + " " + z2 + " " + dimension;
    }

    /** Both corners were marked on about the same floor, so they tell nothing about the height. */
    public boolean flat() {
        return y2 - y1 < 3;
    }

    /** Nobody can stand where a chest is, and those above each other are marked from the floor: three blocks above the lower mark, but not into the next storey. */
    public Zone room() {
        return grow(1, 1, Math.max(1, 3 - (y2 - y1)));
    }

    public Zone grow(int side, int down, int up) {
        return new Zone(x1 - side, y1 - down, z1 - side, x2 + side, y2 + up, z2 + side, dimension);
    }

    public boolean contains(int x, int y, int z) {
        return x >= x1 && x <= x2 && y >= y1 && y <= y2 && z >= z1 && z <= z2;
    }

    public boolean contains(Spot s) {
        return s.dimension.equals(dimension) && contains(s.x, s.y, s.z);
    }

    public boolean overlaps(Zone o) {
        return o.dimension.equals(dimension) && x1 <= o.x2 && o.x1 <= x2 && y1 <= o.y2 && o.y1 <= y2 && z1 <= o.z2 && o.z1 <= z2;
    }

    /** One box around each bunch of places; up to one block between two of them, like the water of a field, keeps them together. */
    public static java.util.List<Zone> groups(java.util.Collection<Spot> places) {
        var left = new java.util.LinkedHashSet<>(places);
        var out = new java.util.ArrayList<Zone>();
        while (!left.isEmpty()) {
            var next = new java.util.ArrayDeque<Spot>();
            next.add(left.iterator().next());
            left.remove(next.peek());
            Zone box = null;
            while (!next.isEmpty()) {
                Spot s = next.poll();
                box = box == null ? new Zone(s.x, s.y, s.z, s.x, s.y, s.z, s.dimension)
                        : new Zone(Math.min(box.x1, s.x), Math.min(box.y1, s.y), Math.min(box.z1, s.z), Math.max(box.x2, s.x), Math.max(box.y2, s.y), Math.max(box.z2, s.z), s.dimension);
                for (int x = -2; x <= 2; x++) for (int y = -1; y <= 1; y++) for (int z = -2; z <= 2; z++) {
                    Spot near = new Spot(s.x + x, s.y + y, s.z + z, s.dimension);
                    if (left.remove(near)) next.add(near);
                }
            }
            out.add(box);
        }
        return out;
    }

    public long blocks() {
        return (long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1);
    }

    public String size() {
        return (x2 - x1 + 1) + " x " + (y2 - y1 + 1) + " x " + (z2 - z1 + 1);
    }
}
