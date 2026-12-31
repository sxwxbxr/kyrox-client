package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Use;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.Zone;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.TrappedChestBlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The way from the mine into the marked base and back. From the start point on nothing is dug or placed. */
public final class Home extends Module {
    enum Result { GOING, DONE, FAILED }

    private enum Leg { OFF, OUT, IN, OPEN, WORK, BACK }

    /** Ticks: without a step before the way is asked for again, for a window to open, for its content to arrive. */
    private static final int STUCK = 200, ANSWER = 60, CONTENT = 5;
    private static final int TRIES = 4;

    private final Setting.Spot corner1 = spot("ecke1", "Basis, erste Ecke"), corner2 = spot("ecke2", "Basis, gegenüberliegende Ecke");
    private final Setting.Spot start = spot("start", "Startpunkt vor der Basis");
    private final Setting.Spot room1 = spot("lager1", "Kistenraum, erste Ecke"), room2 = spot("lager2", "Kistenraum, gegenüberliegende Ecke");
    private final Setting.Num meals = num("essen", "Essen mitnehmen", 32, 8, 128, 8);

    private Leg leg = Leg.OFF;
    private final List<BlockPos> chests = new ArrayList<>();
    private BlockPos chest;
    private int age, still, tries, next, moved, unreachable;
    private Vec3 place;
    private String problem = "";
    /** What is mined, for the choice of a tool. */
    private Predicate<LocalPlayer> tooled;
    private Predicate<ItemStack> fits;

    public Home() {
        super(Category.BARITONE, "heimkehr", "Heimkehren");
    }

    /** The marked base, or null. */
    public Zone base() {
        return Zone.between(corner1.value, corner2.value);
    }

    private Zone room() {
        return Zone.between(room1.value, room2.value);
    }

    public boolean running() {
        return leg != Leg.OFF;
    }

    /** Between the start point and the chests, where it must not build a shelter either. */
    boolean inside() {
        return leg == Leg.IN || leg == Leg.OPEN || leg == Leg.WORK || leg == Leg.BACK;
    }

    String problem() {
        return problem;
    }

    /** @return what is wrong with the marks, or null */
    String incomplete() {
        Zone base = base(), room = room();
        Zone.Spot gate = Zone.Spot.read(start.value);
        if (base == null) return "die Basis ist nicht markiert";
        if (gate == null) return "der Startpunkt fehlt";
        if (room == null) return "der Kistenraum ist nicht markiert";
        if (!gate.dimension().equals(base.dimension()) || !room.dimension().equals(base.dimension())) return "Basis, Startpunkt und Kistenraum liegen nicht in derselben Dimension";
        if (base.contains(gate)) return "der Startpunkt liegt in der Basis";
        return null;
    }

    /** Switched on, marked, and in the same dimension. */
    boolean ready(LocalPlayer p) {
        return active() && incomplete() == null && base().dimension().equals(p.level().dimension().location().getPath());
    }

    /** @param tooled a usable tool is there @param fits this one would be */
    void go(LocalPlayer p, Predicate<LocalPlayer> tooled, Predicate<ItemStack> fits) {
        this.tooled = tooled;
        this.fits = fits;
        unreachable = 0;
        chests.clear();
        Kyrox.LOG.info("Way home from {}", p.blockPosition().toShortString());
        enter(p, Leg.OUT);
    }

    void stop(LocalPlayer p) {
        if (leg == Leg.WORK && p != null) p.closeContainer();
        leg = Leg.OFF;
        BaritoneLink.gentle(false);
    }

    private void enter(LocalPlayer p, Leg to) {
        leg = to;
        tries = 0;
        walk(p);
    }

    /** Asks Baritone for the way of this leg. */
    private void walk(LocalPlayer p) {
        age = still = 0;
        place = p.position();
        BaritoneLink.stop();
        BaritoneLink.gentle(leg != Leg.OUT);
        if (leg == Leg.OUT || leg == Leg.BACK) {
            Zone.Spot s = Zone.Spot.read(start.value);
            BaritoneLink.go(s.x(), s.y(), s.z());
        } else if (leg == Leg.IN) {
            BaritoneLink.beside(chest.getX(), chest.getY(), chest.getZ());
        }
    }

    private Result fail(LocalPlayer p, String why) {
        problem = why;
        Kyrox.LOG.info("Way home failed: {}, at {}, {}", why, p.blockPosition().toShortString(), BaritoneLink.describe());
        return Result.FAILED;
    }

    /** Every tick. @param busy fighting, eating or in the shelter */
    Result step(LocalPlayer p, boolean busy) {
        if (busy) {
            if (leg == Leg.WORK || leg == Leg.OPEN) {
                if (leg == Leg.WORK) p.closeContainer();
                leg = Leg.OPEN;
                age = 0;
            }
            still = 0;
            return Result.GOING;
        }
        age++;
        return switch (leg) {
            case OFF -> Result.DONE;
            case OUT, BACK -> {
                Zone.Spot s = Zone.Spot.read(start.value);
                if (p.blockPosition().distManhattan(new BlockPos(s.x(), s.y(), s.z())) > 1 || !p.onGround()) yield walking(p);
                if (leg == Leg.BACK) {
                    BaritoneLink.stop();
                    BaritoneLink.gentle(false);
                    leg = Leg.OFF;
                    Kyrox.LOG.info("Back at the start point");
                    yield Result.DONE;
                }
                yield begin(p);
            }
            case IN -> {
                if (!p.canInteractWithBlock(chest, 0) || BaritoneLink.pathing() || !p.onGround()) yield walking(p);
                leg = Leg.OPEN;
                age = 0;
                yield Result.GOING;
            }
            case OPEN -> {
                open(p);
                yield Result.GOING;
            }
            case WORK -> {
                work(p);
                yield Result.GOING;
            }
        };
    }

