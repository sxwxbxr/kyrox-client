package com.sxwxbxr.kyrox.modules;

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
import net.minecraft.block.Block;
import net.minecraft.block.BlockFalling;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.CPacketPlayerDigging;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.oredict.OreDictionary;

/** Emergency shelter: close, heal, take the own blocks back. Its key works without AutoFight too. */
public final class Shelter extends Module {
    private enum Phase { OFF, CLOSE, INSIDE, OPEN, COLLECT }

    /** Ticks with somebody in the way before it fights on instead. */
    private static final int IN_THE_WAY = 5;
    /** Ticks a creeper may keep a wall open before the shield has to do. */
    private static final int SHIELD = 6;
    private static final int GIVE_UP = 100, LONGEST_STAY = 1200, CONFIRMED = 5;

    private final Setting.Ids blocks = ids("bloecke", "Erlaubte Blöcke", true, "minecraft:cobblestone", "minecraft:dirt", "minecraft:stone",
            "minecraft:netherrack", "minecraft:end_stone");
    private final Setting.Num rate = num("tempo", "Blöcke pro Tick", 4, 1, 12, 1);

    private Phase phase = Phase.OFF;
    private BlockPos feet;
    BlockPos digging;
    private double dx, dz;
    private boolean byKey, breached;
    /** Nobody is there: it stays shut until the player opens it. */
    private boolean staying;
    private int age, closed, blocked, dug;
    private final Map<BlockPos, Block> placed = new LinkedHashMap<>();
    private final Set<Block> used = new HashSet<>();

    public Shelter() {
        super(Category.KAMPF, "bunker", "Notbunker", true);
    }

    @Override protected void run(EntityPlayerSP p) {
        failed = false;
        if (running()) {
            open();
        } else if (!hasBlocks(p)) {
            Modules.message("Zu wenig erlaubte Blöcke für den Bunker");
        } else {
            Vec3d look = p.getLookVec();
            start(p, look.x, look.z, true);
        }
    }

    public boolean running() {
        return phase != Phase.OFF;
    }

    public void start(EntityPlayerSP p, double threatX, double threatZ, boolean key) {
        phase = Phase.CLOSE;
        feet = new BlockPos(p);
        dx = threatX;
        dz = threatZ;
        byKey = key;
        staying = false;
        age = closed = blocked = 0;
        digging = null;
        breached = false;
        placed.clear();
        used.clear();
    }

    void stay(EntityPlayerSP p) {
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
        digging = null;
        placed.clear();
    }

    private static Block block(ItemStack s) {
        return ((ItemBlock) s.getItem()).getBlock();
    }

