package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Targets;
import com.sxwxbxr.kyrox.core.Kind;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.entity.vehicle.AbstractMinecartContainer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

public final class Render {
    private Render() {}

    private record Box(AABB at, int argb) {}

    /** Filled every tick by the module, drawn every frame. */
    private static final List<Box> XRAY = new ArrayList<>(), ESP = new ArrayList<>();
    private static List<Box> areas = List.of();

    /** Frames around areas; an empty list takes them away. */
    static void areas(List<com.sxwxbxr.kyrox.core.Zone> zones) {
        areas = zones.stream().map(z -> new Box(new AABB(z.x1(), z.y1(), z.z1(), z.x2() + 1, z.y2() + 1, z.z2() + 1), 0xFFB69CFF)).toList();
    }

    /** Lines over everything. Plain vanilla drawing, so Sodium and Iris change nothing about it. */
    public static void draw(RenderLevelStageEvent e) {
        if (XRAY.isEmpty() && ESP.isEmpty() && areas.isEmpty()) return;
        Vec3 camera = e.getCamera().getPosition();
        var view = RenderSystem.getModelViewStack();
        view.pushMatrix();
        view.mul(e.getModelViewMatrix());
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getRendertypeLinesShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.lineWidth(2);
        PoseStack pose = new PoseStack();
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL);
        for (List<Box> boxes : List.of(XRAY, ESP, areas)) for (Box b : boxes) if (e.getFrustum().isVisible(b.at))
            LevelRenderer.renderLineBox(pose, buffer, b.at.move(-camera.x, -camera.y, -camera.z),
                    (b.argb >> 16 & 255) / 255f, (b.argb >> 8 & 255) / 255f, (b.argb & 255) / 255f, (b.argb >>> 24) / 255f);
        var lines = buffer.build();
        if (lines != null) BufferUploader.drawWithShader(lines);
        RenderSystem.lineWidth(1);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.enableDepthTest();
        view.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    /** Outlines through walls instead of hiding stone: Sodium and Iris replace the chunk renderer, outlines work with both. */
    public static final class Xray extends Module {
        private static final long BUDGET_NANOS = 2_000_000;

        private final Setting.Ids blocks = ids("bloecke", "Blöcke", true, "#c:ores");
        private final Setting.Num radius = num("chunks", "Umkreis in Chunks", 3, 1, 8, 1);
        private final Setting.Num limit = num("maximal", "Höchstens so viele", 800, 100, 3000, 100);

        private final Map<Long, List<BlockPos>> found = new LinkedHashMap<>();
        private final Map<Block, Integer> colors = new java.util.IdentityHashMap<>();
        private List<String> resolved = List.of();
        private Level level;
        private List<ChunkPos> queue = List.of();
        private int next, section, age;
        private List<BlockPos> current = new ArrayList<>();

        public Xray() {
            super(Category.SEHEN, "xray", "Xray");
        }

        @Override protected void onEnable(LocalPlayer p) {
            restart();
        }

        @Override protected void onDisable(LocalPlayer p) {
            restart();
            level = null;
        }

        private void restart() {
            found.clear();
            XRAY.clear();
            queue = List.of();
            next = age = 0;
            resolved = List.of();
        }

        @Override protected void tick(LocalPlayer p) {
            if (level != p.level() || !resolved.equals(blocks.value)) {
                restart();
                level = p.level();
                resolved = List.copyOf(blocks.value);
                resolve();
            }
            scan(p);
            // Sorting thousands of ores 20 times a second costs more than finding them.
            if (age++ % 10 != 0) return;
            XRAY.clear();
            int left = limit.asInt();
            BlockPos.MutableBlockPos here = p.blockPosition().mutable();
            List<BlockPos> all = new ArrayList<>();
            found.values().forEach(all::addAll);
            if (all.size() > left) all.sort(java.util.Comparator.comparingDouble(b -> b.distSqr(here)));
            for (BlockPos pos : all) {
                Integer color = colors.get(level.getBlockState(pos).getBlock());
                if (color == null) continue;
                XRAY.add(new Box(new AABB(pos), color));
                if (--left == 0) break;
            }
        }

        private void resolve() {
            colors.clear();
            for (String id : resolved) {
                if (id.startsWith("#")) {
                    ResourceLocation tag = ResourceLocation.tryParse(id.substring(1));
                    if (tag != null) BuiltInRegistries.BLOCK.getTagOrEmpty(TagKey.create(Registries.BLOCK, tag)).forEach(h -> color(h.value()));
                } else {
                    ResourceLocation key = ResourceLocation.tryParse(id);
                    if (key != null) BuiltInRegistries.BLOCK.getOptional(key).ifPresent(this::color);
                }
            }
        }

        /** The same ore has one colour in every stone. */
        private void color(Block b) {
            String ore = BuiltInRegistries.BLOCK.getKey(b).getPath().replaceAll("^(deepslate|nether|end|stone)_|_(deepslate|nether|end|stone)$", "");
            colors.put(b, 0xFF000000 | Mth.hsvToRgb((ore.hashCode() * 0x9E3779B1 >>> 8) / (float) (1 << 24), 0.8f, 1));
        }

