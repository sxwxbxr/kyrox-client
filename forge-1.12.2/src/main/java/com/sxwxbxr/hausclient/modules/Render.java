package com.sxwxbxr.hausclient.modules;

import com.sxwxbxr.hausclient.Module;
import com.sxwxbxr.hausclient.Targets;
import com.sxwxbxr.hausclient.core.Kind;
import com.sxwxbxr.hausclient.core.Setting;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityMinecartContainer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.tileentity.TileEntityDispenser;
import net.minecraft.tileentity.TileEntityEnderChest;
import net.minecraft.tileentity.TileEntityHopper;
import net.minecraft.tileentity.TileEntityLockableLoot;
import net.minecraft.tileentity.TileEntityMobSpawner;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import net.minecraftforge.oredict.OreDictionary;

public final class Render {
    private Render() {}

    /** Lines through walls, between {@link #begin} and {@link #end}. */
    private static void outline(AxisAlignedBB box, int argb) {
        net.minecraft.client.renderer.entity.RenderManager r = net.minecraft.client.Minecraft.getMinecraft().getRenderManager();
        RenderGlobal.drawSelectionBoundingBox(box.offset(-r.viewerPosX, -r.viewerPosY, -r.viewerPosZ),
                (argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f);
    }

    private static void begin() {
        GlStateManager.disableDepth();
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.glLineWidth(2);
    }

    private static void end() {
        GlStateManager.glLineWidth(1);
        GlStateManager.disableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.enableDepth();
    }

    /** Outlines through walls instead of hiding stone: OptiFine replaces the chunk renderer, outlines work with it. */
    public static final class Xray extends Module {
        private static final long BUDGET_NANOS = 2_000_000;

        private final Setting.Ids blocks = ids("bloecke", "Blöcke", true, "#ore");
        private final Setting.Num radius = num("chunks", "Umkreis in Chunks", 3, 1, 8, 1);
        private final Setting.Num limit = num("maximal", "Höchstens so viele", 800, 100, 3000, 100);

        private final Map<Long, List<BlockPos>> found = new LinkedHashMap<>();
        private final Map<Block, Integer> colors = new IdentityHashMap<>();
        private final Map<BlockPos, Integer> shown = new LinkedHashMap<>();
        private List<String> resolved = new ArrayList<>();
        private World world;
        private List<ChunkPos> queue = new ArrayList<>();
        private int next, section;
        private List<BlockPos> current = new ArrayList<>();

        public Xray() {
            super(Category.SEHEN, "xray", "Xray");
        }

        @Override protected void onEnable(EntityPlayerSP p) {
            restart();
        }

        @Override protected void onDisable(EntityPlayerSP p) {
            restart();
            world = null;
        }

        private void restart() {
            found.clear();
            shown.clear();
            queue = new ArrayList<>();
            next = 0;
            resolved = new ArrayList<>();
        }

        @Override protected void tick(EntityPlayerSP p) {
            if (world != p.world || !resolved.equals(blocks.value)) {
                restart();
                world = p.world;
                resolved = new ArrayList<>(blocks.value);
                resolve();
            }
            scan(p);
            int left = limit.asInt();
            BlockPos here = new BlockPos(p);
            List<BlockPos> all = new ArrayList<>();
            found.values().forEach(all::addAll);
            if (all.size() > left) all.sort(Comparator.comparingDouble(b -> b.distanceSq(here)));
            shown.clear();
            for (BlockPos pos : all) {
                Integer color = colors.get(world.getBlockState(pos).getBlock());
                if (color == null) continue;
                shown.put(pos, color);
                if (--left == 0) break;
            }
        }

        public void draw() {
            if (!active()) return;
            begin();
            shown.forEach((pos, color) -> outline(new AxisAlignedBB(pos), color));
            end();
        }

        /** "#ore" stands for every ore of the ore dictionary, "#oreIron" for one of its lists. */
        private void resolve() {
            colors.clear();
            for (String id : resolved) {
                if (id.startsWith("#")) {
                    List<String> names = new ArrayList<>();
                    if (id.equals("#ore")) for (String n : OreDictionary.getOreNames()) if (n.startsWith("ore")) names.add(n);
                    if (names.isEmpty()) names.add(id.substring(1));
                    for (String n : names) OreDictionary.getOres(n, false).forEach(s -> color(Block.getBlockFromItem(s.getItem())));
                } else {
                    Block b = Block.getBlockFromName(id);
                    if (b != null) color(b);
                }
            }
        }

        /** The same ore has one colour in every stone. */
        private void color(Block b) {
            if (b == net.minecraft.init.Blocks.AIR || b.getRegistryName() == null) return;
            String ore = b.getRegistryName().getPath().replaceAll("^(lit|nether|end|stone)_|_(nether|end|stone)$", "");
            colors.put(b, 0xFF000000 | java.awt.Color.HSBtoRGB((ore.hashCode() * 0x9E3779B1 >>> 8) / (float) (1 << 24), 0.8f, 1));
        }

        private void scan(EntityPlayerSP p) {
            long end = System.nanoTime() + BUDGET_NANOS;
            do {
                if (next >= queue.size()) newRound(p);
                ChunkPos at = queue.get(next);
                Chunk chunk = world.getChunkProvider().getLoadedChunk(at.x, at.z);
                if (chunk == null || section >= chunk.getBlockStorageArray().length) {
                    long key = ChunkPos.asLong(at.x, at.z);
                    if (current.isEmpty()) found.remove(key);
                    else found.put(key, current);
                    current = new ArrayList<>();
                    section = 0;
                    next++;
                    if (next >= queue.size()) return;
                    continue;
                }
                ExtendedBlockStorage s = chunk.getBlockStorageArray()[section++];
                if (s == null || s.isEmpty()) continue;
                for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                    IBlockState state = s.get(x, y, z);
                    if (state.getMaterial() != Material.AIR && colors.containsKey(state.getBlock()))
                        current.add(new BlockPos(at.getXStart() + x, s.getYLocation() + y, at.getZStart() + z));
                }
            } while (System.nanoTime() < end);
        }

        private void newRound(EntityPlayerSP p) {
            ChunkPos middle = new ChunkPos(new BlockPos(p));
            int r = radius.asInt();
            List<ChunkPos> round = new ArrayList<>();
            Set<Long> keep = new HashSet<>();
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                round.add(new ChunkPos(middle.x + x, middle.z + z));
                keep.add(ChunkPos.asLong(middle.x + x, middle.z + z));
            }
            round.sort(Comparator.comparingInt(c -> (c.x - middle.x) * (c.x - middle.x) + (c.z - middle.z) * (c.z - middle.z)));
            found.keySet().retainAll(keep);
            queue = round;
            next = section = 0;
            current = new ArrayList<>();
        }
    }

    public static final class Esp extends Module {
        private final Setting.Bool chests = bool("kisten", "Kisten", true);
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

        @Override protected void onEnable(EntityPlayerSP p) {
            age = 0;
        }

        @Override protected void tick(EntityPlayerSP p) {
            if (age++ % 20 == 0) collect(p);
        }

        public void draw(float partial) {
            if (!active() || MC.world == null) return;
            begin();
            blocks.forEach((pos, color) -> outline(new AxisAlignedBB(pos), color));
            for (Entity e : MC.world.loadedEntityList) {
                int color = color(e);
                if (e == MC.player || color == 0) continue;
                double back = 1 - partial;
                outline(e.getEntityBoundingBox().offset((e.lastTickPosX - e.posX) * back, (e.lastTickPosY - e.posY) * back, (e.lastTickPosZ - e.posZ) * back), color);
            }
            end();
        }

        private int color(Entity e) {
            if (e instanceof EntityItem) return items.value ? 0xFFFFFF55 : 0;
            if (e instanceof EntityMinecartContainer) return chests.value ? 0xFFFFAA00 : 0;
            Kind kind = Targets.kind(e);
            if (kind == null) return 0;
            return switch (kind) {
                case HOSTILE -> hostile.value ? 0xFFFF4040 : 0;
                case PLAYER -> players.value ? 0xFF40FFFF : 0;
                case NEUTRAL, ANIMAL, PET, VILLAGER -> peaceful.value ? 0xFF40FF40 : 0;
            };
        }

        private void collect(EntityPlayerSP p) {
            blocks.clear();
            ChunkPos middle = new ChunkPos(new BlockPos(p));
            int r = chunks.asInt();
            for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
                Chunk chunk = p.world.getChunkProvider().getLoadedChunk(middle.x + x, middle.z + z);
                if (chunk != null) chunk.getTileEntityMap().forEach((pos, t) -> {
                    int color = color(t);
                    if (color != 0) blocks.put(pos.toImmutable(), color);
                });
            }
        }

        private int color(TileEntity t) {
            ResourceLocation id = TileEntity.getKey(t.getClass());
            if (t instanceof TileEntityMobSpawner || id != null && id.getPath().contains("spawner")) return spawners.value ? 0xFFFF40FF : 0;
            if (!chests.value) return 0;
            // Chests of other mods extend this as well.
            return t instanceof TileEntityLockableLoot && !(t instanceof TileEntityHopper || t instanceof TileEntityDispenser) || t instanceof TileEntityChest || t instanceof TileEntityEnderChest ? 0xFFFFAA00 : 0;
        }
    }

    /** Raises the brightness setting of the game far beyond its slider. */
    public static final class Fullbright extends Module {
        private float old = 1;

        public Fullbright() {
            super(Category.SEHEN, "fullbright", "Fullbright");
        }

        @Override protected void onEnable(EntityPlayerSP p) {
            old = Math.min(1, MC.gameSettings.gammaSetting);
        }

        @Override protected void tick(EntityPlayerSP p) {
            MC.gameSettings.gammaSetting = 100;
        }

        @Override protected void onDisable(EntityPlayerSP p) {
            MC.gameSettings.gammaSetting = old;
        }
    }
}