    /** Slots with allowed blocks, the most blast resistant first when a creeper is near, else the largest stack. */
    List<Integer> materials(EntityPlayerSP p) {
        boolean creeper = !p.world.getEntitiesWithinAABB(EntityCreeper.class, p.getEntityBoundingBox().grow(10)).isEmpty();
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack stack = p.inventory.getStackInSlot(i);
            if (!(stack.getItem() instanceof ItemBlock)) continue;
            Block b = block(stack);
            IBlockState s = b.getDefaultState();
            if (allowed(b) && !b.hasTileEntity(s) && s.isFullCube()) out.add(i);
        }
        Comparator<Integer> size = Comparator.comparingInt(i -> -p.inventory.getStackInSlot(i).getCount());
        Comparator<Integer> tough = Comparator.comparingDouble(i -> -block(p.inventory.getStackInSlot(i)).getExplosionResistance(null));
        out.sort(creeper ? tough.thenComparing(size) : size);
        return out;
    }

    /** Chosen ones and every plain stone, whatever the pack calls it. */
    public boolean allowed(Block b) {
        if (b instanceof BlockFalling) return false;
        if (blocks.value.contains(String.valueOf(b.getRegistryName()))) return true;
        ItemStack s = new ItemStack(b);
        if (s.isEmpty()) return false;
        for (int id : OreDictionary.getOreIDs(s)) if (List.of("stone", "cobblestone").contains(OreDictionary.getOreName(id))) return true;
        return false;
    }

    /** Ticks since the walls were begun or stood. */
    int age() {
        return age;
    }

    /** Not closed although there was time for it. */
    boolean openLong() {
        return running() && !closed() && (phase != Phase.CLOSE || age > 14);
    }

    /** The walls stand and nothing hits through them. */
    public boolean closed() {
        return phase == Phase.INSIDE && !breached;
    }

    public int stock(EntityPlayerSP p) {
        return materials(p).stream().mapToInt(i -> p.inventory.getStackInSlot(i).getCount()).sum();
    }

    /** Slot with the most blocks for the shelter, which are never trash, or -1. */
    int largest(EntityPlayerSP p) {
        return materials(p).stream().max(Comparator.comparingInt(i -> p.inventory.getStackInSlot(i).getCount())).orElse(-1);
    }

    public boolean canBuild(EntityPlayerSP p) {
        return hasBlocks(p) && room(p);
    }

    /** For the log, when there was no cover. */
    String state(EntityPlayerSP p) {
        return "shelter " + phase + " for " + age + " ticks, blocks " + hasBlocks(p) + ", room " + room(p) + ", on ground " + p.onGround + ", open " + plan(p, new BlockPos(p), 1, 0).stream().map(b -> {
            BlockPos at = new BlockPos(p).add(b.x(), b.y(), b.z());
            return b + " " + p.world.getBlockState(at).getBlock().getRegistryName() + " " + p.world.getEntitiesWithinAABB(EntityLivingBase.class, new AxisAlignedBB(at)).stream().map(e -> e == p ? "self" : e.getName()).collect(java.util.stream.Collectors.toList());
        }).collect(java.util.stream.Collectors.toList());
    }

    private boolean hasBlocks(EntityPlayerSP p) {
        return !failed && p.onGround && stock(p) >= plan(p, new BlockPos(p), 1, 0).size();
    }

    /**
     * Whoever stands where a wall belongs keeps it open, and waiting in there costs more than fighting on.
     * Not so with creepers: half the walls are better than none, and they go out once they do not see anybody.
     */
    private static boolean room(EntityPlayerSP p) {
        BlockPos at = new BlockPos(p);
        return plan(p, at, 1, 0).stream().allMatch(b -> p.world.getEntitiesWithinAABB(EntityLivingBase.class, new AxisAlignedBB(at.add(b.x(), b.y(), b.z())),
                e -> e != p && e.isEntityAlive() && !(e instanceof EntityCreeper)).isEmpty());
    }

    private static List<Bunker.Pos> plan(EntityPlayerSP p, BlockPos feet, double dx, double dz) {
        return Bunker.plan(at -> p.world.getBlockState(feet.add(at.x(), at.y(), at.z())).isFullCube(), dx, dz);
    }

    /** Runs every tick while allowed, whether AutoFight is on or not. */
    public void step(EntityPlayerSP p) {
        if (!running()) return;
        if (!p.isEntityAlive()) {
            reset();
            return;
        }
        age++;
        Hands.claim(this);
        switch (phase) {
            case CLOSE -> close(p);
            case INSIDE -> inside(p);
            case OPEN -> open(p);
            case COLLECT -> collect(p);
            case OFF -> {}
        }
    }

    private void close(EntityPlayerSP p) {
        BlockPos here = new BlockPos(p);
        if (!byKey && Control.playerSteers() || age > GIVE_UP
                || Math.abs(here.getX() - feet.getX()) + Math.abs(here.getY() - feet.getY()) + Math.abs(here.getZ() - feet.getZ()) > 1) {
            Modules.message("Bunker abgebrochen");
            phase = Phase.OPEN;
            age = 0;
            return;
        }
        Control.stand(byKey);
        p.motionX = clamp(feet.getX() + 0.5 - p.posX);
        p.motionZ = clamp(feet.getZ() + 0.5 - p.posZ);

        List<Bunker.Pos> plan = plan(p, feet, dx, dz);
        if (plan.isEmpty()) {
            // A refused block disappears again within a round trip, so the walls have to stand for a moment.
            if (++closed < CONFIRMED) return;
            int ticks = age - closed + 1;
            Kyrox.LOG.info("Shelter closed after {} ticks with {} blocks", ticks, placed.size());
            Modules.message(String.format(Locale.GERMANY, "Bunker zu nach %.2f s", ticks / 20.0));
            phase = Phase.INSIDE;
            age = 0;
            return;
        }
        closed = 0;
        int left = rate.asInt();
        for (Bunker.Pos at : plan) {
            if (left == 0) break;
            if (place(p, feet.add(at.x(), at.y(), at.z()))) left--;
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
    private void push(EntityPlayerSP p, List<Bunker.Pos> plan) {
        for (Bunker.Pos at : plan)
            for (EntityCreeper c : p.world.getEntitiesWithinAABB(EntityCreeper.class, new AxisAlignedBB(feet.add(at.x(), at.y(), at.z())))) {
                if (!c.isEntityAlive() || Hands.using()) continue;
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

    private static void strike(EntityPlayerSP p, List<EntityLivingBase> near) {
        if (near.isEmpty() || Hands.using()) return;
        int slot = Weapons.best(p, near.get(0), near.size());
        if (slot != p.inventory.currentItem) Hands.select(p, slot);
        else if (p.getCooledAttackStrength(0) >= 1) Hands.attack(p, near.get(0));
    }

    /**
     * The melee reach of 1.12 (EntityAIAttackMelee) is a distance only, without line of sight: mobs wider than about 0.8
     * blocks, spiders among them, can hit through a wall of one block.
     */
    private static boolean hitsThrough(EntityLivingBase mob, EntityPlayerSP p) {
        return mob.getDistanceSq(p.posX, p.getEntityBoundingBox().minY, p.posZ) <= 4 * mob.width * mob.width + p.width;
    }

    private static double clamp(double v) {
        return Math.max(-0.2, Math.min(0.2, v * 0.6));
    }

    private boolean place(EntityPlayerSP p, BlockPos pos) {
        if (!p.world.getBlockState(pos).getBlock().isReplaceable(p.world, pos)) {
            MC.playerController.clickBlock(pos, EnumFacing.UP);
            return false;
        }
        // Asked before the block is taken in hand, or the weapon would never charge.
        if (!p.world.getEntitiesWithinAABB(EntityLivingBase.class, new AxisAlignedBB(pos), EntityLivingBase::isEntityAlive).isEmpty()) return false;
        List<Integer> slots = materials(p);
        if (slots.isEmpty() || !put(p, pos, slots)) return false;
        Block block = p.world.getBlockState(pos).getBlock();
        placed.put(pos.toImmutable(), block);
        used.add(block);
        return true;
    }

    /** Places one of these blocks against a neighbour that does not open a window. */
    static boolean put(EntityPlayerSP p, BlockPos pos, List<Integer> slots) {
        for (EnumFacing d : EnumFacing.values()) {
            BlockPos next = pos.offset(d);
            IBlockState s = p.world.getBlockState(next);
            if (s.getBlock().isReplaceable(p.world, next) || s.getBlock().hasTileEntity(s) || s.getCollisionBoundingBox(p.world, next) == null) continue;
            if (!slots.contains(p.inventory.currentItem) && !Hands.select(p, slots.get(0))) return false;
            ItemStack hand = p.getHeldItemMainhand();
            if (!(hand.getItem() instanceof ItemBlock)) return false;
            Block item = block(hand);
            Vec3d face = new Vec3d(pos).add(0.5, 0.5, 0.5).add(new Vec3d(d.getDirectionVec()).scale(0.5));
            MC.playerController.processRightClickBlock(p, MC.world, next, d.getOpposite(), face, EnumHand.MAIN_HAND);
            if (p.world.getBlockState(pos).getBlock() != item) return false;
            p.swingArm(EnumHand.MAIN_HAND);
            return true;
        }
        return false;
    }

    private void inside(EntityPlayerSP p) {
        Control.stand(false);
        if (!plan(p, feet, dx, dz).isEmpty()) {
            phase = Phase.CLOSE;
            age = closed = blocked = 0;
            return;
        }
        // The player needs no line of sight either, so whoever waits outside is beaten through the wall.
        List<EntityLivingBase> siege = Targets.near(p, 3, false, false, false);
        AxisAlignedBB here = new AxisAlignedBB(feet).expand(0, 1, 0).shrink(0.1);
        List<EntityLivingBase> inside = siege.stream().filter(e -> e.getEntityBoundingBox().intersects(here)).collect(java.util.stream.Collectors.toList());
        // Walled in together: eating is no use before that one is dead.
        if (!inside.isEmpty() && !Control.playerSteers()) {
            Hands.release(this, p);
            strike(p, inside);
            return;
        }
        breached = siege.stream().anyMatch(mob -> hitsThrough(mob, p));
        boolean healthy = Weapons.health(p) >= p.getMaxHealth() * 0.9;
        int slot = healthy ? -1 : Use.healing(p);
        if (slot < 0 && p.getFoodStats().getFoodLevel() < 18) slot = Use.food(p);
        if (slot >= 0) Use.start(this, p, slot);
        boolean hopeless = slot < 0 && p.getFoodStats().getFoodLevel() < 18 && !Hands.using();
        if (slot < 0 || healthy || breached) strike(p, siege);
        // A creeper lights up as soon as it sees the player again.
        boolean creeper = !p.world.getEntitiesWithinAABB(EntityCreeper.class, p.getEntityBoundingBox().grow(8), EntityCreeper::isEntityAlive).isEmpty();
        if (!staying && (siege.isEmpty() && !creeper && (healthy && !Hands.using() || hopeless) || age > LONGEST_STAY) || Control.playerSteers()) {
            phase = Phase.OPEN;
            age = 0;
        }
    }

    /** Blocks of the outer side fall outside; fetches them unless enemies are near. */
    private void collect(EntityPlayerSP p) {
        EntityItem next = null;
        for (EntityItem e : p.world.getEntitiesWithinAABB(EntityItem.class, p.getEntityBoundingBox().grow(4, 2, 4)))
            if (e.getItem().getItem() instanceof ItemBlock && used.contains(block(e.getItem())) && Control.walkable(p, e.posX, e.posZ)
                    && (next == null || p.getDistanceSq(e) < p.getDistanceSq(next))) next = e;
        if (next == null || age > 100 || !Targets.near(p, 8, false, false, false).isEmpty()) {
            // The drops of the last block need a moment to appear.
            if (next != null || age > 15) reset();
            return;
        }
        Control.move(next.posX - p.posX, next.posZ - p.posZ, false, false);
    }

    private void open(EntityPlayerSP p) {
        Control.stand(false);
        double reach = MC.playerController.getBlockReachDistance();
        placed.entrySet().removeIf(e -> p.world.getBlockState(e.getKey()).getBlock() != e.getValue()
                || p.getPositionEyes(1).distanceTo(new Vec3d(e.getKey()).add(0.5, 0.5, 0.5)) > reach);
        if (placed.isEmpty() || age > 600) {
            digging = null;
            phase = Phase.COLLECT;
            age = 0;
            return;
        }
        if (Hands.using()) return;
        List<EntityLivingBase> near = new ArrayList<>(Targets.near(p, 8, false, false, false));
        near.removeIf(e -> Targets.distance(p, e) > 3 && !p.canEntityBeSeen(e));
        if (!near.isEmpty()) {
            if (Modules.AUTO_FIGHT.active() && exit(p)) {
                // Fighting needs the hands and room, a few blocks do not matter then.
                reset();
                return;
            }
            if (near.stream().anyMatch(e -> e instanceof EntityCreeper c && c.getCreeperState() > 0)) {
                digging = null;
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
        dig(p, near.isEmpty() ? placed.keySet().iterator().next() : placed.keySet().stream().min(Comparator.comparingInt(this::way)).orElseThrow());
    }

    private int way(BlockPos b) {
        int x = b.getX() - feet.getX(), y = b.getY() - feet.getY(), z = b.getZ() - feet.getZ();
        return Math.abs(x) + Math.abs(z) == 1 && (y == 0 || y == 1) ? 3 * x + z : 9;
    }

    private static boolean exit(EntityPlayerSP p) {
        for (EnumFacing d : EnumFacing.HORIZONTALS) if (Control.walkable(p, p.posX + d.getXOffset(), p.posZ + d.getZOffset())) return true;
        return false;
    }

    /**
     * Digs with own packets: the game resets its own digging every tick without a held mouse button, and an unfocused
     * window never has one.
     */
    void dig(EntityPlayerSP p, BlockPos pos) {
        IBlockState state = p.world.getBlockState(pos);
        p.inventory.currentItem = Items.AutoTool.best(p, state);
        Control.look(p, new Vec3d(pos).add(0.5, 0.5, 0.5));
        p.swingArm(EnumHand.MAIN_HAND);
        if (!pos.equals(digging)) {
            digging = pos;
            dug = 0;
            // The server reads the selected slot from the last packet, so it goes first.
            p.connection.sendPacket(new net.minecraft.network.play.client.CPacketHeldItemChange(p.inventory.currentItem));
            send(p, CPacketPlayerDigging.Action.START_DESTROY_BLOCK, pos);
        }
        if (++dug * state.getPlayerRelativeBlockHardness(p, p.world, pos) < 1) return;
        send(p, CPacketPlayerDigging.Action.STOP_DESTROY_BLOCK, pos);
        MC.playerController.onPlayerDestroyBlock(pos);
        digging = null;
    }

    private static void send(EntityPlayerSP p, CPacketPlayerDigging.Action action, BlockPos pos) {
        p.connection.sendPacket(new CPacketPlayerDigging(action, pos, EnumFacing.UP));
    }
}
