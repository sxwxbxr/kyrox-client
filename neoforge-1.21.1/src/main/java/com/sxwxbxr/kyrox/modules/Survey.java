package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Flood;
import com.sxwxbxr.kyrox.core.Zone;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/** Finds by itself what stands in the marked base, where a way leads out, and what nobody gets to. */
public final class Survey {
    /** LINK is a storage that the network already shows, see External Storage. */
    public enum Kind {
        NETWORK("Refined Storage"), MACHINES("Machines"), CHESTS("Chests"), FIELD("Field"), TABLE("Crafting Table and Furnace"), LINK("");

        public final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    public record Found(BlockPos at, Kind kind, Block block) {}

    private static final long BUDGET_NANOS = 1_000_000;
    /** Ticks between two rounds, places of the way per tick, blocks around the base in which a way out is looked for. */
    private static final int REST = 100, PLACES = 300, AROUND = 12;

    private final Map<Block, Kind> kinds = new IdentityHashMap<>();
    private final Map<Long, List<Found>> sections = new HashMap<>();
    private List<Found> all = List.of();
    private Zone zone;
    private final ArrayDeque<Long> queue = new ArrayDeque<>();
    private int rest;
    private boolean changed, gaps, complete;
    /** Sections seen at least once; a large base is never in sight as a whole. */
    private final Set<Long> seen = new HashSet<>();
    private Flood flood, ways;
    private BlockPos exit, roofed;

    /** Into another world. */
    void load() {
        sections.clear();
        queue.clear();
        flood = ways = null;
        exit = null;
        seen.clear();
        rest = 0;
        Properties kept = Modules.kept("basis");
        complete = kept.containsKey("seen");
        zone = Zone.read(kept.getProperty("zone", ""));
        for (String key : kept.stringPropertyNames()) {
            String[] n = kept.getProperty(key).split(" ");
            try {
                if (key.equals("exit")) exit = new BlockPos(Integer.parseInt(n[0]), Integer.parseInt(n[1]), Integer.parseInt(n[2]));
                else if (key.startsWith("b")) {
                    BlockPos at = new BlockPos(Integer.parseInt(n[1]), Integer.parseInt(n[2]), Integer.parseInt(n[3]));
                    sections.computeIfAbsent(SectionPos.asLong(at), k -> new ArrayList<>()).add(new Found(at, Kind.valueOf(n[0]), BuiltInRegistries.BLOCK.get(ResourceLocation.parse(n[4]))));
                }
            } catch (RuntimeException e) {
                Kyrox.LOG.warn("Not a place of the base: {}", kept.getProperty(key));
            }
        }
        collect();
    }

    private void save() {
        Properties out = new Properties();
        if (zone != null) out.setProperty("zone", zone.toString());
        if (complete) out.setProperty("seen", "true");
        if (exit != null) out.setProperty("exit", exit.getX() + " " + exit.getY() + " " + exit.getZ());
        int i = 0;
        for (List<Found> s : sections.values()) for (Found f : s)
            out.setProperty("b" + i++, f.kind + " " + f.at.getX() + " " + f.at.getY() + " " + f.at.getZ() + " " + BuiltInRegistries.BLOCK.getKey(f.block));
        Modules.keep("basis", out);
    }

    private void collect() {
        all = sections.values().stream().flatMap(List::stream).toList();
    }

    /** At once a new round. */
    public void hurry() {
        rest = 0;
    }

    /** Every tick. @param now the marked base with its walls, null without one */
    void tick(LocalPlayer p, Zone now) {
        if (!java.util.Objects.equals(now, zone)) {
            zone = now;
            sections.clear();
            queue.clear();
            collect();
            flood = ways = null;
            exit = null;
            complete = false;
            seen.clear();
            rest = 0;
            save();
        }
        if (zone == null || !zone.dimension().equals(p.level().dimension().location().getPath())) return;
        if (flood != null) {
            if (flood.step(PLACES)) walked(p);
            return;
        }
        if (queue.isEmpty()) {
            if (rest-- > 0) return;
            gaps = false;
            for (int y = zone.y1() >> 4; y <= zone.y2() >> 4; y++) for (int x = zone.x1() >> 4; x <= zone.x2() >> 4; x++) for (int z = zone.z1() >> 4; z <= zone.z2() >> 4; z++) queue.add(SectionPos.asLong(x, y, z));
        }
        long end = System.nanoTime() + BUDGET_NANOS;
        while (!queue.isEmpty() && System.nanoTime() < end) look(p.level(), queue.poll());
        if (!queue.isEmpty()) return;
        rest = REST;
        if (!complete && seen.size() >= sections()) complete = changed = true;
        if (changed) {
            changed = false;
            collect();
            save();
        }
        walk(p);
    }

