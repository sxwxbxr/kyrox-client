package com.sxwxbxr.hausclient.modules;

import com.sxwxbxr.hausclient.Hands;
import com.sxwxbxr.hausclient.Module;
import com.sxwxbxr.hausclient.Targets;
import com.sxwxbxr.hausclient.Weapons;
import com.sxwxbxr.hausclient.core.Setting;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.ClipContext;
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

        Aura(String id, String name, double range, double max) {
            super(Category.KAMPF, id, name);
            this.range = num("reichweite", "Reichweite", range, 2, max, 0.1);
        }

        protected abstract void strike(LocalPlayer p, List<LivingEntity> targets);

        @Override protected void tick(LocalPlayer p) {
            if (p.isUsingItem() || !p.isAlive() || p.getAttackStrengthScale(0) < 1) return;
            List<LivingEntity> targets = Targets.near(p, range.value, players.value, animals.value, true);
            if (targets.isEmpty() || !Hands.claim(this)) return;
            if (weapon.value) {
                int slot = Weapons.best(p, targets.get(0), targets.size());
                if (slot != p.getInventory().getSelectedSlot()) {
                    // Changing the weapon restarts the cooldown, so the hit waits for the next full charge.
                    Hands.select(p, slot);
                    return;
                }
            }
            strike(p, targets);
        }
    }

    public static final class Killaura extends Aura {
        public Killaura() {
            super("killaura", "Killaura", 3, 6);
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

    public static final class AutoSteal extends Module {
        private final Setting.Num delay = num("pause", "Ticks zwischen den Klicks", 1, 0, 10, 1);
        private final Setting.Bool close = bool("schliessen", "Danach schliessen", true);
        private int menu = -1, next, wait;

        public AutoSteal() {
            super(Category.ALLTAG, "autosteal", "AutoSteal");
        }

        @Override protected void tick(LocalPlayer p) {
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
                MC.gameMode.handleContainerInput(m.containerId, next, 0, ContainerInput.QUICK_MOVE, p);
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
