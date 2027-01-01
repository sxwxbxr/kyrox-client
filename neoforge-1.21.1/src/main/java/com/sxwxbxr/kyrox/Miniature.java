package com.sxwxbxr.kyrox;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexSorting;
import com.mojang.logging.LogUtils;
import com.sxwxbxr.kyrox.core.Zone;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.slf4j.Logger;

/**
 * The base as a small 3D model of its real blocks, in a rectangle of our menu. Drawn into an own framebuffer, as
 * position, texture and colour only: no light map and no level shaders, so the inside is never black and Sodium and
 * Iris have nothing to replace. One mesh per block layer, so that cutting off floors costs nothing.
 */
final class Miniature {
    /** One highlighted block. @param color ARGB @param on false: drawn grey @param plant gets one frame together with those beside it */
    record Mark(BlockPos at, int color, String label, boolean on, boolean plant) {}

    private static final Logger LOG = LogUtils.getLogger();
    private static final long BUDGET_NANOS = 3_000_000;
    private static final int MAX_VERTICES = 4_000_000, MAX_BLOCK_ENTITIES = 200;
    private static final int VIOLET = 0xFFB69CFF, EXIT = 0xFF3FD6B8;
    private static final Pattern CABLE = Pattern.compile("cable|pipe|conduit|transporter|tube|conductor");
    private static final Set<String> CABLE_MODS = Set.of("refinedstorage", "ae2", "fluxnetworks", "pipez");
    // Meshes of a layer: textured walls, their see-through parts, cables, tops that only show when cut; then untextured fallbacks.
    private static final int SOLID = 0, CLEAR = 1, CABLES = 2, CAP = 3, FLAT = 4, FLATCABLES = 5, MESHES = 6;
    private static final float START_YAW = 35, START_PITCH = 35;

    /** Static: a renderer that failed once would fail in every miniature. */
    private static final Set<BlockEntityType<?>> BROKEN = new HashSet<>();

    boolean xray = true;

    private Zone zone;
    private List<Mark> marks = List.of();
    private BlockPos c1, c2, exit;
    private Integer top;

    private ClientLevel level;
    private Layer[] layers = new Layer[0];
    private Layer markMesh;
    private List<Mark> markedFor, markedOf;
    private Integer markedTop;
    private List<Zone> beds = List.of();
    private List<BlockPos> openEntities;
    /** Chunks that were not there when the picture was made. */
    private final Set<Long> missing = new HashSet<>();
    private boolean failed;
    private final Set<String> simplified = new TreeSet<>();
    private boolean dirty = true, gaps;
    private int cursor, vertices, frames;
    private long spent;
    /** What the view is fitted to, relative to the zone. */
    private final float[] min = new float[3], max = new float[3];

    private final Recorder recorder = new Recorder();
    private ByteBufferBuilder[] memory;
    private BufferBuilder[] open;
    private ByteBufferBuilder entityMemory;
    private RenderTarget target;

    private float yaw = START_YAW, pitch = START_PITCH, zoom = 1, panX, panY;
    private final Vector3f centre = new Vector3f();
    private boolean centred;
    private BlockPos looked;
    private float goalYaw, goalPitch;
    private boolean gliding;
    private long lookedAt;

    private Mark hovered;
    /** Of the last draw: pixels of one block and the middle of the rectangle. */
    private float scale = 1;
    private final Matrix4f view = new Matrix4f();

    private static final class Layer {
        final VertexBuffer[] mesh = new VertexBuffer[MESHES];
        final List<BlockPos> entities = new ArrayList<>();
        int vertices;

        void close() {
            for (int i = 0; i < MESHES; i++) if (mesh[i] != null) {
                mesh[i].close();
                mesh[i] = null;
            }
        }
    }

    // ---- What the menu calls ----

    /** Every frame, cheap when nothing changed. @param c1,c2 corners set by the player, may be null @param exit may be null */
    void show(Zone zone, List<Mark> marks, BlockPos c1, BlockPos c2, BlockPos exit) {
        if (!java.util.Objects.equals(zone, this.zone)) {
            this.zone = zone;
            free();
            dirty = true;
            centred = failed = false;
        }
        this.marks = List.copyOf(marks);
        this.c1 = c1;
        this.c2 = c2;
        this.exit = exit;
    }

    Mark hovered() {
        return hovered;
    }

    void turn(double dx, double dy) {
        yaw += (float) dx * 0.4f;
        pitch = Math.clamp(pitch + (float) dy * 0.4f, 5, 90);
        gliding = false;
    }

    void move(double dx, double dy) {
        panX += (float) dx;
        panY += (float) dy;
    }

    void zoom(double steps) {
        float before = zoom;
        zoom = Math.clamp(zoom * (float) Math.pow(1.15, steps), 0.4f, 25);
        // What is in the middle stays there.
        panX *= zoom / before;
        panY *= zoom / before;
    }

    void reset() {
        yaw = START_YAW;
        pitch = START_PITCH;
        zoom = 1;
        panX = panY = 0;
        looked = null;
        gliding = centred = false;
    }

