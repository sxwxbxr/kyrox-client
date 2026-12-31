package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Targets;
import com.sxwxbxr.kyrox.Weapons;
import com.sxwxbxr.kyrox.core.Dodge;
import com.sxwxbxr.kyrox.core.Way;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Runs out of reach and out of sight of those who throw and shoot, before the walls go up. */
final class Escape {
    /** Blocks between the shelter and them; a witch throws ten. */
    private static final double FAR = 16, THROW = 10;
    /** Out of sight an archer needs no such distance. Not every arrow hits somebody who runs. */
    private static final double ASIDE = 5, HITS = 0.4;
    /** Off only to compare. */
    static boolean across = true;
    /** Ticks per block at a run, ticks a run may take, and the pause before the next one. */
    private static final int PACE = 4, LIMIT = 160, PAUSE = 200;
    /** Ticks without getting nearer to the cover before it runs straight, and before it gives up. */
    private static final int STRAIGHT = 20, STUCK = 40;

    private final Dodge dodge = new Dodge(new Random());
    private List<LivingEntity> from = new ArrayList<>();
    private List<Way.Step> way;
    private BlockPos start;
    private int at, age, still, nearest, idle;
    private float began;
    private long now, next;
    private double lastX, lastZ;

    boolean running() {
        return way != null;
    }

    void tick(long time) {
        now = time;
    }

    void stop() {
        if (way != null) next = now + PAUSE;
        way = null;
    }

    void reset() {
        way = null;
        next = 0;
    }

    /** @param hit what one of them takes at a time @return false when the walls have to stand right here */
    boolean begin(LocalPlayer p, List<LivingEntity> threats, double hit) {
        if (way != null) return true;
        if (now < next || threats.isEmpty() || !p.onGround() || Control.playerSteers()) return false;
        from = new ArrayList<>(threats);
        start = BlockPos.containing(p.getX(), p.getY() + 0.01, p.getZ());
        List<Way.Step> found = Way.away(new Cells(p));
        // Without a way there is none in a second either.
        next = now + 20;
        if (found == null) return false;
        int exposed = 0;
        for (Way.Step s : found) if (seen(p, start.offset(s.x(), s.y(), s.z()), THROW + 2)) exposed++;
        // Each of them throws or shoots every two to three seconds.
        double expected = (witches() ? hit : hit * HITS) * from.size() * Math.ceil(exposed * PACE / 50.0);
        if (Weapons.health(p) - expected < 2) return false;
        way = found;
        at = age = still = idle = 0;
        nearest = way.size();
        began = p.getHealth();
        Kyrox.LOG.info("Running {} blocks from {}, {} of them in reach", way.size(), from.get(0).getType(), exposed);
        return true;
    }

    /** One tick of the run. @return true when it is over and the walls can go up */
    boolean step(LocalPlayer p, double hit) {
        double moved = Math.hypot(p.getX() - lastX, p.getZ() - lastZ);
        lastX = p.getX();
        lastZ = p.getZ();
        still = moved < 0.05 ? still + 1 : 0;
        BlockPos feet = BlockPos.containing(p.getX(), p.getY() + 0.01, p.getZ());
        // From the last cell of the way that has been reached on to the next.
        for (int i = way.size() - 1; i >= at; i--) if (cell(i).equals(feet)) {
            at = i + 1;
            break;
        }
        if (way.size() - at < nearest) {
            nearest = way.size() - at;
            idle = 0;
        } else idle++;
        if (at >= way.size() || ++age > LIMIT || still > 15 || idle > STUCK || p.getHealth() < began / 2 || Weapons.health(p) <= Math.min(hit, 6) || Control.playerSteers()) {
            Kyrox.LOG.info("Ran for {} ticks, {} of {} blocks, nearest {} blocks away", age, at, way.size(), Math.round(from.stream().mapToDouble(p::distanceTo).min().orElse(99)));
            stop();
            return true;
        }
        BlockPos to = cell(at);
        // Straight on as far as that is safe, or it would run from middle to middle.
        for (int i = Math.min(at + 5, way.size() - 1); i > at; i--) {
            BlockPos c = cell(i);
            if (Math.abs(c.getY() - feet.getY()) > 1 || !Control.walkable(p, c.getX() + 0.5, c.getZ() + 0.5)) continue;
            to = c;
            break;
        }
        if (across && idle < STRAIGHT && !witches() && across(p, to)) return false;
        double x = to.getX() + 0.5 - p.getX(), z = to.getZ() + 0.5 - p.getZ();
        Control.look(p, new Vec3(to.getX() + 0.5, p.getEyeY(), to.getZ() + 0.5));
        Control.move(x, z, p.onGround() && (to.getY() > feet.getY() && Math.hypot(x, z) < 1.6 || Control.climbs(p, x, z)), true);
        return false;
    }

