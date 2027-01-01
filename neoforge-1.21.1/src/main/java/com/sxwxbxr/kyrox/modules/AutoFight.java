package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Control;
import com.sxwxbxr.kyrox.CuriosLink;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.PowerLink;
import com.sxwxbxr.kyrox.Targets;
import com.sxwxbxr.kyrox.Use;
import com.sxwxbxr.kyrox.Weapons;
import com.sxwxbxr.kyrox.core.Courage;
import com.sxwxbxr.kyrox.core.Damage;
import com.sxwxbxr.kyrox.core.DamageMemory;
import com.sxwxbxr.kyrox.core.Dodge;
import com.sxwxbxr.kyrox.core.Fight;
import com.sxwxbxr.kyrox.core.Fight.Action;
import com.sxwxbxr.kyrox.core.Fight.Decision;
import com.sxwxbxr.kyrox.core.Fight.Enemy;
import com.sxwxbxr.kyrox.core.Fight.Style;
import com.sxwxbxr.kyrox.core.Guard;
import com.sxwxbxr.kyrox.core.Held;
import com.sxwxbxr.kyrox.core.Kind;
import com.sxwxbxr.kyrox.core.Reach;
import com.sxwxbxr.kyrox.core.Parry;
import com.sxwxbxr.kyrox.core.Power;
import com.sxwxbxr.kyrox.core.Steady;
import com.sxwxbxr.kyrox.core.Setting;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;

/** Turns the decisions of {@link Fight} into movement, look and hits, and pauses Baritone meanwhile. */
public final class AutoFight extends Module {
    private static final Path MEMORY = FMLPaths.CONFIGDIR.get().resolve("kyrox-schaden.properties");
    private static final double SHOOTER_RANGE = 32;
    private static final double RUN = 0.28;
    /** Potion of harming, which ignores armour. */
    private static final double HARMING = 6;

    private final Setting.Bool auto = bool("mutauto", "Courage automatic", true);
    private final Setting.Num courage = num("mut", "Careful (0) to brave (1)", 0.5, 0, 1, 0.05);
    private final Setting.Num radius = num("umkreis", "Step in within", 8, 3, 16, 1);
    private final Setting.Bool players = bool("spieler", "Attack players", false);
    private final Setting.Bool animals = bool("tiere", "Animals and neutral mobs", false);
    private final Setting.Bool shield = bool("schild", "Use a shield", true);
    private final Setting.Num ahead = num("schildvorlauf", "Raise the shield this many seconds before a hit", 0.3, 0.3, 2, 0.1);
    private final Setting.Num rest = num("pause", "Baritone waits after a fight (seconds)", 3, 0, 30, 1);
    private final Setting.Bool potions = bool("traenke", "Potions before close fights", true);
    private final Setting.Bool bunker = bool("bunker", "Build an Emergency Shelter", true);
    private final Setting.Bool run = bool("weglaufen", "Run away before building a shelter (witches, archers)", true);
    private final Setting.Bool show = bool("anzeige", "Show hits, time and style at the target", true);
    private final Setting.Bool charge = bool("ladung", "Count power and shield of the armor", true);
    private final Setting.Num reserve = num("reserve", "Reserve of the armor in percent", 25, 0, 90, 5);
    private final Setting.Num empty = num("deckung", "Take cover below this percent of charge", 10, 0, 50, 5);

    private Power power = new Power();
    /** Hits the armour swallows before the reserve is reached, in health points. */
    private double extra;
    private final Parry parry = new Parry();
    /** Tick of the last enemy or arrow, for the job that waits. */
    private long threat = -1000;
    private final Guard guard = new Guard();
    private final Hunt hunt = new Hunt();
    final Escape escape = new Escape();
    private Held held = new Held();
    private Steady steady = new Steady();
    /** Up to here from the middle of the view a shield still covers a hit, with something to spare. */
    private static final double COVERED = Math.cos(Math.toRadians(70));
    private double[] fleeing;
    /** Up to this tick the shield stands in for a wall that a creeper keeps open. */
    private long shielding;
    /** The last tick asked for running. */
    private boolean runs;
    private final Dodge dodge = new Dodge(new Random());
    private final DamageMemory memory = new DamageMemory();
    private final Random random = new Random();
    private Decision last = Decision.NOTHING;
    private LivingEntity shown;
    private boolean defending, dirty;
    private long now, attackedUntil, waysUntil, struck;
    private int attacker;
    private Set<Reach.Cell> ways = Set.of();
    private Courage estimate = new Courage();
    private static final int LANDING = 10;
    private double lastHealth, lost, worstHit;
    /** Ticks in the air while it wants walls. */
    private int hanging;
    private long covered;
    private int side = 1, sideUntil, fled;

    public AutoFight() {
        super(Category.KAMPF, "autofight", "AutoFight");
        memory.values.putAll(Modules.read(MEMORY));
        courage.locked = () -> auto.value;
    }

    /** The job of Baritone has to wait. */
    public boolean defending() {
        return active() && defending;
    }

    /** Baritone stands still during a fight and for a while afterwards. */
    public boolean holdsJob() {
        return active() && (defending || now - threat < rest.value * 20);
    }

