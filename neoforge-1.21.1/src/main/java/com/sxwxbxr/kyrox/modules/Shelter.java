package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaseGuard;
import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Targets;
import com.sxwxbxr.kyrox.Use;
import com.sxwxbxr.kyrox.Weapons;
import com.sxwxbxr.kyrox.core.Bunker;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.Tags;

/** Emergency shelter: close, heal, take the own blocks back. Its key works without AutoFight too. */
public final class Shelter extends Module {
    private enum Phase { OFF, CLOSE, INSIDE, OPEN, COLLECT }

    /** Ticks with somebody in the way before it fights on instead. */
    private static final int IN_THE_WAY = 5;
    /** Ticks a creeper may keep a wall open before the shield has to do. */
    private static final int SHIELD = 6;
    private static final int GIVE_UP = 100, LONGEST_STAY = 1200, CONFIRMED = 5;

    private final Setting.Ids blocks = ids("bloecke", "Allowed blocks", true, "minecraft:cobblestone", "minecraft:cobbled_deepslate",
            "minecraft:dirt", "minecraft:stone", "minecraft:deepslate", "minecraft:netherrack", "minecraft:andesite", "minecraft:diorite",
            "minecraft:granite", "minecraft:tuff", "minecraft:blackstone", "minecraft:end_stone");
    private final Setting.Num rate = num("tempo", "Blocks per tick", 4, 1, 12, 1);

    private Phase phase = Phase.OFF;
    private BlockPos feet;
    private double dx, dz;
    private boolean byKey;
    /** Nobody is there: it stays shut until the player opens it. */
    private boolean staying;
    private int age, closed, blocked;
    private double lastHealth;
    /** Something hit through the closed walls. */
    private boolean leaky;
    /** Health when the first one hit through, and ticks for which no new walls are tried after that kept on. */
    private double leakedAt;
    private int barred;
    /** Health lost behind walls that do not hold, before running is better. */
    private static final int LEAKED = 4, BARRED = 100;
    private final Map<BlockPos, Block> placed = new LinkedHashMap<>();
    private final Set<Block> used = new HashSet<>();

    public Shelter() {
        super(Category.KAMPF, "bunker", "Emergency Shelter", true);
    }

    @Override protected void run(LocalPlayer p) {
        if (running()) {
            open();
        } else if (!usable()) {
            Modules.message(name + ": " + broken);
        } else if (!hasBlocks(p)) {
            Modules.message("Too few allowed blocks for the shelter");
        } else {
            Vec3 look = p.getLookAngle();
            start(p, look.x, look.z, true);
        }
    }

    public boolean running() {
        return phase != Phase.OFF;
    }

    /** Asked by mixin.MinecraftMixin, which would otherwise see the released attack key and stop the digging. */
    public boolean digging() {
        return phase == Phase.OPEN;
    }

    /** Asked before unattended mining, which gives it another chance after an error. */
    boolean usable() {
        failed = false;
        return broken == null;
    }

    public void start(LocalPlayer p, double threatX, double threatZ, boolean key) {
        phase = Phase.CLOSE;
        feet = p.blockPosition();
        dx = threatX;
        dz = threatZ;
        byKey = key;
        staying = false;
        age = closed = blocked = 0;
        leaky = false;
        lastHealth = p.getHealth();
        placed.clear();
        used.clear();
    }

    void stay(LocalPlayer p) {
        start(p, 1, 0, false);
        staying = true;
    }

    boolean stays() {
        return staying;
    }

    /** Being closed or closed, not on the way out. */
    boolean holding() {
        return phase == Phase.CLOSE || phase == Phase.INSIDE;
    }

    void open() {
        staying = false;
        phase = Phase.OPEN;
        age = 0;
    }

    public void reset() {
        phase = Phase.OFF;
        placed.clear();
    }

