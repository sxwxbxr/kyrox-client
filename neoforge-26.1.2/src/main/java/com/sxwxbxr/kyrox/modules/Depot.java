package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Targets;
import com.sxwxbxr.kyrox.Use;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Puts what was mined into chests the player brought along. Opens only chests it has placed itself. */
final class Depot {
    private enum Phase { OFF, PLACED, OPEN, STORE }

    /** Allowed blocks that stay in the inventory for bridges and the shelter. */
    private static final int BLOCKS_KEPT = 64;
    /** Ticks: a refused block is gone again, the window has answered, its content has arrived, next try after a failure. */
    private static final int CONFIRMED = 10, ANSWER = 60, CONTENT = 5, PAUSE = 100;

    private final Consumer<BlockPos> stored;
    /** What the player had at the start stays with them. */
    private final Map<Item, Integer> own = new HashMap<>();
    private Phase phase = Phase.OFF;
    private BlockPos chest;
    private int age, next, moved, wait;
    /** Ticks in which a chest clicked before an interruption may still open. */
    private int late;
    /** Interrupted, so there is more to put into this chest. */
    private boolean pending;

    /** @param stored told where something was put */
    Depot(Consumer<BlockPos> stored) {
        this.stored = stored;
    }

    void begin(LocalPlayer p) {
        own.clear();
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (!s.isEmpty()) own.merge(s.getItem(), s.getCount(), Integer::sum);
        }
        phase = Phase.OFF;
        chest = null;
        wait = late = 0;
        pending = false;
    }

    boolean running() {
        return phase != Phase.OFF;
    }

    static int chests(LocalPlayer p) {
        return p.getInventory().countItem(Items.CHEST);
    }

    /** Leaves the window; the chest is used again later. */
    void stop(LocalPlayer p) {
        if (phase == Phase.STORE) {
            if (p != null && p.containerMenu instanceof ChestMenu) p.closeContainer();
            if (moved > 0) stored.accept(chest);
            pending = true;
        }
        if (phase == Phase.OPEN) late = ANSWER;
        phase = Phase.OFF;
    }

    private static boolean enemies(LocalPlayer p) {
        return Targets.near(p, 8, true, false, false).stream().anyMatch(e -> Targets.distance(p, e) < 4 || p.hasLineOfSight(e));
    }

    /** Called every tick while mining. @param wanted the inventory is nearly full @param busy fighting, eating or in the shelter */
    void tick(LocalPlayer p, boolean wanted, boolean busy) {
        if (wait > 0) wait--;
        if (late > 0 && !running()) {
            late--;
            if (p.containerMenu instanceof ChestMenu) {
                p.closeContainer();
                late = 0;
            }
            return;
        }
        if (!running() && (!wanted && !(pending && chest != null && there(p)) || wait > 0)) return;
        if (busy || enemies(p)) {
            stop(p);
            return;
        }
        age++;
        switch (phase) {
            case OFF -> start(p);
            case PLACED -> {
                if (!there(p)) fail("the chest was refused");
                else if (age >= CONFIRMED) go(Phase.OPEN);
            }
            case OPEN -> open(p);
            case STORE -> store(p);
        }
    }

    private void go(Phase to) {
        phase = to;
        age = 0;
    }

    private void fail(String why) {
        Kyrox.LOG.info("Storing failed: {}", why);
        chest = null;
        pending = false;
        wait = PAUSE;
        phase = Phase.OFF;
    }

    private boolean there(LocalPlayer p) {
        return p.level().getBlockState(chest).is(Blocks.CHEST) && p.isWithinBlockInteractionRange(chest, 0);
    }

    private void start(LocalPlayer p) {
        if (Minecraft.getInstance().screen != null || !p.onGround()) return;
        if (chest != null && there(p)) {
            go(Phase.OPEN);
            return;
        }
        int slot = Use.find(p, s -> s.is(Items.CHEST) ? 1 : 0);
        BlockPos at = slot < 0 ? null : spot(p);
        if (at == null || !Hands.claim(this)) return;
        Control.look(p, Vec3.atCenterOf(at));
        if (!Shelter.put(p, at, List.of(slot))) {
            wait = PAUSE / 10;
            return;
        }
        chest = at;
        go(Phase.PLACED);
    }

    /** Nearest free place in sight where a chest opens and does not join another one. */
    private static BlockPos spot(LocalPlayer p) {
        BlockPos best = null;
        for (BlockPos at : BlockPos.betweenClosed(p.blockPosition().offset(-2, -1, -2), p.blockPosition().offset(2, 1, 2))) {
            var s = p.level().getBlockState(at);
            if (!s.canBeReplaced() || !s.getFluidState().isEmpty() || p.level().getBlockState(at.above()).isRedstoneConductor(p.level(), at.above())) continue;
            if (Direction.Plane.HORIZONTAL.stream().anyMatch(d -> p.level().getBlockState(at.relative(d)).is(Blocks.CHEST))) continue;
            if (!p.level().getEntitiesOfClass(LivingEntity.class, new AABB(at)).isEmpty()) continue;
            if (p.level().clip(new ClipContext(p.getEyePosition(), Vec3.atCenterOf(at), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
            // On the ground rather than in the air, so that it is found again.
            if (p.level().getBlockState(at.below()).getCollisionShape(p.level(), at.below()).isEmpty()) continue;
            if (best == null || at.distSqr(p.blockPosition()) < best.distSqr(p.blockPosition())) best = at.immutable();
        }
        return best;
    }

    private void open(LocalPlayer p) {
        if (p.containerMenu instanceof ChestMenu) {
            go(Phase.STORE);
            next = moved = 0;
            pending = false;
        } else if (!there(p) || age > ANSWER) {
            fail("the chest does not open");
        } else if (age % 20 == 1 && Hands.claim(this)) {
            Control.look(p, Vec3.atCenterOf(chest));
            Minecraft.getInstance().gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(chest).add(0, 0.4, 0), Direction.UP, chest, false));
        }
    }

    private void store(LocalPlayer p) {
        if (!(p.containerMenu instanceof ChestMenu m)) {
            fail("the window was closed");
            return;
        }
        if (age < CONTENT) return;
        for (; next < m.slots.size(); next++) {
            Slot s = m.slots.get(next);
            int before = s.getItem().getCount();
            if (s.container != p.getInventory() || !spare(p, s.getItem())) continue;
            Minecraft.getInstance().gameMode.handleContainerInput(m.containerId, next, 0, ContainerInput.QUICK_MOVE, p);
            if (s.getItem().getCount() < before) moved++;
            next++;
            return;
        }
        boolean full = m.slots.stream().noneMatch(s -> s.container != p.getInventory() && !s.hasItem());
        p.closeContainer();
        phase = Phase.OFF;
        Kyrox.LOG.info("Stored {} stacks at {}", moved, chest);
        if (moved > 0) stored.accept(chest);
        else if (!full) wait = PAUSE;
        if (full) chest = null;
    }

    private boolean spare(LocalPlayer p, ItemStack s) {
        if (s.isEmpty() || s.is(Items.CHEST) || com.sxwxbxr.kyrox.modules.Items.AutoTotem.totem(s)) return false;
        if (s.getItem() instanceof BlockItem b && Modules.SHELTER.allowed(b.getBlock())) return Modules.SHELTER.stock(p) - s.getCount() >= BLOCKS_KEPT;
        return p.getInventory().countItem(s.getItem()) - s.getCount() >= own.getOrDefault(s.getItem(), 0);
    }
}