    /** Target whose numbers belong on the screen, or null. */
    public LivingEntity shownTarget() {
        return active() && show.value && shown != null && shown.isAlive() ? shown : null;
    }

    /** The two largest hits that can land right now, since two enemies may strike before the world is left. */
    public double worstHit() {
        return active() ? worstHit : 0;
    }

    /** Too little charge in the armour to count on it. */
    public boolean uncharged() {
        return charge.value && power.below(reserve.value / 100);
    }

    public boolean charging() {
        return charge.value && power.rising();
    }

    public int charged() {
        return power.percent();
    }

    /** Also without this function being on, for the check before unattended mining. */
    void readPower(LocalPlayer p) {
        var r = charge.value ? PowerLink.read(p) : null;
        power.tick(r == null ? 0 : r.left(), r == null ? 0 : r.full(), reserve.value / 100);
        // Three seconds ahead, about as long as a fight stays as it is.
        extra = r == null || !r.magic() && Targets.near(p, 16, false, false, false).stream().anyMatch(Witch.class::isInstance) ? 0 : power.extra(reserve.value / 100, 60);
    }

    /** What the next three seconds cost while running gets nowhere or the walls are still open, else 0. */
    public double losing() {
        if (!active()) return 0;
        // What was lost before the walls went up says nothing about them.
        if (Modules.SHELTER.running()) return Modules.SHELTER.openLong() ? held.lostLately(Modules.SHELTER.age()) : 0;
        return held.held() ? held.lostLately() : 0;
    }

    public Fight.Outlook outlook() {
        return last.outlook();
    }

    /** What it does and why, for the menu. */
    public String status() {
        return active() ? last.reason() + numbers() : "";
    }

    private String numbers() {
        var o = last.outlook();
        if (o.style() == null) return "";
        String about = o.estimated() ? "~" : "";
        return "  S " + about + o.hitsToKill() + "  T " + about + o.hitsToDie() + "  " + o.style().label + (o.estimated() ? " (protected)" : "");
    }

    @Override protected void onEnable(LocalPlayer p) {
        lastHealth = Weapons.health(p);
        estimate = new Courage();
        held = new Held();
        steady = new Steady();
        power = new Power();
        fleeing = null;
        waysUntil = attackedUntil = 0;
        struck = -1000;
        guard.reset();
        hunt.reset();
        escape.reset();
        parry.reset();
        threat = -1000;
        last = Decision.NOTHING;
    }

    /** On the way to a safe place or just about to close the walls: leaving would not be faster. */
    public boolean savingItself() {
        return active() && (escape.running() || hanging > 0 && hanging < LANDING || Modules.SHELTER.running() && !Modules.SHELTER.openLong());
    }

    /** Asked by mixin.MinecraftMixin, like Shelter.digging. */
    public boolean digging() {
        return hunt.digging();
    }

    @Override protected void onDisable(LocalPlayer p) {
        hunt.reset();
        escape.reset();
        defending = false;
        shown = null;
        last = Decision.NOTHING;
        if (p != null) Hands.release(this, p);
        save();
    }

    private void save() {
        if (dirty) Modules.write(MEMORY, memory.values);
        dirty = false;
    }