    /** Slots with allowed blocks, the most blast resistant first when a creeper is near, else the largest stack. */
    List<Integer> materials(LocalPlayer p) {
        boolean creeper = !p.level().getEntitiesOfClass(Creeper.class, p.getBoundingBox().inflate(10)).isEmpty();
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            if (!(p.getInventory().getItem(i).getItem() instanceof BlockItem b)) continue;
            BlockState s = b.getBlock().defaultBlockState();
            if (allowed(b.getBlock()) && !s.hasBlockEntity() && s.isCollisionShapeFullBlock(p.level(), p.blockPosition())) out.add(i);
        }
        Comparator<Integer> size = Comparator.comparingInt(i -> -p.getInventory().getItem(i).getCount());
        Comparator<Integer> tough = Comparator.comparingDouble(i -> -((BlockItem) p.getInventory().getItem(i).getItem()).getBlock().getExplosionResistance());
        out.sort(creeper ? tough.thenComparing(size) : size);
        return out;
    }

    /** Chosen ones and every plain stone, whatever the pack calls it. */
    public boolean allowed(Block b) {
        BlockState s = b.defaultBlockState();
        return !(b instanceof FallingBlock) && (s.is(Tags.Blocks.STONES) || s.is(Tags.Blocks.COBBLESTONES)
                || blocks.value.contains(BuiltInRegistries.BLOCK.getKey(b).toString()));
    }

    /** Ticks since the walls were begun or stood. */
    int age() {
        return age;
    }

    /** Not closed although there was time for it. */
    boolean openLong() {
        return running() && !closed() && (phase != Phase.CLOSE || age > 14);
    }

    /** The walls stand and nothing came through them. */
    public boolean closed() {
        return phase == Phase.INSIDE && !leaky;
    }

    public int stock(LocalPlayer p) {
        return materials(p).stream().mapToInt(i -> p.getInventory().getItem(i).getCount()).sum();
    }

    /** Slot with the most blocks for the shelter, which are never trash, or -1. */
    int largest(LocalPlayer p) {
        return materials(p).stream().max(Comparator.comparingInt(i -> p.getInventory().getItem(i).getCount())).orElse(-1);
    }

    public boolean canBuild(LocalPlayer p) {
        return canBuild(p, false);
    }

    /** @param last nothing else saves the player: then also close to the base, but never in it */
    boolean canBuild(LocalPlayer p, boolean last) {
        if (barred > 0 || !hasBlocks(p) || !room(p)) return false;
        BlockPos at = p.blockPosition();
        if (BaseGuard.closed(at.getX(), at.getY(), at.getZ())) return false;
        List<BlockPos> walls = plan(p, at, 1, 0).stream().map(b -> at.offset(b.x(), b.y(), b.z())).toList();
        if (walls.stream().anyMatch(b -> BaseGuard.closed(b.getX(), b.getY(), b.getZ()) || ofTheBase(p, b))) return false;
        return last || walls.stream().noneMatch(b -> BaseGuard.beside(b.getX(), b.getY(), b.getZ()));
    }

    /** Stands in the margin and would have to go for the walls. */
    private static boolean ofTheBase(LocalPlayer p, BlockPos at) {
        return BaseGuard.around(at.getX(), at.getY(), at.getZ()) && !p.level().getBlockState(at).canBeReplaced();
    }

    /** For the log, when there was no cover. */
    String state(LocalPlayer p) {
        return "shelter " + phase + " for " + age + " ticks, blocks " + hasBlocks(p) + ", room " + room(p) + ", on ground " + p.onGround() + ", open " + plan(p, p.blockPosition(), 1, 0).stream().map(b -> {
            BlockPos at = p.blockPosition().offset(b.x(), b.y(), b.z());
            return b + " " + p.level().getBlockState(at).getBlock() + " " + p.level().getEntitiesOfClass(LivingEntity.class, new AABB(at)).stream().map(e -> e == p ? "self" : e.getType().toString()).toList();
        }).toList();
    }

    private boolean hasBlocks(LocalPlayer p) {
        return broken == null && !failed && p.onGround() && stock(p) >= plan(p, p.blockPosition(), 1, 0).size();
    }

    /**
     * Whoever stands where a wall belongs keeps it open, and waiting in there costs more than fighting on.
     * Not so with creepers: half the walls are better than none, and they go out once they do not see anybody.
     */
    private static boolean room(LocalPlayer p) {
        BlockPos at = p.blockPosition();
        return plan(p, at, 1, 0).stream().allMatch(b -> p.level().getEntitiesOfClass(LivingEntity.class, new AABB(at.offset(b.x(), b.y(), b.z())),
                e -> e != p && e.isAlive() && !(e instanceof Creeper)).isEmpty());
    }

    private static List<Bunker.Pos> plan(LocalPlayer p, BlockPos feet, double dx, double dz) {
        return Bunker.plan(at -> {
            BlockPos pos = feet.offset(at.x(), at.y(), at.z());
            return p.level().getBlockState(pos).isCollisionShapeFullBlock(p.level(), pos);
        }, dx, dz);
    }

    /** Runs every tick while allowed, whether AutoFight is on or not. */
    public void step(LocalPlayer p) {
        if (barred > 0) barred--;
        if (!running()) return;
        if (!p.isAlive()) {
            reset();
            return;
        }
        age++;
        var by = p.getLastDamageSource();
        if (phase == Phase.INSIDE && !leaky && p.getHealth() < lastHealth && p.hurtTime > 0 && by != null && by.getEntity() != null) {
            leaky = true;
            leakedAt = lastHealth;
        }
        if (phase == Phase.INSIDE && leaky && !byKey && !staying && p.getHealth() <= leakedAt - LEAKED) {
            Kyrox.LOG.info("The shelter does not hold, out of it");
            barred = BARRED;
            reset();
            return;
        }
        lastHealth = p.getHealth();
        Hands.claim(this);
        switch (phase) {
            case CLOSE -> close(p);
            case INSIDE -> inside(p);
            case OPEN -> open(p);
            case COLLECT -> collect(p);
            case OFF -> {}
        }
    }

    private void close(LocalPlayer p) {
        if (!byKey && Control.playerSteers() || age > GIVE_UP || p.blockPosition().distManhattan(feet) > 1) {
            Modules.message("Shelter cancelled");
            phase = Phase.OPEN;
            age = 0;
            return;
        }
        Control.stand(byKey);
        Vec3 off = Vec3.atBottomCenterOf(feet).subtract(p.position());
        p.setDeltaMovement(clamp(off.x), p.getDeltaMovement().y, clamp(off.z));

        List<Bunker.Pos> plan = plan(p, feet, dx, dz);
        if (plan.isEmpty()) {
            // A refused block disappears again within a round trip, so the walls have to stand for a moment.
            if (++closed < CONFIRMED) return;
            int ticks = age - closed + 1;
            Kyrox.LOG.info("Shelter closed after {} ticks with {} blocks", ticks, placed.size());
            Modules.message(String.format(Locale.GERMANY, "Shelter closed after %.2f s", ticks / 20.0));
            phase = Phase.INSIDE;
            age = 0;
            return;
        }
        closed = 0;
        int left = rate.asInt();
        for (Bunker.Pos at : plan) {
            if (left == 0) break;
            if (place(p, feet.offset(at.x(), at.y(), at.z()))) left--;
        }
        push(p, plan);
        if (!running()) return;
        // Nothing could be placed: a mob stands in the way.
        if (left < rate.asInt()) {
            blocked = 0;
        } else if (!byKey && !staying && ++blocked > IN_THE_WAY && !room(p)) {
            reset();
        } else {
            strike(p, Targets.near(p, 3, false, true, false));
        }
    }

    /** A creeper where a wall belongs has to go before it blows up. The push does not depend on the charge, so any hit will do. */
    private void push(LocalPlayer p, List<Bunker.Pos> plan) {
        for (Bunker.Pos at : plan)
            for (Creeper c : p.level().getEntitiesOfClass(Creeper.class, new AABB(feet.offset(at.x(), at.y(), at.z())), LivingEntity::isAlive)) {
                if (Hands.using()) continue;
                if (!byKey && !staying && age > SHIELD && Modules.AUTO_FIGHT.shields(p, c)) {
                    Kyrox.LOG.info("A creeper keeps the wall open, shield instead");
                    reset();
                    return;
                }
                if (c.hurtTime == 0) {
                    Kyrox.LOG.info("Pushing a creeper out of the wall after {} ticks", age);
                    Hands.attack(p, c);
                }
                return;
            }
    }

    private static void strike(LocalPlayer p, List<LivingEntity> near) {
        if (near.isEmpty() || Hands.using()) return;
        int slot = Weapons.best(p, near.get(0), near.size());
        if (slot != p.getInventory().selected) Hands.select(p, slot);
        else if (p.getAttackStrengthScale(0) >= 1) Hands.attack(p, near.get(0));
    }

    private static double clamp(double v) {
        return Math.max(-0.2, Math.min(0.2, v * 0.6));
    }

    private boolean place(LocalPlayer p, BlockPos pos) {
        BlockState there = p.level().getBlockState(pos);
        if (!there.canBeReplaced()) {
            if (!ofTheBase(p, pos)) MC.gameMode.startDestroyBlock(pos, Direction.UP);
            return false;
        }
        // Asked before the block is taken in hand, or the weapon would never charge.
        if (!p.level().getEntitiesOfClass(LivingEntity.class, new AABB(pos), LivingEntity::isAlive).isEmpty()) return false;
        List<Integer> slots = materials(p);
        if (slots.isEmpty() || !put(p, pos, slots)) return false;
        Block block = p.level().getBlockState(pos).getBlock();
        placed.put(pos.immutable(), block);
        used.add(block);
        return true;
    }

    /** Places one of these blocks against a neighbour that does not open a window. */
    static boolean put(LocalPlayer p, BlockPos pos, List<Integer> slots) {
        for (Direction d : Direction.values()) {
            BlockPos next = pos.relative(d);
            BlockState s = p.level().getBlockState(next);
            if (s.canBeReplaced() || s.getMenuProvider(p.level(), next) != null || s.getCollisionShape(p.level(), next).isEmpty()) continue;
            if (!slots.contains(p.getInventory().selected) && !Hands.select(p, slots.get(0))) return false;
            ItemStack hand = p.getMainHandItem();
            if (!(hand.getItem() instanceof BlockItem item)) return false;
            Vec3 face = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(d.getNormal()).scale(0.5));
            MC.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(face, d.getOpposite(), next, false));
            if (!p.level().getBlockState(pos).is(item.getBlock())) return false;
            p.swing(InteractionHand.MAIN_HAND);
            return true;
        }
        return false;
    }

    private void inside(LocalPlayer p) {
        Control.stand(false);
        List<Bunker.Pos> holes = plan(p, feet, dx, dz);
        if (!holes.isEmpty()) {
            Kyrox.LOG.info("Shelter open again after {} ticks at {}, own block {}", age, holes, placed.containsKey(feet.offset(holes.get(0).x(), holes.get(0).y(), holes.get(0).z())));
            phase = Phase.CLOSE;
            age = closed = blocked = 0;
            return;
        }
        // Mobs need to see their victim to hit, the player does not: whoever waits outside is beaten through the wall first.
        List<LivingEntity> siege = Targets.near(p, 3, false, false, false);
        AABB here = new AABB(feet).expandTowards(0, 1, 0).deflate(0.1);
        List<LivingEntity> inside = siege.stream().filter(e -> e.getBoundingBox().intersects(here)).toList();
        // Walled in together: eating is no use before that one is dead.
        if (!inside.isEmpty() && !Control.playerSteers()) {
            Hands.release(this, p);
            strike(p, inside);
            return;
        }
        boolean healthy = p.getHealth() >= p.getMaxHealth() * 0.9;
        int slot = healthy ? -1 : Use.healing(p);
        if (slot < 0 && p.getFoodData().getFoodLevel() < 18) slot = Use.food(p);
        if (slot >= 0) Use.start(this, p, slot);
        boolean hopeless = slot < 0 && p.getFoodData().getFoodLevel() < 18 && !Hands.using();
        if (slot < 0 || healthy || leaky) strike(p, siege);
        // A creeper lights up as soon as it sees the player again.
        boolean creeper = !p.level().getEntitiesOfClass(Creeper.class, p.getBoundingBox().inflate(8), Creeper::isAlive).isEmpty();
        // The armour charges up again in here; the walls hold meanwhile.
        boolean charging = Modules.AUTO_FIGHT.active() && Modules.AUTO_FIGHT.uncharged() && Modules.AUTO_FIGHT.charging();
        if (!staying && (siege.isEmpty() && !creeper && !charging && (healthy && !Hands.using() || hopeless) || age > (charging ? 10 * LONGEST_STAY : LONGEST_STAY)) || Control.playerSteers()) {
            phase = Phase.OPEN;
            age = 0;
        }
    }

    /** Blocks of the outer side fall outside; fetches them unless enemies are near. */
    private void collect(LocalPlayer p) {
        ItemEntity next = null;
        for (ItemEntity e : p.level().getEntitiesOfClass(ItemEntity.class, p.getBoundingBox().inflate(4, 2, 4)))
            if (e.getItem().getItem() instanceof BlockItem b && used.contains(b.getBlock()) && Control.walkable(p, e.getX(), e.getZ())
                    && (next == null || p.distanceToSqr(e) < p.distanceToSqr(next))) next = e;
        if (next == null || age > 100 || !Targets.near(p, 8, false, false, false).isEmpty()) {
            // The drops of the last block need a moment to appear.
            if (next != null || age > 15) reset();
            return;
        }
        Control.move(next.getX() - p.getX(), next.getZ() - p.getZ(), false, false);
    }

    private void open(LocalPlayer p) {
        Control.stand(false);
        placed.entrySet().removeIf(e -> !p.level().getBlockState(e.getKey()).is(e.getValue()) || !p.canInteractWithBlock(e.getKey(), 0));
        if (placed.isEmpty() || age > 600) {
            MC.gameMode.stopDestroyBlock();
            phase = Phase.COLLECT;
            age = 0;
            return;
        }
        if (Hands.using()) return;
        List<LivingEntity> near = new ArrayList<>(Targets.near(p, 8, false, false, false));
        near.removeIf(e -> Targets.distance(p, e) > 3 && !p.hasLineOfSight(e));
        if (!near.isEmpty()) {
            if (Modules.AUTO_FIGHT.active() && exit(p)) {
                // Fighting needs the hands and room, a few blocks do not matter then.
                MC.gameMode.stopDestroyBlock();
                reset();
                return;
            }
            if (near.stream().anyMatch(e -> e instanceof Creeper c && c.getSwellDir() > 0)) {
                MC.gameMode.stopDestroyBlock();
                phase = Phase.CLOSE;
                age = closed = blocked = 0;
                return;
            }
            if (Targets.distance(p, near.get(0)) <= 3) {
                strike(p, near);
                return;
            }
        }
        // With enemies near one side is opened from top to bottom, which makes the quickest way out.
        BlockPos pos = near.isEmpty() ? placed.keySet().iterator().next() : placed.keySet().stream().min(Comparator.comparingInt(this::way)).orElseThrow();
        p.getInventory().selected = Items.AutoTool.best(p, p.level().getBlockState(pos));
        Control.look(p, Vec3.atCenterOf(pos));
        if (MC.gameMode.continueDestroyBlock(pos, Direction.UP)) p.swing(InteractionHand.MAIN_HAND);
    }

    private int way(BlockPos b) {
        int x = b.getX() - feet.getX(), y = b.getY() - feet.getY(), z = b.getZ() - feet.getZ();
        return Math.abs(x) + Math.abs(z) == 1 && (y == 0 || y == 1) ? 3 * x + z : 9;
    }

    private static boolean exit(LocalPlayer p) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (Control.walkable(p, p.getX() + d.getStepX(), p.getZ() + d.getStepZ())) return true;
        return false;
    }
}
