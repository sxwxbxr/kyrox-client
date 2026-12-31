package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Targets;
import com.sxwxbxr.kyrox.Weapons;
import com.sxwxbxr.kyrox.core.Guard;
import com.sxwxbxr.kyrox.core.Kind;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class Combat {
    private Combat() {}

    /** Shared by the three auras: who, how far, with what. Pets and villagers have no switch on purpose. */
    public abstract static class Aura extends Module {
        protected final Setting.Num range;
        protected final Setting.Bool players = bool("spieler", "Spieler angreifen", false);
        protected final Setting.Bool animals = bool("tiere", "Tiere und neutrale Mobs", false);
        protected final Setting.Bool weapon = bool("waffe", "Beste Waffe nehmen", true);

        private final Guard guard = new Guard();
        private long now;
        private boolean fighting;

        Aura(String id, String name, double range, double max) {
            super(Category.KAMPF, id, name);
            this.range = num("reichweite", "Reichweite", range, 2, max, 0.1);
        }

        /** Baritone has to wait; gives up on somebody who takes no damage. */
        public boolean fighting() {
            return active() && fighting;
        }

        @Override protected void onDisable(LocalPlayer p) {
            guard.reset();
            fighting = false;
        }

        protected abstract void strike(LocalPlayer p, List<LivingEntity> targets);

        @Override protected void tick(LocalPlayer p) {
            // Two of them would take the hands from each other, and AutoFight could not look at its enemy any more.
            if (!p.isAlive() || Modules.AUTO_FIGHT.defending()) {
                fighting = false;
                return;
            }
            List<LivingEntity> targets = Targets.near(p, range.value, players.value, animals.value, true);
            fighting = guard.tick(++now, targets.isEmpty() ? -1 : targets.get(0).getId(), targets.isEmpty() ? 0 : targets.get(0).getHealth(), false);
            boolean charged = p.getAttackStrengthScale(0) >= 1;
            // The hands stay taken between two hits, or AutoTool would put its tool there and the charge would start again.
            if (targets.isEmpty() || p.isUsingItem() || !fighting && !charged || !Hands.claim(this)) return;
            if (weapon.value) {
                int slot = Weapons.best(p, targets.get(0), targets.size());
                if (slot != p.getInventory().selected) {
                    // Changing the weapon restarts the cooldown, so the hit waits for the next full charge.
                    Hands.select(p, slot);
                    return;
                }
            }
            if (charged) strike(p, targets);
        }
    }

    public static final class Killaura extends Aura {
        public Killaura() {
            super("killaura", "Killaura", 3, 6);
        }

        /** How far AutoFight may hit, which strikes in its place during a fight. */
        double reach(LocalPlayer p) {
            return active() ? Math.max(range.value, p.entityInteractionRange()) : p.entityInteractionRange();
        }

        @Override protected void strike(LocalPlayer p, List<LivingEntity> targets) {
            Hands.attack(p, targets.get(0));
        }
    }

    /** Only the first hit is a full one: each attack restarts the cooldown on the server too. */
    public static final class Multiaura extends Aura {
        public Multiaura() {
            super("multiaura", "Multiaura", 3, 6);
        }

        @Override protected void strike(LocalPlayer p, List<LivingEntity> targets) {
            targets.forEach(t -> Hands.attack(p, t));
        }
    }

    public static final class TpAura extends Aura {
        private static final double REACH = 2.5;

        public TpAura() {
            super("tpaura", "TP-Aura", 8, 9);
        }

        @Override protected void strike(LocalPlayer p, List<LivingEntity> targets) {
            LivingEntity t = targets.get(0);
            if (Targets.distance(p, t) <= REACH + 0.5) {
                Hands.attack(p, t);
                return;
            }
            // The server refuses jumps over 10 blocks or through walls; the hit follows after the position was sent.
            Vec3 way = p.position().subtract(t.position()).normalize().scale(REACH);
            Vec3 goal = new Vec3(t.getX() + way.x, t.getY(), t.getZ() + way.z);
            Vec3 middle = new Vec3(0, p.getBbHeight() / 2, 0);
            boolean free = p.level().noCollision(p, p.getBoundingBox().move(goal.subtract(p.position())))
                    && p.level().clip(new ClipContext(p.position().add(middle), goal.add(middle), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p)).getType() == HitResult.Type.MISS;
            if (free) p.setPos(goal);
        }
    }

    /** The attack key held down: hits what is aimed at, but only fully charged. */
    public static final class Timing extends Module {
        private final Setting.Bool players = bool("spieler", "Spieler angreifen", false);
        private final Setting.Bool animals = bool("tiere", "Tiere und neutrale Mobs", true);
        private boolean asked;

        public Timing() {
            super(Category.KAMPF, "timing", "Perfektes Timing");
        }

        private boolean allowed(Entity e) {
            if (!(e instanceof LivingEntity) || !e.isAlive()) return false;
            Kind kind = Targets.kind(e);
            return kind != null && kind.isTarget(players.value, animals.value);
        }

        /** A hit during the first half of the protection time after the last one would do nothing. */
        private static boolean ready(LocalPlayer p, Entity target) {
            return p.getAttackStrengthScale(0) >= 1 && ((LivingEntity) target).invulnerableTime <= 10;
        }

        /** Whether the game's own hit has to wait, or was asked for by this module and now meets somebody else. */
        public boolean refuses(LocalPlayer p, Entity target) {
            return active() && (allowed(target) ? !ready(p, target) : asked);
        }

        @Override protected void tick(LocalPlayer p) {
            asked = false;
            if (MC.screen != null || !MC.options.keyAttack.isDown() || p.isUsingItem() || !(MC.hitResult instanceof EntityHitResult hit)) return;
            if (!allowed(hit.getEntity()) || !ready(p, hit.getEntity()) || !Hands.claim(this)) return;
            // The game's own way, so that mods with their own attacks take part.
            asked = true;
            KeyMapping.click(MC.options.keyAttack.getKey());
        }
    }

    public static final class AutoSteal extends Module {
        private final Setting.Num delay = num("pause", "Ticks zwischen den Klicks", 1, 0, 10, 1);
        private final Setting.Bool close = bool("schliessen", "Danach schliessen", true);
        private int menu = -1, next, wait;

        public AutoSteal() {
            super(Category.ALLTAG, "autosteal", "AutoSteal");
        }

        @Override protected void tick(LocalPlayer p) {
            // These put things into the chest.
            if (Modules.AFK_MINING.storing() || Modules.HOME.running()) return;
            var m = p.containerMenu;
            if (!(m instanceof ChestMenu || m instanceof ShulkerBoxMenu) || !m.getCarried().isEmpty()) return;
            if (m.containerId != menu) {
                menu = m.containerId;
                next = 0;
                // The content arrives after the window.
                wait = 3;
            }
            if (wait-- > 0) return;
            for (; next < m.slots.size(); next++) {
                Slot s = m.slots.get(next);
                if (s.container == p.getInventory() || !s.hasItem() || !s.mayPickup(p)) continue;
                MC.gameMode.handleInventoryMouseClick(m.containerId, next, 0, ClickType.QUICK_MOVE, p);
                if (delay.value > 0) {
                    next++;
                    wait = delay.asInt();
                    return;
                }
            }
            // Closing with leftovers would hide that the inventory is full.
            boolean empty = m.slots.stream().noneMatch(s -> s.container != p.getInventory() && s.hasItem());
            if (close.value && empty) p.closeContainer();
        }
    }
}