    private Result walking(LocalPlayer p) {
        if (p.position().distanceTo(place) > 2) {
            place = p.position();
            still = 0;
        } else {
            still += BaritoneLink.working() ? 1 : 5;
        }
        if (still < STUCK) return Result.GOING;
        if (++tries < TRIES) {
            Kyrox.LOG.info("No step on the way home at {}: {}", p.blockPosition().toShortString(), BaritoneLink.describe());
            walk(p);
            return Result.GOING;
        }
        if (leg != Leg.IN) return fail(p, leg == Leg.OUT ? "Kein Weg zum Startpunkt" : "Kein Rückweg zum Startpunkt ohne Abbauen");
        // One chest behind a machine does not spoil the others.
        unreachable++;
        Kyrox.LOG.info("Chest out of reach: {}", chest.toShortString());
        return another(p) ? Result.GOING : fail(p, "Kein Weg zu den Kisten ohne Abbauen");
    }

    /** At the start point: which chests are there. */
    private Result begin(LocalPlayer p) {
        Zone room = room();
        chests.clear();
        for (int cx = SectionPos.blockToSectionCoord(room.x1()); cx <= SectionPos.blockToSectionCoord(room.x2()); cx++)
            for (int cz = SectionPos.blockToSectionCoord(room.z1()); cz <= SectionPos.blockToSectionCoord(room.z2()); cz++)
                for (BlockEntity e : p.level().getChunk(cx, cz).getBlockEntities().values()) {
                    BlockPos at = e.getBlockPos();
                    if (room.contains(at.getX(), at.getY(), at.getZ()) && storage(e)) chests.add(at.immutable());
                }
        chests.sort(Comparator.comparingDouble(at -> at.distSqr(p.blockPosition())));
        Kyrox.LOG.info("At the start point, chests: {}", chests.size());
        if (chests.isEmpty()) return fail(p, "Im Kistenraum steht keine Kiste");
        chest = null;
        another(p);
        return Result.GOING;
    }

    private static boolean storage(BlockEntity e) {
        if (e instanceof TrappedChestBlockEntity) return false;
        return e instanceof ChestBlockEntity || e instanceof BarrelBlockEntity || BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(e.getType()).getNamespace().equals("sophisticatedstorage");
    }

    /** The next chest while there is something to do, else false. */
    private boolean another(LocalPlayer p) {
        if (chests.isEmpty() || !wants(p)) return false;
        chest = chests.remove(0);
        enter(p, Leg.IN);
        return true;
    }

    private boolean wants(LocalPlayer p) {
        return !tooled.test(p) || Use.meals(p) < meals.value || spares(p);
    }

    private static boolean spares(LocalPlayer p) {
        for (int i = 0; i < 36; i++) if (Modules.AFK_MINING.spare(p, p.getInventory().getItem(i))) return true;
        return false;
    }

    private void open(LocalPlayer p) {
        if (p.containerMenu != p.inventoryMenu) {
            leg = Leg.WORK;
            age = next = moved = 0;
        } else if (age > ANSWER) {
            Kyrox.LOG.info("Chest does not open: {}", chest.toShortString());
            advance(p);
        } else if (age % 20 == 1 && Hands.claim(this)) {
            Control.look(p, Vec3.atCenterOf(chest));
            MC.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(chest), net.minecraft.core.Direction.UP, chest, false));
        }
    }

    /** First everything into the chest, then what is missing out of it, one click per tick. */
    private void work(LocalPlayer p) {
        AbstractContainerMenu m = p.containerMenu;
        if (m == p.inventoryMenu) {
            advance(p);
            return;
        }
        if (age < CONTENT) return;
        for (; next < 2 * m.slots.size(); next++) {
            Slot s = m.slots.get(next % m.slots.size());
            boolean own = s.container == p.getInventory(), out = next >= m.slots.size();
            if (!s.hasItem() || own == out || !(out ? missing(p, s.getItem()) : Modules.AFK_MINING.spare(p, s.getItem()))) continue;
            int before = s.getItem().getCount();
            MC.gameMode.handleInventoryMouseClick(m.containerId, s.index, 0, ClickType.QUICK_MOVE, p);
            if (s.getItem().getCount() < before) moved++;
            next++;
            return;
        }
        p.closeContainer();
        Kyrox.LOG.info("Moved {} stacks at chest {}", moved, chest.toShortString());
        advance(p);
    }

    /** Enchanted and named things are the player's own. */
    private boolean missing(LocalPlayer p, ItemStack s) {
        if (s.isEnchanted() || s.has(DataComponents.CUSTOM_NAME)) return false;
        return Use.meal(s) && Use.meals(p) < meals.value || !tooled.test(p) && fits.test(s);
    }

    private void advance(LocalPlayer p) {
        if (!another(p)) enter(p, Leg.BACK);
    }

    @Override protected void onEnable(LocalPlayer p) {
        String why = incomplete();
        if (why != null) Modules.message("Heimkehren: " + why);
    }

    @Override protected void onDisable(LocalPlayer p) {
        if (running()) stop(p);
    }
}