    @Override protected void tick(LocalPlayer p) {
        now++;
        hunt.tick(now);
        escape.tick(now);
        worstHit = 0;
        readPower(p);
        learn(p);
        douse(p);
        held.tick(runs, p.getX(), p.getZ(), lost);
        runs = false;
        if (now % 1200 == 0) save();
        Map<Integer, LivingEntity> byId = new HashMap<>();
        List<Dodge.Shooter> shooters = new ArrayList<>();
        List<Enemy> enemies = enemies(p, byId, shooters);
        parry.tick(now);
        for (Enemy e : enemies) parry.see(e.id(), now, byId.get(e.id()).swinging, e.distance());
        // Also while the shelter runs: it is open at first and when it is taken down.
        worstHit = Math.max(0, worst(p, enemies, byId, 0.6) - extra);
        int hung = hanging;
        hanging = 0;
        if (auto.value) {
            boolean totem = Items.AutoTotem.totem(p.getOffhandItem()) || CuriosLink.wears(p, Items.AutoTotem::totem);
            courage.value = estimate.tick(new Courage.Kit(totem, Use.heals(p), shield.value && Hands.isShield(p.getOffhandItem()), bunker.value && Modules.SHELTER.canBuild(p)),
                    lost, p.getMaxHealth(), Modules.AFK_MINING.unattended() ? Courage.UNATTENDED : 1);
        }
        if (!p.isAlive() || p.isCreative() || p.isSpectator() || Modules.SHELTER.running() || Modules.AFK_MINING.surfacing()) {
            defending = false;
            shown = null;
            fled = 0;
            escape.stop();
            return;
        }
        // Air first: with both at it the pickaxe goes out of the hand again and again.
        if (Modules.AFK_MINING.surfacing()) {
            hunt.reset();
            escape.stop();
            Hands.release(this, p);
            return;
        }
        // Once it runs it runs, or it would turn around at every corner.
        if (escape.running()) {
            defending = true;
            threat = now;
            Hands.release(this, p);
            if (escape.step(p, HARMING) && Modules.SHELTER.canBuild(p) && !Control.playerSteers()) {
                Vec3 from = threat(p, byId.values());
                Modules.SHELTER.start(p, from.x, from.z, false);
            }
            return;
        }
        List<Dodge.Arrow> arrows = arrows(p, true);
        Weapons.Hotbar hotbar = Weapons.hotbar(p);
        double[] away = flee(p, byId.values());
        long close = enemies.stream().filter(e -> e.distance() < 3.5).count();
        boolean cornered = steady.cornered(now, !enemies.isEmpty() && (away == null || close >= 3)) && !enemies.isEmpty();
        var self = new Fight.Self(Weapons.health(p) - poison(p) + extra, p.getMaxHealth(), courage.value, Use.healing(p) >= 0, cornered,
                bunker.value && Modules.SHELTER.canBuild(p), Use.healing(p) >= 0 || p.getFoodData().getFoodLevel() >= 18, fled, held.held());
        Decision d = steady.decide(now, Fight.decide(self, enemies, hotbar.weapons(), last), enemies, hotbar.weapons().size());
        last = d;
        fled = enemies.isEmpty() ? Math.max(0, fled - 1) : d.action() == Action.RETREAT || d.action() == Action.HEAL ? fled + 1 : fled;
        LivingEntity target = byId.get(d.target());

        boolean busy = guard.tick(now, d.action() == Action.NONE ? -1 : target == null ? 0 : target.getId(), target == null ? 0 : target.getHealth(),
                target == null || canHit(p, target) || hunt.after(target));
        defending = busy || !arrows.isEmpty();
        if (d.action() != Action.NONE || !arrows.isEmpty()) threat = now;
        // Before the armour lets the first hit through.
        if (charge.value && power.runningOut(empty.value / 100) && !enemies.isEmpty() && bunker.value && now >= covered && Modules.SHELTER.canBuild(p) && !Control.playerSteers()) {
            Kyrox.LOG.info("Cover, the armour is down to {} %", power.percent());
            covered = now + 100;
            defending = true;
            threat = now;
            hunt.reset();
            Hands.release(this, p);
            shelter(p, byId.values());
            return;
        }
        // Unattended mining would leave the world now; walls are better, and leaving is still there when they do not hold.
        // Creepers earlier than for leaving, or there would be no time left for the walls.
        double soon = Modules.AFK_MINING.unattended() && bunker.value && now >= covered ? worst(p, enemies, byId, 0.1) - extra : 0;
        boolean deadly = soon > 0 && Weapons.health(p) <= soon + poison(p) + 1 && !Modules.SHELTER.running() && !Control.playerSteers();
        // Knocked into the air by an arrow it can build as soon as it has landed.
        if (deadly && !p.onGround()) hanging = hung + 1;
        if (deadly && Modules.SHELTER.canBuild(p, true)) {
            Kyrox.LOG.info("Cover before the next hit gets deadly");
            covered = now + 100;
            defending = true;
            threat = now;
            hunt.reset();
            Hands.release(this, p);
            shelter(p, byId.values());
            return;
        }
        if (defending) act(p, d, target, hotbar, byId, shooters, arrows, away, blows(p, enemies, byId, arrows(p, false)));
        else Hands.release(this, p);
        shown = target;
        hide(p, d);
    }

    /** Away from those who throw and shoot first, walls right here only when that is not possible. */
    void shelter(LocalPlayer p, java.util.Collection<LivingEntity> enemies) {
        List<LivingEntity> shooters = new ArrayList<>();
        for (LivingEntity e : enemies) if (e instanceof Witch || aims(p, e)) shooters.add(e);
        // Somebody who strikes would come along.
        boolean chased = enemies.stream().anyMatch(e -> !shooters.contains(e) && Targets.distance(p, e) < 6);
        if (run.value && !chased && escape.begin(p, shooters, HARMING)) return;
        Vec3 from = threat(p, enemies);
        Modules.SHELTER.start(p, from.x, from.z, false);
    }

    /** Hurt by somebody it neither sees nor reaches, or has given up on: behind walls it is over. */
    private void hide(LocalPlayer p, Decision d) {
        var source = p.getLastDamageSource();
        if (lost > 0 && p.hurtTime > 0 && source != null && source.getEntity() != p && !Damage.surroundings(source.getMsgId())) struck = now;
        if (defending && d.action() != Action.NONE || now - struck > 20 || Weapons.health(p) >= p.getMaxHealth() * 0.9
                || !bunker.value || Modules.SHELTER.running() || !Modules.SHELTER.canBuild(p)) return;
        List<LivingEntity> near = Targets.near(p, 16, players.value, false, false);
        // Unattended, an attacker that cannot be found is reason enough.
        if (near.isEmpty() && !Modules.AFK_MINING.unattended()) return;
        Kyrox.LOG.info("Hiding from {} out of reach", near.isEmpty() ? "somebody" : near.get(0).getType());
        shelter(p, near);
    }