    private int sections() {
        return ((zone.x2() >> 4) - (zone.x1() >> 4) + 1) * ((zone.y2() >> 4) - (zone.y1() >> 4) + 1) * ((zone.z2() >> 4) - (zone.z1() >> 4) + 1);
    }

    private void look(Level level, long at) {
        int sx = SectionPos.x(at), sy = SectionPos.y(at), sz = SectionPos.z(at);
        LevelChunk chunk = level.getChunkSource().getChunkNow(sx, sz);
        if (chunk == null) {
            gaps = true;
            return;
        }
        seen.add(at);
        int i = chunk.getSectionIndexFromSectionY(sy);
        List<Found> out = new ArrayList<>();
        if (i >= 0 && i < chunk.getSectionsCount()) {
            LevelChunkSection s = chunk.getSection(i);
            if (!s.hasOnlyAir() && s.maybeHas(state -> kind(state) != null))
                for (BlockPos b : BlockPos.betweenClosed(Math.max(zone.x1(), sx << 4), Math.max(zone.y1(), sy << 4), Math.max(zone.z1(), sz << 4), Math.min(zone.x2(), (sx << 4) + 15), Math.min(zone.y2(), (sy << 4) + 15), Math.min(zone.z2(), (sz << 4) + 15))) {
                    BlockState state = s.getBlockState(b.getX() & 15, b.getY() & 15, b.getZ() & 15);
                    Kind kind = kind(state);
                    if (kind == null) continue;
                    BlockPos where = b.immutable();
                    if (kind == Kind.LINK) {
                        Direction side = facing(state);
                        if (side == null) continue;
                        where = whole(level, where.relative(side));
                    } else if ((kind == Kind.CHESTS || kind == Kind.NETWORK) && !Home.storage(level.getBlockEntity(where)) || !whole(level, where).equals(where)) continue;
                    Found found = new Found(where, kind, state.getBlock());
                    if (kind == Kind.LINK || inside(level, where, sections.getOrDefault(at, List.of()).contains(found))) out.add(found);
                }
        }
        if (out.equals(sections.getOrDefault(at, List.of()))) return;
        changed = true;
        if (out.isEmpty()) sections.remove(at);
        else sections.put(at, out);
    }

    /**
     * Within the corners, or lining the walls: who marks from inside stands in front of what is there. Behind a wall
     * it may belong to somebody else. @param before what counts while the block in front of it is out of sight
     */
    private boolean inside(Level level, BlockPos at, boolean before) {
        BlockPos front = new BlockPos(Math.clamp(at.getX(), zone.x1() + 1, zone.x2() - 1), at.getY(), Math.clamp(at.getZ(), zone.z1() + 1, zone.z2() - 1));
        if (front.equals(at)) return true;
        return level.getChunkSource().getChunkNow(front.getX() >> 4, front.getZ() >> 4) == null ? before : !level.getBlockState(front).isCollisionShapeFullBlock(level, front);
    }

    private static Direction facing(BlockState s) {
        for (var e : s.getValues().entrySet()) if (e.getKey().getName().equals("direction") && e.getValue() instanceof Direction d) return d;
        return null;
    }

    /** A large chest is one storage: the place of its left half stands for both. */
    static BlockPos whole(Level level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return s.getBlock() instanceof ChestBlock && s.hasProperty(ChestBlock.TYPE) && s.getValue(ChestBlock.TYPE) == ChestType.RIGHT ? at.relative(ChestBlock.getConnectedDirection(s)) : at;
    }

    private Kind kind(BlockState s) {
        return kinds.computeIfAbsent(s.getBlock(), Survey::sort);
    }

    private static Kind sort(Block b) {
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
        if (id.getNamespace().equals("refinedstorage")) return id.getPath().matches("(\\w+_)?external_storage") ? Kind.LINK : id.getPath().matches("(\\w+_)?grid") ? Kind.NETWORK : null;
        if (Procure.operated(id.toString())) return Kind.MACHINES;
        if (b instanceof CraftingTableBlock || b == Blocks.FURNACE) return Kind.TABLE;
        if (Items.AutoFarm.plant(b.defaultBlockState())) return Kind.FIELD;
        return b instanceof ChestBlock || b == Blocks.BARREL || id.getNamespace().equals("sophisticatedstorage") && b instanceof EntityBlock ? Kind.CHESTS : null;
    }

    // ---- The ways