    /** Puts a mark into the middle, from the side of the base it is closest to. */
    void lookAt(BlockPos at) {
        if (zone == null) return;
        looked = at;
        lookedAt = System.currentTimeMillis();
        float dx = at.getX() - (zone.x1() + zone.x2()) / 2f, dz = at.getZ() - (zone.z1() + zone.z2()) / 2f;
        goalYaw = dx * dx + dz * dz < 1 ? yaw : (float) Math.toDegrees(Math.atan2(-dx, dz));
        // The short way round.
        goalYaw = yaw + net.minecraft.util.Mth.wrapDegrees(goalYaw - yaw);
        goalPitch = 45;
        zoom = Math.max(zoom, 2);
        panX = panY = 0;
        gliding = true;
    }

    /** null: all; else nothing above this y is drawn */
    void floor(Integer topY) {
        top = topY;
    }

    void refresh() {
        dirty = true;
    }

    boolean building() {
        return zone != null && (dirty || cursor < layers.length * area());
    }

    /** Some chunks were not loaded. */
    boolean gaps() {
        return gaps;
    }

    /** Ids of blocks that could only be drawn as their outline shape. */
    Set<String> simplified() {
        return simplified;
    }

    void close() {
        free();
        if (target != null) target.destroyBuffers();
        target = null;
        if (entityMemory != null) entityMemory.close();
        entityMemory = null;
        dirty = true;
    }

    private void free() {
        for (Layer l : layers) if (l != null) l.close();
        layers = new Layer[0];
        if (markMesh != null) markMesh.close();
        markMesh = null;
        markedFor = null;
        dropBuilders();
        cursor = 0;
    }

    private void dropBuilders() {
        if (memory != null) for (ByteBufferBuilder b : memory) b.close();
        memory = null;
        open = null;
    }

    // ---- Building ----

    private int area() {
        return (zone.x2() - zone.x1() + 1) * (zone.z2() - zone.z1() + 1);
    }

    /** A few milliseconds of the layers that are still missing; old ones stay until their successor is ready. */
    private void build() {
        long start = System.nanoTime();
        int height = zone.y2() - zone.y1() + 1;
        if (dirty || layers.length != height) {
            if (layers.length != height) {
                free();
                layers = new Layer[height];
                markedFor = null;
                min[0] = min[1] = min[2] = 0;
                max[0] = zone.x2() - zone.x1() + 1;
                max[1] = 1;
                max[2] = zone.z2() - zone.z1() + 1;
            } else {
                dropBuilders();
                markedFor = null;
            }
            dirty = false;
            gaps = false;
            missing.clear();
            cursor = 0;
            vertices = frames = 0;
            spent = 0;
            simplified.clear();
        }
        int area = area(), width = zone.x2() - zone.x1() + 1, total = height * area;
        if (cursor >= total) return;
        frames++;
        View blocks = new View(level, zone);
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        while (cursor < total) {
            int y = cursor / area, i = cursor % area;
            if (open == null) start();
            pos.set(zone.x1() + i % width, zone.y1() + y, zone.z1() + i / width);
            if (!loaded(pos)) gaps |= missing.add(net.minecraft.world.level.ChunkPos.asLong(pos));
            else if (safely(blocks, pos, open, vertices < MAX_VERTICES)) openEntities.add(pos.immutable());
            cursor++;
            if (cursor % area == 0) {
                Layer done = finish(open);
                done.entities.addAll(openEntities);
                if (layers[y] != null) layers[y].close();
                layers[y] = done;
                vertices += done.vertices;
            }
            if ((cursor & 31) == 0 && System.nanoTime() - start > BUDGET_NANOS) break;
        }
        spent += System.nanoTime() - start;
        if (cursor >= total) {
            dropBuilders();
            LOG.info("Miniature {} built: {} ms in {} frames, {} vertices{}{}{}", zone.size(), spent / 1_000_000, frames, vertices,
                    vertices >= MAX_VERTICES ? " (limit reached, small blocks left out)" : "", gaps ? ", chunks missing" : "",
                    simplified.isEmpty() ? "" : ", outline only " + simplified);
        }
    }

    private void start() {
        if (memory == null) {
            memory = new ByteBufferBuilder[MESHES];
            for (int i = 0; i < MESHES; i++) memory[i] = new ByteBufferBuilder(1 << 14);
        }
        open = builders(memory);
        openEntities = new ArrayList<>();
    }

    private static BufferBuilder[] builders(ByteBufferBuilder[] memory) {
        BufferBuilder[] b = new BufferBuilder[MESHES];
        for (int i = 0; i < MESHES; i++) b[i] = new BufferBuilder(memory[i], VertexFormat.Mode.QUADS,
                i < FLAT ? DefaultVertexFormat.POSITION_TEX_COLOR : DefaultVertexFormat.POSITION_COLOR);
        return b;
    }

    private Layer finish(BufferBuilder[] builders) {
        Layer l = new Layer();
        for (int i = 0; i < MESHES; i++) {
            MeshData data = builders[i].build();
            if (data == null) continue;
            l.vertices += data.drawState().vertexCount();
            l.mesh[i] = new VertexBuffer(VertexBuffer.Usage.STATIC);
            l.mesh[i].bind();
            l.mesh[i].upload(data);
            VertexBuffer.unbind();
        }
        if (builders == open) open = null;
        return l;
    }

