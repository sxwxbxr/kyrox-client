package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.Targets;
import com.sxwxbxr.kyrox.Use;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** Puts what was mined into chests the player brought along. Opens only chests it has placed itself. */
final class Depot {
    private enum Phase { OFF, PLACED, OPEN, STORE }

    private static final Item CHEST = Item.getItemFromBlock(Blocks.CHEST);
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

    void begin(EntityPlayerSP p) {
        own.clear();
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.inventory.getStackInSlot(i);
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

    private static int count(EntityPlayerSP p, Item item) {
        return p.inventory.mainInventory.stream().filter(s -> s.getItem() == item).mapToInt(ItemStack::getCount).sum();
    }

    private static Vec3d center(BlockPos at) {
        return new Vec3d(at).add(0.5, 0.5, 0.5);
    }

    static int chests(EntityPlayerSP p) {
        return count(p, CHEST);
    }

    /** Leaves the window; the chest is used again later. */
    void stop(EntityPlayerSP p) {
        if (phase == Phase.STORE) {
            if (p != null && p.openContainer instanceof ContainerChest) p.closeScreen();
            if (moved > 0) stored.accept(chest);
            pending = true;
        }
        if (phase == Phase.OPEN) late = ANSWER;
        phase = Phase.OFF;
    }

    static boolean enemies(EntityPlayerSP p) {
        return Targets.near(p, 8, true, false, false).stream().anyMatch(e -> Targets.distance(p, e) < 4 || p.canEntityBeSeen(e));
    }

    /** Called every tick while mining. @param wanted the inventory is nearly full @param busy fighting, eating or in the shelter */
    void tick(EntityPlayerSP p, boolean wanted, boolean busy) {
        if (wait > 0) wait--;
        if (late > 0 && !running()) {
            late--;
            if (p.openContainer instanceof ContainerChest) {
                p.closeScreen();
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

    private boolean there(EntityPlayerSP p) {
        return p.world.getBlockState(chest).getBlock() == Blocks.CHEST && p.getDistanceSqToCenter(chest) < 16;
    }

    private void start(EntityPlayerSP p) {
        if (Minecraft.getMinecraft().currentScreen != null || !p.onGround) return;
        if (chest != null && there(p)) {
            go(Phase.OPEN);
            return;
        }
        int slot = Use.find(p, s -> s.getItem() == CHEST ? 1 : 0);
        BlockPos at = slot < 0 ? null : spot(p);
        if (at == null || !Hands.claim(this)) return;
        Control.look(p, center(at));
        if (!Shelter.put(p, at, java.util.Collections.singletonList(slot))) {
            wait = PAUSE / 10;
            return;
        }
        chest = at;
        go(Phase.PLACED);
    }

    /** Nearest free place in sight where a chest opens and does not join another one. */
    static BlockPos spot(EntityPlayerSP p) {
        BlockPos best = null;
        BlockPos feet = new BlockPos(p);
        for (BlockPos at : BlockPos.getAllInBox(feet.add(-2, -1, -2), feet.add(2, 1, 2))) {
            var s = p.world.getBlockState(at);
            if (!s.getBlock().isReplaceable(p.world, at) || s.getMaterial().isLiquid() || p.world.getBlockState(at.up()).doesSideBlockChestOpening(p.world, at.up(), EnumFacing.DOWN)) continue;
            boolean joins = false;
            for (EnumFacing d : EnumFacing.HORIZONTALS) joins |= p.world.getBlockState(at.offset(d)).getBlock() == Blocks.CHEST;
            if (joins || !p.world.getEntitiesWithinAABB(EntityLivingBase.class, new AxisAlignedBB(at)).isEmpty()) continue;
            if (p.world.rayTraceBlocks(p.getPositionEyes(1), center(at), false, true, false) != null) continue;
            // On the ground rather than in the air, so that it is found again.
            if (p.world.getBlockState(at.down()).getCollisionBoundingBox(p.world, at.down()) == null) continue;
            if (best == null || at.distanceSq(feet) < best.distanceSq(feet)) best = at.toImmutable();
        }
        return best;
    }

    private void open(EntityPlayerSP p) {
        if (p.openContainer instanceof ContainerChest) {
            go(Phase.STORE);
            next = moved = 0;
            pending = false;
        } else if (!there(p) || age > ANSWER) {
            fail("the chest does not open");
        } else if (age % 20 == 1 && Hands.claim(this)) {
            Control.look(p, center(chest));
            Minecraft.getMinecraft().playerController.processRightClickBlock(p, Minecraft.getMinecraft().world, chest, EnumFacing.UP, center(chest).add(0, 0.4, 0), EnumHand.MAIN_HAND);
        }
    }

    private void store(EntityPlayerSP p) {
        Container m = p.openContainer;
        if (!(m instanceof ContainerChest)) {
            fail("the window was closed");
            return;
        }
        if (age < CONTENT) return;
        for (; next < m.inventorySlots.size(); next++) {
            Slot s = m.inventorySlots.get(next);
            int before = s.getStack().getCount();
            if (s.inventory != p.inventory || !spare(p, s.getStack())) continue;
            Minecraft.getMinecraft().playerController.windowClick(m.windowId, next, 0, ClickType.QUICK_MOVE, p);
            if (s.getStack().getCount() < before) moved++;
            next++;
            return;
        }
        boolean full = m.inventorySlots.stream().noneMatch(s -> s.inventory != p.inventory && !s.getHasStack());
        p.closeScreen();
        phase = Phase.OFF;
        Kyrox.LOG.info("Stored {} stacks at {}", moved, chest);
        if (moved > 0) stored.accept(chest);
        else if (!full) wait = PAUSE;
        if (full) chest = null;
    }

    private boolean spare(EntityPlayerSP p, ItemStack s) {
        if (s.isEmpty() || s.getItem() == CHEST || Items.AutoTotem.totem(s)) return false;
        if (Recipes.count(p, Recipes.id(s)) - s.getCount() < Modules.RESTOCK.needed(s)) return false;
        if (s.getItem() instanceof ItemBlock && Modules.SHELTER.allowed(((ItemBlock) s.getItem()).getBlock())) return Modules.SHELTER.stock(p) - s.getCount() >= BLOCKS_KEPT;
        return count(p, s.getItem()) - s.getCount() >= own.getOrDefault(s.getItem(), 0);
    }
}