    /** What poison takes in the next five seconds; it never kills. */
    private static double poison(LocalPlayer p) {
        var poison = p.getEffect(MobEffects.POISON);
        return poison == null ? 0 : Math.max(0, Math.min(Weapons.health(p) - 1, Math.min(100, poison.getDuration()) / (double) Math.max(1, 25 >> poison.getAmplifier())));
    }

    /** Nothing in the way to it. */
    private static boolean straight(LocalPlayer p, LivingEntity e) {
        return canHit(p, e) || p.hasLineOfSight(e) && Math.abs(e.getY() - p.getY()) <= 2.5 && Control.walkable(p, e.getX(), e.getZ());
    }

    /** Nobody hits from behind on the way. */
    private boolean nobodyElse(LocalPlayer p, LivingEntity witch) {
        return Targets.near(p, 3.5, players.value, animals.value, false).stream().allMatch(e -> e == witch || e instanceof Witch);
    }

    private static boolean canHit(LocalPlayer p, LivingEntity e) {
        return Targets.distance(p, e) <= Modules.KILLAURA.reach(p) && p.hasLineOfSight(e);
    }

    // ---- What is going on ----

    /** Hits out the fire around the player, one block each tick. Some packs let creepers leave burning craters. */
    private static void douse(LocalPlayer p) {
        net.minecraft.world.phys.AABB box = p.getBoundingBox().inflate(0.5, 0, 0.5);
        for (net.minecraft.core.BlockPos at : net.minecraft.core.BlockPos.betweenClosed(net.minecraft.core.BlockPos.containing(box.minX, box.minY, box.minZ), net.minecraft.core.BlockPos.containing(box.maxX, box.maxY, box.maxZ)))
            if (p.level().getBlockState(at).is(net.minecraft.tags.BlockTags.FIRE)) {
                MC.gameMode.startDestroyBlock(at.immutable(), net.minecraft.core.Direction.UP);
                return;
            }
    }

    /** The two largest hits that can land right now. @param swelling how far a creeper has to be */
    private double worst(LocalPlayer p, List<Enemy> enemies, Map<Integer, LivingEntity> byId, double swelling) {
        double worst = 0, second = 0;
        for (Enemy e : enemies) {
            double hit = landing(p, byId.get(e.id()), e, swelling);
            second = Math.max(second, Math.min(hit, worst));
            worst = Math.max(worst, hit);
        }
        return worst + second;
    }

    /** What this enemy can take within the next moment, 0 when it cannot hit right now. */
    private double landing(LocalPlayer p, LivingEntity by, Enemy e, double swelling) {
        if (by instanceof Creeper c)
            return c.getSwelling(1) < swelling || now < shielding && raised(p) && covers(p, p.position().add(p.getLookAngle()), c.position()) || !p.hasLineOfSight(c) ? 0
                    : Damage.taken(Damage.scaled(Damage.explosion(c.isPowered() ? 6 : 3, p.position().distanceTo(c.position())), p.level().getDifficulty().getId()), Weapons.defence(p));
        return e.ranged() || e.distance() < 4 && p.hasLineOfSight(by) ? e.hit() * (e.known() ? 1 : 1.5) : 0;
    }

    /** Whether a monster is about that it would fight or that can come. Work goes on beside all others, such as a spider up on the wall. */
    boolean threatened(LocalPlayer p) {
        Set<Reach.Cell> here = null;
        for (LivingEntity e : Targets.near(p, active() ? Math.min(8, radius.value) : 8, false, false, false)) {
            if (active() && guard.ignored(e.getId(), now, canHit(p, e))) continue;
            if (p.hasLineOfSight(e) && Math.abs(e.getY() - p.getY()) <= 2.5) return true;
            if (here == null) here = Targets.ways(p, 8);
            if (Targets.hasWay(here, e)) return true;
        }
        return false;
    }

    /** Behind walls and in other caves nobody counts, unless a short way leads here. Searched only when somebody unseen is near. */
    private boolean hasWay(LocalPlayer p, LivingEntity e) {
        if (now >= waysUntil) {
            ways = Targets.ways(p, radius.asInt());
            waysUntil = now + 10;
        }
        return Targets.hasWay(ways, e);
    }