    private static String id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
    }

    private static boolean cable(BlockState state) {
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return CABLE_MODS.contains(key.getNamespace()) || CABLE.matcher(key.getPath()).find();
    }

    private static boolean ground(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.BEDROCK);
    }

    private static BlockEntityRenderer<BlockEntity> renderer(BlockEntity be) {
        if (be == null || BROKEN.contains(be.getType())) return null;
        return Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(be);
    }

    private boolean loaded(BlockPos at) {
        return level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4) != null;
    }

    /** A block that fails is left out. @return whether it has something that only its own renderer draws */
    private boolean safely(View blocks, BlockPos pos, BufferBuilder[] out, boolean detail) {
        BlockState state = level.getBlockState(pos);
        try {
            block(blocks, pos, out, detail);
            return state.hasBlockEntity() && renderer(level.getBlockEntity(pos)) != null;
        } catch (RuntimeException | LinkageError e) {
            if (simplified.add(id(state))) LOG.warn("Miniature: {} failed, left out", id(state), e);
            return false;
        }
    }

    /** Adds one block to the builders. */
    private void block(View blocks, BlockPos pos, BufferBuilder[] out, boolean detail) {
        BlockState state = blocks.getBlockState(pos);
        if (state.isAir()) return;
        FluidState fluid = state.getFluidState();
        boolean buried = state.isSolidRender(blocks, pos);
        for (Direction d : Direction.values()) {
            if (!buried) break;
            BlockPos next = pos.relative(d);
            buried = blocks.getBlockState(next).isSolidRender(blocks, next);
        }
        // Earth and rock that nothing touches would only show when cut through, and there are tens of thousands of them.
        if (buried && ground(state)) return;
        boolean cable = cable(state);
        if (!detail && !cable && !state.isSolidRender(blocks, pos)) return;
        float x = pos.getX() - zone.x1(), y = pos.getY() - zone.y1(), z = pos.getZ() - zone.z1();
        int solid = cable ? CABLES : SOLID, clear = cable ? CABLES : CLEAR;
        var renderer = Minecraft.getInstance().getBlockRenderer();
        if (!fluid.isEmpty()) try {
            // The fluid renderer counts from the corner of its chunk section.
            recorder.start((pos.getX() & ~15) - zone.x1(), (pos.getY() & ~15) - zone.y1(), (pos.getZ() & ~15) - zone.z1());
            renderer.renderLiquid(pos, blocks, recorder, state, fluid);
            recorder.into(out[clear]);
        } catch (RuntimeException | LinkageError e) {
            flat(out[FLAT], x, y, z, new net.minecraft.world.phys.AABB(0, 0, 0, 1, fluid.getOwnHeight(), 1), fluid.getType() == Fluids.LAVA ? 0xFFE8701A : 0x803F76E4);
        }
        boolean drawn = !fluid.isEmpty();
        if (state.getRenderShape() == RenderShape.MODEL) try {
            var model = renderer.getBlockModel(state);
            ModelData data = level.getModelData(pos);
            if (data == ModelData.EMPTY) {
                BlockEntity be = level.getBlockEntity(pos);
                if (be != null) data = be.getModelData();
            }
            data = model.getModelData(blocks, pos, state, data);
            var random = net.minecraft.util.RandomSource.create();
            random.setSeed(state.getSeed(pos));
            PoseStack pose = new PoseStack();
            boolean quads = false;
            for (RenderType type : model.getRenderTypes(state, random, data)) {
                int mesh = type == RenderType.translucent() || type == RenderType.tripwire() ? clear : solid;
                if (!buried) {
                    recorder.start(0, 0, 0);
                    pose.pushPose();
                    pose.translate(x, y, z);
                    renderer.getModelRenderer().tesselateBlock(blocks, model, state, pos, pose, recorder, true, random, state.getSeed(pos), OverlayTexture.NO_OVERLAY, data, type);
                    pose.popPose();
                    quads |= recorder.size > 0;
                    recorder.into(out[mesh]);
                }
                // The top that the block above hides: needed as soon as the view ends at this layer.
                BlockPos above = pos.above();
                if (detail && pos.getY() < zone.y2() && !Block.shouldRenderFace(state, blocks, pos, Direction.UP, above)) {
                    random.setSeed(state.getSeed(pos));
                    var tops = model.getQuads(state, Direction.UP, random, data, type);
                    if (tops.isEmpty()) continue;
                    quads = true;
                    recorder.start(0, 0, 0);
                    pose.pushPose();
                    var offset = state.getOffset(blocks, pos);
                    pose.translate(x + offset.x, y + offset.y, z + offset.z);
                    for (var quad : tops) {
                        int tint = quad.isTinted() ? Minecraft.getInstance().getBlockColors().getColor(state, blocks, pos, quad.getTintIndex()) : -1;
                        recorder.putBulkData(pose.last(), quad, (tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f, 1, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                    }
                    pose.popPose();
                    recorder.into(out[cable ? CABLES : CAP]);
                }
            }
            // No face from here can also mean that all are hidden; only a model that has none at all needs the fallback.
            if (!quads) {
                for (Direction d : new Direction[] {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
                    for (RenderType type : model.getRenderTypes(state, random, data)) quads |= !model.getQuads(state, d, random, data, type).isEmpty();
                }
            }
            drawn |= quads;
        } catch (RuntimeException | LinkageError e) {
            if (!simplified.contains(id(state))) LOG.warn("Miniature: model of {} failed, drawing its outline", id(state), e);
        }
        if (drawn || state.getRenderShape() == RenderShape.INVISIBLE || buried) return;
        if (renderer(level.getBlockEntity(pos)) != null) return;
        try {
            int color = 0xFF000000 | state.getMapColor(level, pos).col;
            if ((color & 0xFFFFFF) == 0) color = 0xFF9AA0A8;
            for (var box : state.getShape(level, pos).toAabbs()) flat(out[cable ? FLATCABLES : FLAT], x, y, z, box, color);
            simplified.add(id(state));
        } catch (RuntimeException | LinkageError e) {
            if (simplified.add(id(state))) LOG.warn("Miniature: shape of {} failed", id(state), e);
        }
    }

    private static void flat(VertexConsumer out, float x, float y, float z, net.minecraft.world.phys.AABB b, int color) {
        cuboid(out, x + (float) b.minX, y + (float) b.minY, z + (float) b.minZ, x + (float) b.maxX, y + (float) b.maxY, z + (float) b.maxZ, color);
    }

    /** Six faces with the shading of the game, wound outwards. */
    private static void cuboid(VertexConsumer out, float x1, float y1, float z1, float x2, float y2, float z2, int color) {
        face(out, color, 0.5f, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2);
        face(out, color, 1, x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1);
        face(out, color, 0.8f, x1, y1, z1, x1, y2, z1, x2, y2, z1, x2, y1, z1);
        face(out, color, 0.8f, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2);
        face(out, color, 0.6f, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1);
        face(out, color, 0.6f, x2, y1, z1, x2, y2, z1, x2, y2, z2, x2, y1, z2);
    }

    private static void face(VertexConsumer out, int color, float shade, float... v) {
        int c = color & 0xFF000000 | (int) ((color >> 16 & 255) * shade) << 16 | (int) ((color >> 8 & 255) * shade) << 8 | (int) ((color & 255) * shade);
        for (int i = 0; i < 12; i += 3) out.addVertex(v[i], v[i + 1], v[i + 2]).setColor(c);
    }

    /** The marked blocks once more, as an own mesh: few, so rebuilt at once. */
    private void buildMarks() {
        if (markedFor != null && markedOf == marks && java.util.Objects.equals(markedTop, top)) return;
        markedOf = marks;
        markedTop = top;
        List<Mark> wanted = marks.stream().filter(m -> zone.contains(m.at.getX(), m.at.getY(), m.at.getZ()) && (top == null || m.at.getY() <= top)).toList();
        if (wanted.equals(markedFor)) return;
        markedFor = wanted;
        if (markMesh != null) markMesh.close();
        ByteBufferBuilder[] own = new ByteBufferBuilder[MESHES];
        for (int i = 0; i < MESHES; i++) own[i] = new ByteBufferBuilder(1 << 12);
        BufferBuilder[] out = builders(own);
        View blocks = new View(level, zone);
        Set<String> before = new HashSet<>(simplified);
        List<BlockPos> own3d = new ArrayList<>();
        for (Mark m : wanted) if (loaded(m.at) && safely(blocks, m.at, out, true)) own3d.add(m.at);
        beds = Zone.groups(wanted.stream().filter(Mark::plant).map(m -> new Zone.Spot(m.at.getX(), m.at.getY(), m.at.getZ(), zone.dimension())).toList());
        simplified.retainAll(before);
        markMesh = finish(out);
        markMesh.entities.addAll(own3d);
        for (ByteBufferBuilder b : own) b.close();
    }

    // ---- Drawing ----

    /** x, y, w, h and the mouse in real pixels, as in Ui. */
    void draw(Ui ui, int x, int y, int w, int h, double mx, double my) {
        hovered = null;
        Minecraft mc = Minecraft.getInstance();
        if (zone == null || w < 8 || h < 8 || mc.level == null || !mc.level.dimension().location().getPath().equals(zone.dimension())) return;
        if (level != mc.level) {
            level = mc.level;
            free();
            dirty = true;
            failed = false;
        }
        if (failed) {
            ui.text(Ui.Type.BODY, "The picture cannot be drawn, see log. Everything else works", x + ui.px(16), y + ui.px(30), Ui.MUTED);
            return;
        }
        // What has come into sight since then.
        if (!missing.isEmpty() && !building() && missing.stream().anyMatch(c -> level.getChunkSource().getChunkNow(net.minecraft.world.level.ChunkPos.getX(c), net.minecraft.world.level.ChunkPos.getZ(c)) != null)) dirty = true;
        ui.g.flush();

        int drawTo = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int[] viewport = new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST), blend = GL11.glIsEnabled(GL11.GL_BLEND), cull = GL11.glIsEnabled(GL11.GL_CULL_FACE),
                scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST), depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        int depthFunc = GL11.glGetInteger(GL11.GL_DEPTH_FUNC);
        float[] color = RenderSystem.getShaderColor().clone();
        float fog = RenderSystem.getShaderFogStart();
        var shader = RenderSystem.getShader();
        int texture = RenderSystem.getShaderTexture(0);

        GlStateManager._disableScissorTest();
        try {
            paint(ui, mc, x, y, w, h, drawTo, viewport, scissor);
        } catch (RuntimeException | LinkageError e) {
            LOG.error("The miniature cannot be drawn", e);
            failed = true;
            VertexBuffer.unbind();
            // What was begun must not end up in the next picture of the game.
            Tesselator.getInstance().clear();
            free();
            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, drawTo);
            GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            if (scissor) GlStateManager._enableScissorTest();
        }

        RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
        RenderSystem.setShaderFogStart(fog);
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, texture);
        RenderSystem.depthFunc(depthFunc);
        RenderSystem.depthMask(depthMask);
        if (depth) RenderSystem.enableDepthTest();
        else RenderSystem.disableDepthTest();
        if (cull) RenderSystem.enableCull();
        else RenderSystem.disableCull();
        RenderSystem.defaultBlendFunc();
        if (blend) RenderSystem.enableBlend();
        else RenderSystem.disableBlend();

        if (!failed) labels(ui, x, y, w, h, mx, my);
    }

    private void paint(Ui ui, Minecraft mc, int x, int y, int w, int h, int drawTo, int[] viewport, boolean scissor) {
        build();
        buildMarks();
        camera(w, h);

        if (target == null) {
            target = new TextureTarget(w, h, true, Minecraft.ON_OSX);
            target.setClearColor(0, 0, 0, 0);
        } else if (target.width != w || target.height != h) target.resize(w, h, Minecraft.ON_OSX);
        RenderSystem.depthMask(true);
        target.clear(Minecraft.ON_OSX);
        target.bindWrite(true);

        RenderSystem.backupProjectionMatrix();
        RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(-w / 2f, w / 2f, -h / 2f, h / 2f, -20000, 20000), VertexSorting.ORTHOGRAPHIC_Z);
        var stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        var atlas = mc.getTextureManager().getTexture(InventoryMenu.BLOCK_ATLAS);
        try {
            stack.identity();
            stack.mul(view);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShaderFogStart(Float.MAX_VALUE);
            atlas.setBlurMipmap(false, true);
            scene();
        } finally {
            atlas.restoreLastBlurMipmap();
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.restoreProjectionMatrix();

            GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, drawTo);
            GlStateManager._viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            if (scissor) GlStateManager._enableScissorTest();
        }
        blit(ui, x, y, w, h);
    }

    /** Pixels per block and the view matrix, from block coordinates relative to the zone to pixels around the middle. */
    private void camera(int w, int h) {
        float cx = (min[0] + max[0]) / 2, cy = (min[1] + max[1]) / 2, cz = (min[2] + max[2]) / 2;
        // Fitted to the start view, so that turning does not change the size.
        Matrix4f start = new Matrix4f().rotateX((float) Math.toRadians(START_PITCH)).rotateY((float) Math.toRadians(START_YAW));
        Vector3f v = new Vector3f();
        float wide = 1, high = 1;
        for (int i = 0; i < 8; i++) {
            start.transformPosition((i & 1) == 0 ? min[0] - cx : max[0] - cx, (i & 2) == 0 ? min[1] - cy : max[1] - cy, (i & 4) == 0 ? min[2] - cz : max[2] - cz, v);
            wide = Math.max(wide, Math.abs(v.x) * 2);
            high = Math.max(high, Math.abs(v.y) * 2);
        }
        scale = Math.min(w / wide, h / high) * 0.92f * zoom;

        Vector3f goal = looked == null ? new Vector3f(cx, cy, cz)
                : new Vector3f(looked.getX() - zone.x1() + 0.5f, looked.getY() - zone.y1() + 0.5f, looked.getZ() - zone.z1() + 0.5f);
        if (!centred || Ui.calm) {
            centre.set(goal);
            centred = true;
        } else centre.lerp(goal, 0.2f);
        if (gliding) {
            float part = Ui.calm ? 1 : 0.2f;
            yaw += (goalYaw - yaw) * part;
            pitch += (goalPitch - pitch) * part;
            gliding = Math.abs(goalYaw - yaw) + Math.abs(goalPitch - pitch) > 0.1f;
        }
        view.translation(panX, -panY, 0).scale(scale).rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw)).translate(-centre.x, -centre.y, -centre.z);
    }

    private void scene() {
        int last = top == null ? layers.length - 1 : Math.min(layers.length - 1, top - zone.y1());
        RenderSystem.enableBlend();
        // Alpha adds up in the target, which then holds premultiplied colour for the blit.
        blendIntoTarget();
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.enableCull();
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
        bounds();
        if (xray) {
            RenderSystem.depthMask(false);
            meshes(last, 0.17f, SOLID, CLEAR, FLAT);
            cap(last, 0.17f);
            RenderSystem.depthMask(true);
            RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
            meshes(last, 0.6f, CABLES, FLATCABLES);
            entities(layers, last);
            if (markMesh != null) {
                RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
                blendIntoTarget();
                for (int i = 0; i < MESHES; i++) mesh(markMesh, i, 1);
                entities(new Layer[] {markMesh}, 0);
                tint();
            }
        } else {
            meshes(last, 1, SOLID, CABLES, FLAT, FLATCABLES);
            cap(last, 1);
            entities(layers, last);
            blendIntoTarget();
            RenderSystem.depthMask(false);
            meshes(last, 1, CLEAR);
        }
        overlay();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.depthMask(true);
    }

    private static void blendIntoTarget() {
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    /** The view fits what is there and a little of the air above, not all the empty air a zone reaches into. */
    private void bounds() {
        int highest = 0;
        for (int i = 0; i < layers.length; i++) if (layers[i] != null && (layers[i].vertices > 0 || !layers[i].entities.isEmpty())) highest = i;
        max[1] = Math.min(layers.length, (highest + 1) * 1.4f);
    }

    private void meshes(int last, float alpha, int... which) {
        for (int m : which) for (int i = 0; i <= last; i++) if (layers[i] != null) mesh(layers[i], m, alpha);
    }

    private void cap(int last, float alpha) {
        if (last >= 0 && last < layers.length && layers[last] != null) mesh(layers[last], CAP, alpha);
    }

    private static void mesh(Layer l, int i, float alpha) {
        if (l.mesh[i] == null) return;
        RenderSystem.setShaderColor(1, 1, 1, alpha);
        l.mesh[i].bind();
        l.mesh[i].drawWithShader(RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(),
                i < FLAT ? GameRenderer.getPositionTexColorShader() : GameRenderer.getPositionColorShader());
        VertexBuffer.unbind();
    }

    /** Chests and whatever else only their block entity renderer can draw. */
    private void entities(Layer[] of, int last) {
        var dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
        if (dispatcher.camera == null) return;
        int left = MAX_BLOCK_ENTITIES;
        RenderSystem.setShaderColor(1, 1, 1, 1);
        Lighting.setupLevel();
        if (entityMemory == null) entityMemory = new ByteBufferBuilder(1 << 18);
        MultiBufferSource.BufferSource buffers = MultiBufferSource.immediate(entityMemory);
        PoseStack pose = new PoseStack();
        for (int i = 0; i <= last && i < of.length; i++) {
            if (of[i] == null) continue;
            for (BlockPos at : of[i].entities) {
                if (left-- <= 0) break;
                BlockEntity be = level.getBlockEntity(at);
                var renderer = renderer(be);
                if (renderer == null) continue;
                pose.pushPose();
                pose.translate(at.getX() - zone.x1(), at.getY() - zone.y1(), at.getZ() - zone.z1());
                try {
                    renderer.render(be, 0, pose, buffers, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY);
                    buffers.endBatch();
                } catch (RuntimeException | LinkageError e) {
                    BROKEN.add(be.getType());
                    LOG.warn("Miniature: block entity renderer of {} failed, not used again", id(be.getBlockState()), e);
                    // Half a vertex may be left in there.
                    entityMemory.close();
                    entityMemory = new ByteBufferBuilder(1 << 18);
                    buffers = MultiBufferSource.immediate(entityMemory);
                    dirty = true;
                }
                // A renderer may leave the pose unbalanced, and some render types switch back to the screen.
                while (!pose.clear()) pose.popPose();
                target.bindWrite(true);
            }
        }
        Lighting.setupFor3DItems();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        blendIntoTarget();
        RenderSystem.setShaderTexture(0, InventoryMenu.BLOCK_ATLAS);
    }

    /** The colour of each mark over its block. */
    private void tint() {
        RenderSystem.depthMask(false);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (Mark m : markedFor) {
            int c = m.on ? m.color & 0xFFFFFF | 0x59000000 : 0xA6606468;
            BlockState state = level.getBlockState(m.at);
            List<net.minecraft.world.phys.AABB> boxes = List.of();
            try {
                boxes = state.getShape(level, m.at).toAabbs();
            } catch (RuntimeException | LinkageError e) {
                if (simplified.add(id(state))) LOG.warn("Miniature: shape of {} failed", id(state), e);
            }
            if (boxes.isEmpty()) boxes = List.of(new net.minecraft.world.phys.AABB(0, 0, 0, 1, 1, 1));
            for (var box : boxes) flat(b, m.at.getX() - zone.x1(), m.at.getY() - zone.y1(), m.at.getZ() - zone.z1(), box.inflate(0.01), c);
        }
        var data = b.build();
        if (data != null) BufferUploader.drawWithShader(data);
        RenderSystem.depthMask(true);
    }

    /** Frames, corners, exit and player, over everything. */
    private void overlay() {
        RenderSystem.disableDepthTest();
        RenderSystem.disableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        blendIntoTarget();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        // Two pixels, in blocks.
        float line = 2 / scale;
        float w = zone.x2() - zone.x1() + 1, d = zone.z2() - zone.z1() + 1;
        float h = top == null ? zone.y2() - zone.y1() + 1 : Math.clamp(top - zone.y1() + 1, 0, zone.y2() - zone.y1() + 1);
        frame(b, 0, 0, 0, w, h, d, line * 0.75f, Ui.fade(VIOLET, 0.6f), 1);
        for (BlockPos corner : new BlockPos[] {c1, c2}) {
            if (corner == null) continue;
            float x = corner.getX() - zone.x1() + 0.5f, y = corner.getY() - zone.y1() + 0.5f, z = corner.getZ() - zone.z1() + 0.5f;
            float r = Math.max(0.3f, 4 / scale);
            cuboid(b, x - r, y - r, z - r, x + r, y + r, z + r, VIOLET);
        }
        if (exit != null) {
            float x = exit.getX() - zone.x1(), y = exit.getY() - zone.y1(), z = exit.getZ() - zone.z1();
            cuboid(b, x, y, z, x + 1, y + 0.15f, z + 1, EXIT);
            cuboid(b, x + 0.25f, y, z + 0.25f, x + 0.75f, y + 2, z + 0.75f, Ui.fade(EXIT, 0.45f));
            frame(b, x, y, z, x + 1, y + 2, z + 1, line * 0.75f, EXIT, 0);
        }
        boolean pulsing = looked != null && !Ui.calm && System.currentTimeMillis() - lookedAt < 2400;
        for (Mark m : markedFor) {
            float x = m.at.getX() - zone.x1(), y = m.at.getY() - zone.y1(), z = m.at.getZ() - zone.z1();
            boolean chosen = m.at.equals(looked);
            if (m.plant && !chosen) continue;
            float grow = chosen && pulsing ? 0.2f + 0.2f * (float) Math.sin(System.currentTimeMillis() / 120.0) : chosen ? 0.12f : 0;
            frame(b, x - grow, y - grow, z - grow, x + 1 + grow, y + 1 + grow, z + 1 + grow, chosen ? line * 1.5f : line * 0.75f,
                    chosen ? Ui.STRONG : m.on ? m.color | 0xFF000000 : 0xFF8A8D92, 0);
        }
        if (!beds.isEmpty()) {
            Mark plant = markedFor.stream().filter(Mark::plant).findFirst().orElseThrow();
            for (Zone z : beds) frame(b, z.x1() - zone.x1(), z.y1() - zone.y1(), z.z1() - zone.z1(), z.x2() - zone.x1() + 1, z.y2() - zone.y1() + 1, z.z2() - zone.z1() + 1, line * 0.75f, plant.on ? plant.color | 0xFF000000 : 0xFF8A8D92, 0);
        }
        player(b);
        var data = b.build();
        if (data != null) BufferUploader.drawWithShader(data);
        RenderSystem.enableDepthTest();
        RenderSystem.enableCull();
    }

    private void player(VertexConsumer b) {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        float x = (float) p.getX() - zone.x1(), y = (float) p.getY() - zone.y1() + 0.2f, z = (float) p.getZ() - zone.z1();
        if (x < -8 || z < -8 || x > zone.x2() - zone.x1() + 9 || z > zone.z2() - zone.z1() + 9) return;
        float yaw = p.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD;
        // Not smaller than a few pixels, however large the base is.
        float size = Math.max(0.8f, 9 / scale);
        float fx = -net.minecraft.util.Mth.sin(yaw) * size, fz = net.minecraft.util.Mth.cos(yaw) * size;
        for (int pass = 0; pass < 2; pass++) {
            float s = pass == 0 ? 1.35f : 1;
            int c = pass == 0 ? Ui.SUNKEN : Ui.STRONG;
            b.addVertex(x + fx * s, y, z + fz * s).setColor(c);
            b.addVertex(x - fx * 0.7f * s - fz * 0.7f * s, y, z - fz * 0.7f * s + fx * 0.7f * s).setColor(c);
            b.addVertex(x - fx * 0.25f * s, y, z - fz * 0.25f * s).setColor(c);
            b.addVertex(x - fx * 0.7f * s + fz * 0.7f * s, y, z - fz * 0.7f * s - fx * 0.7f * s).setColor(c);
        }
    }

    /** The twelve edges of a box as thin bars. @param dash length of one dash, 0 for solid */
    private static void frame(VertexConsumer b, float x1, float y1, float z1, float x2, float y2, float z2, float t, int color, float dash) {
        float[][] ends = {{x1, x2}, {y1, y2}, {z1, z2}};
        for (int axis = 0; axis < 3; axis++) for (int i = 0; i < 4; i++) {
            float a = ends[(axis + 1) % 3][i & 1], c = ends[(axis + 2) % 3][i >> 1];
            float from = ends[axis][0], to = ends[axis][1];
            float step = dash > 0 ? dash : to - from;
            for (float s = from; s < to && step > 0; s += dash > 0 ? step * 2 : step) {
                float[] lo = new float[3], hi = new float[3];
                lo[axis] = s;
                hi[axis] = Math.min(to, s + step);
                lo[(axis + 1) % 3] = a - t / 2;
                hi[(axis + 1) % 3] = a + t / 2;
                lo[(axis + 2) % 3] = c - t / 2;
                hi[(axis + 2) % 3] = c + t / 2;
                cuboid(b, lo[0], lo[1], lo[2], hi[0], hi[1], hi[2], color);
            }
        }
    }

    private void blit(Ui ui, int x, int y, int w, int h) {
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, target.getColorTextureId());
        Matrix4f at = ui.g.pose().last().pose();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        // A framebuffer has its first row at the bottom.
        b.addVertex(at, x, y, 0).setUv(0, 1);
        b.addVertex(at, x, y + h, 0).setUv(0, 0);
        b.addVertex(at, x + w, y + h, 0).setUv(1, 0);
        b.addVertex(at, x + w, y, 0).setUv(1, 1);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    /** Where a point of the zone is on the screen; z grows towards the viewer. */
    private Vector3f screen(float bx, float by, float bz, int x, int y, int w, int h) {
        Vector3f v = view.transformPosition(bx, by, bz, new Vector3f());
        return v.set(x + w / 2f + v.x, y + h / 2f - v.y, v.z);
    }

    private Vector3f screen(BlockPos at, float up, int x, int y, int w, int h) {
        return screen(at.getX() - zone.x1() + 0.5f, at.getY() - zone.y1() + up, at.getZ() - zone.z1() + 0.5f, x, y, w, h);
    }

    private void labels(Ui ui, int x, int y, int w, int h, double mx, double my) {
        if (exit != null) {
            Vector3f at = screen(exit, 2.4f, x, y, w, h);
            if (at.x >= x && at.x < x + w && at.y >= y && at.y < y + h) label(ui, "Exit", (int) at.x, (int) at.y, x, y, w, h, EXIT);
        }
        if (mx < x || my < y || mx >= x + w || my >= y + h) return;
        double reach = Math.max(ui.px(10), scale * 0.6);
        Vector3f found = null;
        for (Mark m : markedFor) {
            Vector3f at = screen(m.at, 0.5f, x, y, w, h);
            // Within reach; of those, one clearly closer to the mouse wins, else the one in front.
            double far = Math.hypot(at.x - mx, at.y - my);
            if (far > reach) continue;
            double best = found == null ? Double.MAX_VALUE : Math.hypot(found.x - mx, found.y - my);
            if (far < best - reach / 2 || far < best + reach / 2 && (found == null || at.z > found.z)) {
                found = at;
                hovered = m;
            }
        }
        if (hovered != null) label(ui, hovered.label, (int) mx, (int) my - ui.px(16), x, y, w, h, hovered.color | 0xFF000000);
    }

    private static void label(Ui ui, String text, int cx, int cy, int x, int y, int w, int h, int color) {
        int width = ui.width(Ui.Type.SMALL, text) + ui.px(16), height = ui.px(24);
        int left = Math.max(x, Math.min(cx - width / 2, x + w - width)), above = Math.max(y, Math.min(cy - height / 2, y + h - height));
        ui.box(left, above, width, height, Ui.SUNKEN, Ui.fade(color, 0.7f));
        ui.text(Ui.Type.SMALL, text, left, above, width, height, 0.5, Ui.TEXT);
        ui.g.flush();
    }

    // ---- Helpers of the tesselation ----

    /** Keeps the vertices of one block back, so that a model that throws halfway leaves no half quad behind. */
    private static final class Recorder implements VertexConsumer {
        private float[] v = new float[5 * 256];
        private int[] c = new int[256];
        private float ox, oy, oz;
        int size;

        void start(float ox, float oy, float oz) {
            this.ox = ox;
            this.oy = oy;
            this.oz = oz;
            size = 0;
        }

        void into(VertexConsumer out) {
            // Only whole quads.
            for (int i = 0; i < (size & ~3); i++) out.addVertex(v[i * 5], v[i * 5 + 1], v[i * 5 + 2]).setUv(v[i * 5 + 3], v[i * 5 + 4]).setColor(c[i]);
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            if (size == c.length) {
                c = Arrays.copyOf(c, size * 2);
                v = Arrays.copyOf(v, size * 10);
            }
            v[size * 5] = x + ox;
            v[size * 5 + 1] = y + oy;
            v[size * 5 + 2] = z + oz;
            c[size++] = -1;
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            c[size - 1] = a << 24 | r << 16 | g << 8 | b;
            return this;
        }

        @Override public VertexConsumer setUv(float u, float w) {
            v[size * 5 - 2] = u;
            v[size * 5 - 1] = w;
            return this;
        }

        @Override public VertexConsumer setUv1(int u, int w) {
            return this;
        }

        @Override public VertexConsumer setUv2(int u, int w) {
            return this;
        }

        @Override public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }
    }

    /** The level as the models see it: everything outside the zone is air, so the cut sides get faces. */
    private record View(ClientLevel level, Zone zone) implements BlockAndTintGetter {
        @Override public BlockState getBlockState(BlockPos p) {
            return zone.contains(p.getX(), p.getY(), p.getZ()) ? level.getBlockState(p) : Blocks.AIR.defaultBlockState();
        }

        @Override public FluidState getFluidState(BlockPos p) {
            return getBlockState(p).getFluidState();
        }

        @Override public BlockEntity getBlockEntity(BlockPos p) {
            return zone.contains(p.getX(), p.getY(), p.getZ()) ? level.getBlockEntity(p) : null;
        }

        @Override public ModelData getModelData(BlockPos p) {
            return level.getModelData(p);
        }

        @Override public float getShade(Direction d, boolean shade) {
            return level.getShade(d, shade);
        }

        @Override public LevelLightEngine getLightEngine() {
            return level.getLightEngine();
        }

        @Override public int getBrightness(net.minecraft.world.level.LightLayer layer, BlockPos p) {
            return 15;
        }

        @Override public int getRawBrightness(BlockPos p, int darken) {
            return 15;
        }

        @Override public int getBlockTint(BlockPos p, ColorResolver color) {
            return level.getBlockTint(p, color);
        }

        @Override public int getHeight() {
            return level.getHeight();
        }

        @Override public int getMinBuildHeight() {
            return level.getMinBuildHeight();
        }
    }
}