    private boolean witches() {
        return from.stream().anyMatch(e -> e instanceof Witch);
    }

    /**
     * Across the line of fire on the way to the cover, so that the archer has to turn. Measured on hard: one skeleton hit 0 times in 12 runs instead of 8,
     * but from three of them the longer way costs as much as it saves, and short turns gain nothing.
     * @return false where there is no room for it
     */
    private boolean across(LocalPlayer p, BlockPos to) {
        List<Dodge.Shooter> shooters = new ArrayList<>();
        for (LivingEntity e : from) if (e.isAlive() && p.hasLineOfSight(e)) shooters.add(new Dodge.Shooter(e.getX(), e.getZ()));
        double x = to.getX() + 0.5 - p.getX(), z = to.getZ() + 0.5 - p.getZ(), l = Math.hypot(x, z);
        // Counted with those out of sight just now, or it turns back and forth between two. The last blocks into the cover are better straight.
        if (shooters.size() != 1 || from.stream().filter(LivingEntity::isAlive).count() > 1 || l < 1e-3 || way.size() - at < 3) return false;
        Dodge.Step s = dodge.next(p.getX(), p.getZ(), 0.28, shooters, AutoFight.arrows(p, true), (a, b) -> Control.walkable(p, a, b), (a, b) -> false, x / l, z / l);
        if (s == null) return false;
        Control.look(p, p.getEyePosition().add(s.dx() * 5, 0, s.dz() * 5));
        Control.move(s.dx(), s.dz(), Control.climbs(p, s.dx(), s.dz()), true);
        // Beside the way: a new one from here.
        if (age % 10 == 0) {
            BlockPos old = start;
            start = BlockPos.containing(p.getX(), p.getY() + 0.01, p.getZ());
            List<Way.Step> found = p.onGround() ? Way.away(new Cells(p)) : null;
            if (found == null) start = old;
            else {
                way = found;
                at = 0;
            }
        }
        return true;
    }

    private BlockPos cell(int i) {
        Way.Step s = way.get(i);
        return start.offset(s.x(), s.y(), s.z());
    }

    private boolean seen(LocalPlayer p, BlockPos feet, double range) {
        Vec3 eyes = Vec3.atBottomCenterOf(feet).add(0, p.getEyeHeight(), 0);
        for (LivingEntity e : from)
            if (e.getEyePosition().distanceTo(eyes) < range
                    && p.level().clip(new ClipContext(e.getEyePosition(), eyes, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) return true;
        return false;
    }

    private final class Cells implements Way.Cells {
        private final LocalPlayer p;
        private final List<LivingEntity> others;

        Cells(LocalPlayer p) {
            this.p = p;
            others = Targets.near(p, 32, false, false, false);
        }

        @Override public int ticks(int x, int y, int z) {
            BlockPos at = start.offset(x, y, z);
            BlockState s = p.level().getBlockState(at);
            return Control.dangerous(s) || !s.getFluidState().isEmpty() || !s.getCollisionShape(p.level(), at).isEmpty() ? -1 : 0;
        }

        @Override public boolean floor(int x, int y, int z) {
            BlockPos at = start.offset(x, y, z);
            BlockState s = p.level().getBlockState(at);
            if (Control.dangerous(s) || s.getCollisionShape(p.level(), at).isEmpty()) return false;
            // Past nobody else, and not past those it runs from.
            Vec3 on = Vec3.atBottomCenterOf(at.above());
            for (LivingEntity e : others) if (e.position().distanceTo(on) < Math.min(3, e.distanceTo(p) - 0.5)) return false;
            return true;
        }

        @Override public boolean goal(int x, int y, int z) {
            BlockPos at = start.offset(x, y, z);
            Vec3 on = Vec3.atBottomCenterOf(at);
            for (LivingEntity e : from) if (e.position().distanceTo(on) < (e instanceof Witch ? FAR : ASIDE)) return false;
            return !seen(p, at, 48);
        }
    }
}