    private List<Enemy> enemies(LocalPlayer p, Map<Integer, LivingEntity> byId, List<Dodge.Shooter> shooters) {
        List<Enemy> out = new ArrayList<>();
        // Running away goes on past the edge, or it would forget the enemy there, stop, and start again a step later.
        double noticed = radius.value * (last.action() == Action.RETREAT || last.action() == Action.HEAL ? 1.5 : 1);
        Damage.Defence mine = Weapons.defence(p);
        for (LivingEntity e : Targets.near(p, SHOOTER_RANGE, players.value, animals.value, false)) {
            double distance = Targets.distance(p, e);
            boolean sees = p.hasLineOfSight(e), aims = sees && aims(p, e);
            boolean exploding = e instanceof Creeper c && (c.getSwellDir() > 0 || c.isIgnited());
            boolean harms = e.getId() == attacker && now < attackedUntil || exploding && distance < 5 || hunt.after(e);
            if (!aims && !harms && (distance > noticed || !sees && !hasWay(p, e))) continue;
            if (!harms && guard.ignored(e.getId(), now, canHit(p, e))) continue;
            if (aims) shooters.add(new Dodge.Shooter(e.getX(), e.getZ()));
            byId.put(e.getId(), e);

            String type = type(e);
            double hit = memory.get(type, mine);
            // Mods and Apotheosis bosses change damage without telling the client: known is only what has really hit or is plain vanilla.
            boolean known = hit >= 0 || type.startsWith("minecraft:") && !e.hasGlowingTag();
            if (hit < 0) hit = e instanceof Witch ? HARMING : Damage.taken(e instanceof net.minecraft.world.entity.player.Player ? raw(e, aims) : Damage.scaled(raw(e, aims), p.level().getDifficulty().getId()), mine);
            boolean reachable = sees && (distance <= Modules.KILLAURA.reach(p) || Math.abs(e.getY() - p.getY()) <= 2.5);
            boolean witch = e instanceof Witch;
            if (witch) reachable = straight(p, e) || nobodyElse(p, e) && hunt.leads(p, e, Modules.KILLAURA.reach(p));
            out.add(new Enemy(e.getId(), Weapons.health(e), Weapons.defence(e), hit, e instanceof Creeper || witch ? 60 : aims ? 40 : 20, distance, aims, exploding, reachable, known, witch));
        }
        return out;
    }