    private void walk(LocalPlayer p) {
        Level level = p.level();
        roofed = null;
        flood = new Flood(new Flood.Ground() {
            private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();

            private double top(int x, int y, int z) {
                return level.getBlockState(at.set(x, y, z)).getCollisionShape(level, at).max(Direction.Axis.Y);
            }

            @Override public boolean fits(int x, int y, int z) {
                BlockState s = level.getBlockState(at.set(x, y, z));
                if (s.getBlock() instanceof FenceGateBlock || s.getBlock() instanceof DoorBlock d && d.type().canOpenByHand()) return true;
                return !s.getFluidState().is(FluidTags.LAVA) && s.getCollisionShape(level, at).max(Direction.Axis.Y) <= 0.2;
            }

            @Override public boolean holds(int x, int y, int z) {
                if (climbs(x, y, z) || level.getFluidState(at.set(x, y, z)).is(FluidTags.WATER)) return true;
                // Nobody steps onto a fence.
                double top = top(x, y - 1, z);
                return top > 0.2 && top <= 1;
            }

            @Override public boolean climbs(int x, int y, int z) {
                return level.getBlockState(at.set(x, y, z)).is(BlockTags.CLIMBABLE);
            }

            @Override public boolean exit(int x, int y, int z) {
                if (zone.grow(1, 0, 0).contains(x, zone.y1(), z) || !level.getFluidState(at.set(x, y, z)).isEmpty() || climbs(x, y, z)) return false;
                if (level.canSeeSky(at.set(x, y, z))) return true;
                if (roofed == null) roofed = new BlockPos(x, y, z);
                return false;
            }
        }, zone.grow(AROUND, 4, 4));
        BlockPos here = p.blockPosition();
        if (zone.contains(here.getX(), here.getY(), here.getZ())) for (int y = 1; y >= -FALL; y--) flood.from(here.getX(), here.getY() + y, here.getZ());
        else Stream.of(Kind.NETWORK, Kind.CHESTS, Kind.TABLE, Kind.MACHINES).flatMap(k -> all.stream().filter(f -> f.kind == k)).findFirst()
                .ifPresent(f -> BlockPos.betweenClosed(f.at.offset(-1, -2, -1), f.at.offset(1, 1, 1)).forEach(b -> flood.from(b.getX(), b.getY(), b.getZ())));
    }

    private static final int FALL = 4;

    private void walked(LocalPlayer p) {
        Flood done = flood;
        flood = null;
        if (done.size() == 0) return;
        ways = done;
        // The old one stays as long as it can be reached, or the place would wander.
        if (exit != null && done.reached(exit.getX(), exit.getY(), exit.getZ())) return;
        int[] to = done.exit();
        BlockPos next = to != null ? new BlockPos(to[0], to[1], to[2]) : roofed;
        // Beyond what is loaded there may be a way.
        if (next == null && gaps || java.util.Objects.equals(next, exit)) return;
        exit = next;
        Kyrox.LOG.info("Way out of the base: {}, {} places reached", exit == null ? "none" : exit.toShortString(), done.size());
        save();
    }

    // ---- What was found

    /** Of the base in which all this stands; the marks may be others for a moment. */
    String dimension() {
        return zone == null ? "" : zone.dimension();
    }

    public List<Found> all() {
        return all;
    }

    /** Only what may be used, a storage that the network shows left out. */
    public List<Found> of(Kind kind) {
        if (!Modules.HOME.uses(kind)) return List.of();
        Set<BlockPos> linked = new HashSet<>();
        if (kind == Kind.CHESTS && Modules.HOME.uses(Kind.NETWORK) && all.stream().anyMatch(f -> f.kind == Kind.NETWORK)) for (Found f : all) if (f.kind == Kind.LINK) linked.add(f.at);
        return all.stream().filter(f -> f.kind == kind && !linked.contains(f.at)).toList();
    }

    /** "1 Crafting Grid, 2 Grid", the most frequent first. */
    public String count(Kind kind) {
        Map<String, Integer> n = new LinkedHashMap<>();
        for (Found f : all) if (f.kind == kind) n.merge(f.block.getName().getString(), 1, Integer::sum);
        return n.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).map(e -> e.getValue() + " " + e.getKey()).reduce((a, b) -> a + ", " + b).orElse("");
    }

    /** Every part of the base was seen at least once. */
    public boolean complete() {
        return complete;
    }

    /** Parts of the base are out of sight now. */
    public boolean gaps() {
        return gaps;
    }

    public BlockPos exit() {
        return exit;
    }

    /** What may be used but nobody gets to on foot; empty while that is not known. */
    public List<Found> unreachable() {
        if (ways == null) return List.of();
        return Stream.of(Kind.NETWORK, Kind.MACHINES, Kind.CHESTS, Kind.TABLE).flatMap(k -> of(k).stream()).filter(f -> !ways.beside(f.at.getX(), f.at.getY(), f.at.getZ())).toList();
    }
}