        private void scan(LocalPlayer p) {
            long end = System.nanoTime() + BUDGET_NANOS;
            do {
                if (next >= queue.size()) newRound(p);
                ChunkPos at = queue.get(next);
                LevelChunk chunk = level.getChunkSource().getChunkNow(at.x, at.z);
                if (chunk == null || section >= chunk.getSections().length) {
                    if (current.isEmpty()) found.remove(at.toLong());
                    else found.put(at.toLong(), current);
                    current = new ArrayList<>();
                    section = 0;
                    next++;
                    if (next >= queue.size()) return;
                    continue;
                }
                LevelChunkSection s = chunk.getSections()[section];
                int base = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(section++));
                if (s.hasOnlyAir() || !s.maybeHas(state -> colors.containsKey(state.getBlock()))) continue;
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    BlockState state = s.getBlockState(x, y, z);
                    if (!state.isAir() && colors.containsKey(state.getBlock()))
                        current.add(new BlockPos(at.getMinBlockX() + x, base + y, at.getMinBlockZ() + z));
                }
            } while (System.nanoTime() < end);
        }

        private void newRound(LocalPlayer p) {
            ChunkPos middle = p.chunkPosition();
            int r = radius.asInt();
            List<ChunkPos> round = new ArrayList<>();
            Set<Long> keep = new HashSet<>();
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                ChunkPos c = new ChunkPos(middle.x + x, middle.z + z);
                round.add(c);
                keep.add(c.toLong());
            }
            round.sort(java.util.Comparator.comparingInt(c -> (c.x - middle.x) * (c.x - middle.x) + (c.z - middle.z) * (c.z - middle.z)));
            found.keySet().retainAll(keep);
            queue = round;
            next = section = 0;
            current = new ArrayList<>();
        }
    }

    public static final class Esp extends Module {
        private final Setting.Bool chests = bool("kisten", "Kisten (auch Lootr)", true);
        private final Setting.Bool spawners = bool("spawner", "Spawner", true);
        private final Setting.Bool hostile = bool("monster", "Monster", true);
        private final Setting.Bool peaceful = bool("tiere", "Tiere und Dorfbewohner", false);
        private final Setting.Bool players = bool("spieler", "Spieler", true);
        private final Setting.Bool items = bool("items", "Liegende Items", true);
        private final Setting.Num chunks = num("chunks", "Umkreis für Blöcke in Chunks", 6, 1, 16, 1);

        private final Map<BlockPos, Integer> blocks = new LinkedHashMap<>();
        private int age;

        public Esp() {
            super(Category.SEHEN, "esp", "ESP");
        }

        @Override protected void onEnable(LocalPlayer p) {
            age = 0;
        }

        @Override protected void onDisable(LocalPlayer p) {
            ESP.clear();
        }

        // shortcut: boxes move with the 20 Hz tick, not with the frame; draw them per frame if that looks jerky.
        @Override protected void tick(LocalPlayer p) {
            if (age++ % 20 == 0) collect(p);
            ESP.clear();
            blocks.forEach((pos, color) -> ESP.add(new Box(new AABB(pos), color)));
            for (Entity e : MC.level.entitiesForRendering()) {
                int color = color(e);
                if (e != p && color != 0) ESP.add(new Box(e.getBoundingBox(), color));
            }
        }

        private int color(Entity e) {
            if (e instanceof ItemEntity) return items.value ? 0xFFFFFF55 : 0;
            if (e instanceof AbstractMinecartContainer || e instanceof ChestBoat) return chests.value ? 0xFFFFAA00 : 0;
            Kind kind = Targets.kind(e);
            if (kind == null) return 0;
            return switch (kind) {
                case HOSTILE -> hostile.value ? 0xFFFF4040 : 0;
                case PLAYER -> players.value ? 0xFF40FFFF : 0;
                case NEUTRAL, ANIMAL, PET, VILLAGER -> peaceful.value ? 0xFF40FF40 : 0;
            };
        }

        private void collect(LocalPlayer p) {
            blocks.clear();
            int r = chunks.asInt();
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                LevelChunk chunk = p.level().getChunkSource().getChunkNow(p.chunkPosition().x + x, p.chunkPosition().z + z);
                if (chunk != null) chunk.getBlockEntities().forEach((pos, b) -> {
                    int color = color(b);
                    if (color != 0) blocks.put(pos.immutable(), color);
                });
            }
        }

        private int color(BlockEntity b) {
            ResourceLocation id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(b.getType());
            if (b instanceof SpawnerBlockEntity || b instanceof TrialSpawnerBlockEntity || id != null && id.getPath().contains("spawner"))
                return spawners.value ? 0xFFFF40FF : 0;
            if (!chests.value) return 0;
            if (id != null && id.getNamespace().equals("lootr")) return 0xFFFFD700;
            // Chests of other mods extend this as well.
            return b instanceof RandomizableContainerBlockEntity && !(b instanceof HopperBlockEntity || b instanceof DispenserBlockEntity) || b instanceof ChestBlockEntity || b instanceof EnderChestBlockEntity ? 0xFFFFAA00 : 0;
        }
    }

    /** Works in mixin.LightTextureMixin. */
    public static final class Fullbright extends Module {
        public Fullbright() {
            super(Category.SEHEN, "fullbright", "Fullbright");
        }
    }
}
