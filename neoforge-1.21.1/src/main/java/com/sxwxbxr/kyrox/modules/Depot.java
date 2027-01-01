package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaseGuard;
import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Stores;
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
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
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

/** Puts what was mined into the backpacks the player carries, then into chests brought along. Opens only chests it has placed itself. */
final class Depot {
    private enum Phase { OFF, BAG, PLACED, OPEN, STORE }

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
    /** Ticks in which a window asked for before an interruption may still open. */
    private int late;
    /** The backpack to fill next; behind the last one it is the turn of the chests. */
    private int bag;
    private boolean inBag;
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
        wait = bag = late = 0;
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
            if (p != null && open(p, inBag)) p.closeContainer();
            if (moved > 0 && !inBag) stored.accept(chest);
            pending = !inBag;
        }
        if (phase == Phase.BAG || phase == Phase.OPEN) {
            inBag = phase == Phase.BAG;
            late = ANSWER;
        }
        phase = Phase.OFF;
    }

    static boolean enemies(LocalPlayer p) {
        return Targets.near(p, 8, true, false, false).stream().anyMatch(e -> Targets.distance(p, e) < 4 || p.hasLineOfSight(e));
    }

    /** Called every tick while mining. @param wanted the inventory is nearly full @param busy fighting, eating or in the shelter */
    void tick(LocalPlayer p, boolean wanted, boolean busy) {
        if (wait > 0) wait--;
        if (late > 0 && !running()) {
            late--;
            if (open(p, inBag)) {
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
            case BAG -> {
                if (age == 1) Stores.openBackpack(p, bag);
                if (open(p, true)) {
                    inBag = true;
                    next = moved = 0;
                    go(Phase.STORE);
                } else if (age > ANSWER) {
                    Kyrox.LOG.info("Backpack {} does not open", bag);
                    bag++;
                    phase = Phase.OFF;
                }
            }
            case PLACED -> {
                if (!there(p)) fail("the chest was refused");
                else if (age >= CONFIRMED) go(Phase.OPEN);
            }
            case OPEN -> openChest(p);
            case STORE -> store(p);
        }
    }

    private void go(Phase to) {
        phase = to;
        age = 0;
    }

    private void fail(String why) {
        Kyrox.LOG.info("Storing failed: {}", why);
        if (!inBag) {
            chest = null;
            pending = false;
        }
        inBag = false;
        wait = PAUSE;
        phase = Phase.OFF;
    }

    private boolean there(LocalPlayer p) {
        return p.level().getBlockState(chest).is(Blocks.CHEST) && p.canInteractWithBlock(chest, 0);
    }

    private void start(LocalPlayer p) {
        if (Minecraft.getInstance().screen != null || !p.onGround()) return;
        if (bag < Stores.backpacks(p)) {
            go(Phase.BAG);
            return;
        }
        if (chest != null && there(p)) {
            go(Phase.OPEN);
            return;
        }
        if (bag > 0 && chests(p) == 0) {
            // Somebody may have emptied them meanwhile.
            bag = 0;
            wait = 12 * PAUSE;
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
    static BlockPos spot(LocalPlayer p) {
        BlockPos best = null;
        for (BlockPos at : BlockPos.betweenClosed(p.blockPosition().offset(-2, -1, -2), p.blockPosition().offset(2, 1, 2))) {
            var s = p.level().getBlockState(at);
            if (!s.canBeReplaced() || BaseGuard.avoided(at.getX(), at.getY(), at.getZ()) || !s.getFluidState().isEmpty() || p.level().getBlockState(at.above()).isRedstoneConductor(p.level(), at.above())) continue;
            if (Direction.Plane.HORIZONTAL.stream().anyMatch(d -> p.level().getBlockState(at.relative(d)).is(Blocks.CHEST))) continue;
            if (!p.level().getEntitiesOfClass(LivingEntity.class, new AABB(at)).isEmpty()) continue;
            if (p.level().clip(new ClipContext(p.getEyePosition(), Vec3.atCenterOf(at), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() != HitResult.Type.MISS) continue;
            // On the ground rather than in the air, so that it is found again.
            if (p.level().getBlockState(at.below()).getCollisionShape(p.level(), at.below()).isEmpty()) continue;
            if (best == null || at.distSqr(p.blockPosition()) < best.distSqr(p.blockPosition())) best = at.immutable();
        }
        return best;
    }

    private static boolean open(LocalPlayer p, boolean bag) {
        return bag ? Stores.BACKPACK.isOpen(p) : p.containerMenu instanceof ChestMenu;
    }

    private void openChest(LocalPlayer p) {
        if (open(p, false)) {
            inBag = false;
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
        if (!open(p, inBag)) {
            fail("the window was closed");
            return;
        }
        AbstractContainerMenu m = p.containerMenu;
        if (age < CONTENT) return;
        for (; next < m.slots.size(); next++) {
            Slot s = m.slots.get(next);
            int before = s.getItem().getCount();
            if (s.container != p.getInventory() || !spare(p, s.getItem())) continue;
            Minecraft.getInstance().gameMode.handleInventoryMouseClick(m.containerId, s.index, 0, ClickType.QUICK_MOVE, p);
            if (s.getItem().getCount() < before) moved++;
            next++;
            return;
        }
        if (inBag) {
            boolean left = m.slots.stream().anyMatch(s -> s.container == p.getInventory() && spare(p, s.getItem()));
            p.closeContainer();
            phase = Phase.OFF;
            Kyrox.LOG.info("Stored {} stacks in backpack {}{}", moved, bag, left ? ", it takes no more" : "");
            if (left) bag++;
            else if (moved == 0) wait = PAUSE;
            return;
        }
        bag = 0;
        boolean full = m.slots.stream().noneMatch(s -> s.container != p.getInventory() && !s.hasItem());
        p.closeContainer();
        phase = Phase.OFF;
        Kyrox.LOG.info("Stored {} stacks at {}", moved, chest);
        if (moved > 0) stored.accept(chest);
        else if (!full) wait = PAUSE;
        if (full) chest = null;
    }

    boolean spare(LocalPlayer p, ItemStack s) {
        if (s.isEmpty() || s.is(Items.CHEST) || Stores.BACKPACK.device(s) || com.sxwxbxr.kyrox.modules.Items.AutoTotem.totem(s)) return false;
        // Mining for an order: named and enchanted ones stay with the player and do not stand in for the plain ones.
        if (Modules.PROCURE.running()) {
            String id = com.sxwxbxr.kyrox.Recipes.id(s);
            if (s.getComponentsPatch().isEmpty() ? Procure.own(p).getOrDefault(id, 0) - s.getCount() < Modules.PROCURE.needed(id) : own.containsKey(s.getItem())) return false;
        }
        if (p.getInventory().countItem(s.getItem()) - s.getCount() < Modules.RESTOCK.needed(s)) return false;
        if (s.getItem() instanceof BlockItem b && Modules.SHELTER.allowed(b.getBlock())) return Modules.SHELTER.stock(p) - s.getCount() >= BLOCKS_KEPT;
        return p.getInventory().countItem(s.getItem()) - s.getCount() >= own.getOrDefault(s.getItem(), 0);
    }
}