    /** The same mob hits harder on a higher difficulty, so that counts as another one. */
    private static String type(LivingEntity e) {
        return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()) + "@" + e.level().getDifficulty().getId();
    }

    /** Damage per hit before armour, from what the client can know: type defaults and the held weapon. */
    private static double raw(LivingEntity e, boolean ranged) {
        if (e instanceof Creeper) return 22;
        if (ranged) return 4;
        double base = e.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) ? e.getAttributeBaseValue(Attributes.ATTACK_DAMAGE) : 2;
        return Weapons.attribute(e.getMainHandItem(), Attributes.ATTACK_DAMAGE, base);
    }

    private static boolean aims(LocalPlayer p, LivingEntity e) {
        boolean shoots = e instanceof RangedAttackMob || e.getMainHandItem().getItem() instanceof ProjectileWeaponItem;
        // A witch shows nothing before she throws.
        if (e instanceof Witch) return Targets.distance(p, e) < 12;
        if (!shoots || !(e.isUsingItem() || e instanceof Mob m && m.isAggressive())) return false;
        Vec3 way = p.getEyePosition().subtract(e.getEyePosition()).normalize();
        return Vec3.directionFromRotation(e.getXRot(), e.getYHeadRot()).dot(way) > 0.9;
    }

    /** Projectiles that will pass within a block and a half. */
    static List<Dodge.Arrow> arrows(LocalPlayer p, boolean potions) {
        List<Dodge.Arrow> out = new ArrayList<>();
        for (Projectile a : p.level().getEntitiesOfClass(Projectile.class, p.getBoundingBox().inflate(30))) {
            Vec3 v = a.getDeltaMovement(), to = p.getBoundingBox().getCenter().subtract(a.position());
            // A shield does not hold off what splashes.
            if (!potions && a instanceof net.minecraft.world.entity.projectile.ThrownPotion) continue;
            if (a.getOwner() == p || v.lengthSqr() < 0.04 || a.onGround()) continue;
            if (a.getOwner() != null && Targets.kind(a.getOwner()) == Kind.PET) continue;
            double t = to.dot(v) / v.lengthSqr();
            if (t > 0 && t < 30 && to.subtract(v.scale(t)).horizontalDistance() < 1.5) out.add(new Dodge.Arrow(a.getX(), a.getZ(), v.x, v.z));
        }
        return out;
    }

    private void learn(LocalPlayer p) {
        double health = Weapons.health(p);
        lost = Math.max(0, lastHealth - health);
        var source = p.getLastDamageSource();
        if (health < lastHealth && p.hurtTime > 0 && source != null && source.getEntity() instanceof LivingEntity by && by != p) {
            // What the armour swallowed is missing here; its value would be too low when the charge is gone.
            boolean pierces = source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_ARMOR);
            if (!power.swallowed(pierces)) memory.learn(type(by), lastHealth - health, Weapons.defence(p), pierces);
            dirty = true;
            attacker = by.getId();
            attackedUntil = now + 100;
            parry.blow(attacker, now);
        }
        lastHealth = health;
    }

    // ---- What to do about it ----

    private void act(LocalPlayer p, Decision d, LivingEntity target, Weapons.Hotbar hotbar, Map<Integer, LivingEntity> byId,
                     List<Dodge.Shooter> shooters, List<Dodge.Arrow> arrows, double[] away, List<Blow> blows) {
        boolean hands = Hands.claim(this);
        if (hands) wearShield(p);
        double aggression = d.outlook().aggression();
        Blow first = first(blows, now < shielding ? 30 : window(p));
        if (hands && first != null && first.explosion() && canBlock(p)) {
            // Slowly backwards with the eyes on it; only what comes from the front is blocked.
            Control.move(away == null ? 0 : away[0], away == null ? 0 : away[1], false, false);
            block(p, first);
            return;
        }
        switch (d.action()) {
            case BUNKER -> shelter(p, byId.values());
            case FIGHT -> fight(p, target, hotbar.slots().get(d.weapon()), byId, arrows, aggression, d.outlook().style() == Style.BOLD ? null : away, hands, blows);
            case SHOOT -> {
                evade(p, shooters, arrows, null, false);
                if (hands) shoot(p, target, hotbar.slots().get(d.weapon()));
            }
            case HEAL -> {
                evade(p, shooters, arrows, away, !Hands.using(this));
                if (hands && !Hands.using(this)) Use.start(this, p, Use.healing(p));
            }
            case BACK_OFF, RETREAT, NONE -> {
                // Somebody out of reach is watched, there is nothing to run from.
                boolean watch = d.action() == Action.NONE && shooters.isEmpty() && arrows.isEmpty();
                boolean moved = !watch && evade(p, shooters, arrows, away, true);
                if (watch && hands) byId.values().stream().min(Comparator.comparingDouble(p::distanceToSqr)).ifPresent(e -> Control.look(p, e.getEyePosition()));
                if (target != null && hands && canHit(p, target) && p.getAttackStrengthScale(0) >= 1 && !Hands.using(this)) Hands.attack(p, target);
                else if (!moved && hands && first != null) block(p, first);
                else if (raised(p)) Hands.release(this, p);
            }
        }
        if (d.action() == Action.FIGHT && potions.value && hands && d.outlook().style() != Style.BOLD && Targets.distance(p, target) > 6)
            Use.start(this, p, Use.preparation(p));
    }

    private void fight(LocalPlayer p, LivingEntity t, int slot, Map<Integer, LivingEntity> byId, List<Dodge.Arrow> arrows, double aggression, double[] back, boolean hands, List<Blow> blows) {
        boolean witch = t instanceof Witch;
        if (witch && canHit(p, t)) hunt.arrived(t);
        if (witch && !straight(p, t)) {
            if (hands) hunt.step(p, t);
            return;
        }
        // It throws less the closer one stays, and nothing at all while it drinks.
        if (witch) {
            aggression = 1;
            back = null;
        }
        double distance = Targets.distance(p, t), reach = Modules.KILLAURA.reach(p);
        float charge = p.getAttackStrengthScale(0);
        // With reserve it stays close all the time, in a tight fight it only steps in for the hit.
        boolean step = charge >= 0.9 - 0.7 * aggression;
        double wanted = reach * 0.75 + (step ? 0 : (1 - aggression) * 2.5);

        Vec3 to = t.position().subtract(p.position()).multiply(1, 0, 1);
        to = to.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : to.normalize();
        double ahead = distance > wanted + 0.2 ? 1 : distance < wanted - 0.5 ? -1 : 0;
        if (sideUntil < p.tickCount) {
            side = random.nextBoolean() ? 1 : -1;
            sideUntil = p.tickCount + 15 + random.nextInt(25);
        }
        double strafe = distance < (witch ? 0 : 6) ? 0.5 * side : 0;
        double mx = to.x * ahead - to.z * strafe, mz = to.z * ahead + to.x * strafe;
        if (!clear(p, mx, mz)) {
            side = -side;
            mx = to.x * ahead;
            mz = to.z * ahead;
            if (!clear(p, mx, mz)) mx = mz = 0;
        }

        // A second one in reach: step back until they come one after the other again.
        if (back != null && byId.values().stream().anyMatch(e -> e != t && Targets.distance(p, e) < 3.2)) {
            mx = back[0];
            mz = back[1];
        }

        boolean sweeps = Weapons.melee(p, p.getMainHandItem()).sweep();
        boolean friendsNear = sweeps && friendsBeside(p, t);
        boolean single = byId.size() == 1 || friendsNear;
        // A hit in the air is a critical one and does not sweep.
        boolean leap = single && (aggression > 0.3 || friendsNear) && p.onGround() && charge > 0.5 && distance < reach + 0.3 && !p.isInWater()
                && !Control.besideCliff(p) && !(friendsNear ? Modules.CRITICALS.replacesLeap(p) : Modules.CRITICALS.works());
        Control.move(mx, mz, leap || Control.climbs(p, mx, mz), distance > (witch ? 2.5 : 4));
        if (!hands) return;

        Control.look(p, t.getBoundingBox().getCenter());
        if (Hands.using() && !raised(p)) Hands.release(this, p);
        if (Hands.using() && !raised(p)) return;
        if (p.getInventory().selected != slot) {
            Hands.release(this, p);
            Hands.select(p, slot);
            return;
        }
        boolean rising = !p.onGround() && p.getDeltaMovement().y > 0 && !p.isInWater();
        Blow first = canBlock(p) ? first(blows, window(p)) : null;
        boolean ready = charge >= 1 && canHit(p, t) && !rising && !(friendsNear && p.onGround() && !Modules.CRITICALS.replacesLeap(p));
        if (ready && (first == null || !opens(p, t, blows))) {
            Hands.release(this, p);
            Hands.attack(p, t);
        }
        // Down again at once afterwards, because it slows every step.
        // The eyes stay on the enemy as long as the shield covers the other one from there.
        if (first != null) block(p, first, t);
        else Hands.release(this, p);
    }

    private boolean friendsBeside(LocalPlayer p, LivingEntity t) {
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, t.getBoundingBox().inflate(1.2, 0.5, 1.2))) {
            Kind k = Targets.kind(e);
            if (e != t && e != p && k != null && !k.isTarget(players.value, animals.value)) return true;
        }
        return false;
    }

    private static boolean clear(LocalPlayer p, double x, double z) {
        double l = Math.hypot(x, z);
        return l < 1e-3 || Control.walkable(p, p.getX() + x / l * 1.5, p.getZ() + z / l * 1.5);
    }

    /** A hit that is on its way. @param from where it comes from @param by who strikes, -1 for something that flies already @param ticks until it lands */
    private record Blow(Vec3 from, int by, double ticks, boolean explosion) {}

    /** Every hit that can be foreseen and blocked. */
    private List<Blow> blows(LocalPlayer p, List<Enemy> enemies, Map<Integer, LivingEntity> byId, List<Dodge.Arrow> arrows) {
        List<Blow> out = new ArrayList<>();
        for (Enemy e : enemies) {
            LivingEntity by = byId.get(e.id());
            if (by instanceof Creeper c) {
                double grows = c.getSwelling(1) - c.getSwelling(0);
                if (e.exploding() && grows > 0 && p.distanceTo(c) < 7 && p.hasLineOfSight(c)) out.add(new Blow(c.getEyePosition(), e.id(), (1 - c.getSwelling(1)) / grows, true));
                continue;
            }
            boolean bow = by.getMainHandItem().getItem() instanceof ProjectileWeaponItem;
            if (bow) {
                // Drawn for a second, then the arrow flies.
                int drawn = by.isUsingItem() ? by.getTicksUsingItem() : 0;
                if (e.ranged() && drawn > 0) out.add(new Blow(by.getEyePosition(), e.id(), Math.max(0, 20 - drawn) + e.distance() / 1.6, false));
                continue;
            }
            boolean axe = by.getMainHandItem().canDisableShield(p.getOffhandItem(), p, by);
            if (!axe && !e.ranged() && !e.first() && p.hasLineOfSight(by)) out.add(new Blow(by.getEyePosition(), e.id(), parry.next(e.id(), now, reach(by)), false));
        }
        for (Dodge.Arrow a : arrows)
            out.add(new Blow(p.getEyePosition().add(new Vec3(-a.vx() * 10, 0, -a.vz() * 10)), -1, Math.hypot(a.x() - p.getX(), a.z() - p.getZ()) / Math.max(0.1, Math.hypot(a.vx(), a.vz())), false));
        return out;
    }

    private static double reach(LivingEntity e) {
        return 0.5 + 1.5 * e.getBbWidth();
    }

    /** The next one within this time, an explosion before all others. */
    private Blow first(List<Blow> blows, double within) {
        return blows.stream().filter(b -> lands(b, within)).min(Comparator.comparing((Blow b) -> !b.explosion()).thenComparingDouble(Blow::ticks)).orElse(null);
    }

    private boolean lands(Blow b, double within) {
        return b.ticks() < within && (b.by() < 0 || b.ticks() > 0 || b.explosion() || parry.waits(b.by(), now));
    }

    /** An own hit now would leave the player open. A hit pushes its target out of reach, or kills it. */
    private boolean opens(LocalPlayer p, LivingEntity t, List<Blow> blows) {
        boolean stopped = t.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE) < 0.5 || Damage.taken(Weapons.melee(p, p.getMainHandItem()).damage(), Weapons.defence(t)) >= Weapons.health(t);
        return blows.stream().anyMatch(b -> !(stopped && b.by() == t.getId()) && lands(b, lead(p)));
    }

    /** Ticks from raising the shield until the server lets it protect. */
    private static double lead(LocalPlayer p) {
        var me = p.connection.getPlayerInfo(p.getUUID());
        return 5 + 1 + (me == null ? 0 : Math.ceil(me.getLatency() / 50.0));
    }

    private double window(LocalPlayer p) {
        return canBlock(p) ? Math.max(ahead.value * 20, lead(p) + 1) : 0;
    }

    private boolean canBlock(LocalPlayer p) {
        return shield.value && Hands.isShield(p.getOffhandItem()) && !p.getCooldowns().isOnCooldown(p.getOffhandItem().getItem());
    }

    /** Asked by the shelter when a creeper stands where a wall belongs. @return false when the shield would not cover every creeper around */
    boolean shields(LocalPlayer p, Creeper by) {
        if (!active() || !canBlock(p) || !p.level().getEntitiesOfClass(Creeper.class, p.getBoundingBox().inflate(5), LivingEntity::isAlive)
                .stream().allMatch(c -> covers(p, by.position(), c.position()))) return false;
        shielding = now + 30;
        return true;
    }

    private boolean raised(LocalPlayer p) {
        return Hands.using(this) && Hands.isShield(p.getUseItem());
    }

    private void block(LocalPlayer p, Blow b) {
        block(p, b, null);
    }

    private void block(LocalPlayer p, Blow b, LivingEntity target) {
        if (target == null || !covers(p, target.position(), b.from())) Control.look(p, b.from());
        if (Hands.using(this) && !raised(p)) Hands.release(this, p);
        if (!Hands.using(this)) Hands.use(this, p, Hands.OFFHAND, 200);
    }

    private static boolean covers(LocalPlayer p, Vec3 looked, Vec3 from) {
        Vec3 a = looked.subtract(p.position()).multiply(1, 0, 1).normalize(), b = from.subtract(p.position()).multiply(1, 0, 1).normalize();
        return a.dot(b) > COVERED;
    }

    private void wearShield(LocalPlayer p) {
        if (!shield.value || !p.getOffhandItem().isEmpty() || !Hands.inventoryFree(p) || Hands.using()) return;
        int slot = Use.find(p, s -> Hands.isShield(s) ? 1 : 0);
        if (slot >= 0) Hands.click(p, slot, Hands.OFFHAND, ClickType.SWAP);
    }

    /** Runs out of the line of fire, or away from melee enemies. @return false when there is no way */
    private boolean evade(LocalPlayer p, List<Dodge.Shooter> shooters, List<Dodge.Arrow> arrows, double[] away, boolean run) {
        double x, z;
        if (!shooters.isEmpty() || !arrows.isEmpty()) {
            Dodge.Step s = dodge.next(p.getX(), p.getZ(), run ? RUN : 0.1, shooters, arrows, (a, b) -> Control.walkable(p, a, b), (a, b) -> covered(p, shooters, a, b));
            if (s == null) return false;
            x = s.dx();
            z = s.dz();
        } else if (away != null) {
            x = away[0];
            z = away[1];
        } else {
            return false;
        }
        runs = run && !p.isUsingItem();
        if (run) Control.look(p, p.getEyePosition().add(x * 5, 0, z * 5));
        Control.move(x, z, Control.climbs(p, x, z), run);
        return true;
    }

    private static boolean covered(LocalPlayer p, List<Dodge.Shooter> shooters, double x, double z) {
        Vec3 me = new Vec3(x, p.getEyeY() - 0.4, z);
        for (Dodge.Shooter s : shooters) {
            Vec3 eye = new Vec3(s.x(), p.getEyeY(), s.z());
            if (p.level().clip(new ClipContext(eye, me, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS) return false;
        }
        return true;
    }

    /** Direction that brings the most distance to the nearest enemy, or null when none gains any. */
    private double[] flee(LocalPlayer p, Iterable<LivingEntity> enemies) {
        double here = nearest(enemies, p.getX(), p.getZ()), best = here + 0.5;
        double[] out = null;
        for (int i = 0; i < 16; i++) {
            double x = Math.cos(Math.PI * i / 8), z = Math.sin(Math.PI * i / 8);
            double tx = p.getX() + x * 2.5, tz = p.getZ() + z * 2.5, d = nearest(enemies, tx, tz);
            if (d > best && Control.walkable(p, tx, tz)) {
                best = d;
                out = new double[] {x, z};
            }
        }
        // The way taken stays the way as long as it leads on, even when another one is a little better now.
        if (fleeing != null && out != null) {
            double tx = p.getX() + fleeing[0] * 2.5, tz = p.getZ() + fleeing[1] * 2.5, d = nearest(enemies, tx, tz);
            if (d > here + 0.5 && d > best - 1 && Control.walkable(p, tx, tz)) return fleeing;
        }
        return fleeing = out;
    }

    private static double nearest(Iterable<LivingEntity> enemies, double x, double z) {
        double d = 99;
        for (LivingEntity e : enemies) d = Math.min(d, Math.hypot(e.getX() - x, e.getZ() - z));
        return d;
    }

    private static Vec3 threat(LocalPlayer p, Iterable<LivingEntity> enemies) {
        Vec3 sum = Vec3.ZERO;
        for (Entity e : enemies) {
            Vec3 to = e.position().subtract(p.position()).multiply(1, 0, 1);
            sum = sum.add(to.normalize().scale(1 / Math.max(1, to.length())));
        }
        return sum;
    }

    private void shoot(LocalPlayer p, LivingEntity t, int slot) {
        ItemStack s = p.getInventory().getItem(slot);
        double speed = s.getItem() instanceof CrossbowItem ? 3.15 : 3;
        double ticks = p.distanceTo(t) / speed;
        // Arrows lose 0.05 per tick of vertical speed; the target keeps moving meanwhile.
        Control.look(p, t.getEyePosition().add(t.getDeltaMovement().multiply(ticks, 0, ticks)).add(0, 0.025 * ticks * ticks, 0));
        if (!Hands.using(this)) {
            Hands.use(this, p, slot, 80);
            return;
        }
        int needed = s.getItem() instanceof CrossbowItem ? CrossbowItem.getChargeDuration(s, p) + 1 : 21;
        if (p.getTicksUsingItem() >= needed && p.hasLineOfSight(t)) Hands.release(this, p);
    }
}
