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
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.inventory.ClickType;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.ContainerShulkerBox;
import net.minecraft.inventory.Slot;
import net.minecraft.util.math.Vec3d;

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

        @Override protected void onDisable(EntityPlayerSP p) {
            guard.reset();
            fighting = false;
        }

        protected abstract void strike(EntityPlayerSP p, List<EntityLivingBase> targets);

        @Override protected void tick(EntityPlayerSP p) {
            // Two of them would take the hands from each other, and AutoFight could not look at its enemy any more.
            if (!p.isEntityAlive() || Modules.AUTO_FIGHT.defending()) {
                fighting = false;
                return;
            }
            List<EntityLivingBase> targets = Targets.near(p, range.value, players.value, animals.value, true);
            fighting = guard.tick(++now, targets.isEmpty() ? -1 : targets.get(0).getEntityId(), targets.isEmpty() ? 0 : targets.get(0).getHealth(), false);
            boolean charged = p.getCooledAttackStrength(0) >= 1;
            // The hands stay taken between two hits, or AutoTool would put its tool there and the charge would start again.
            if (targets.isEmpty() || p.isHandActive() || !fighting && !charged || !Hands.claim(this)) return;
            if (weapon.value) {
                int slot = Weapons.best(p, targets.get(0), targets.size());
                if (slot != p.inventory.currentItem) {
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
        double reach(double normal) {
            return active() ? Math.max(range.value, normal) : normal;
        }

        @Override protected void strike(EntityPlayerSP p, List<EntityLivingBase> targets) {
            Hands.attack(p, targets.get(0));
        }
    }

    /** Only the first hit is a full one: each attack restarts the cooldown on the server too. */
    public static final class Multiaura extends Aura {
        public Multiaura() {
            super("multiaura", "Multiaura", 3, 6);
        }

        @Override protected void strike(EntityPlayerSP p, List<EntityLivingBase> targets) {
            targets.forEach(t -> Hands.attack(p, t));
        }
    }

    public static final class TpAura extends Aura {
        private static final double REACH = 2.5;

        public TpAura() {
            super("tpaura", "TP-Aura", 8, 9);
        }

        @Override protected void strike(EntityPlayerSP p, List<EntityLivingBase> targets) {
            EntityLivingBase t = targets.get(0);
            if (Targets.distance(p, t) <= REACH + 0.5) {
                Hands.attack(p, t);
                return;
            }
            // The server refuses jumps over 10 blocks or through walls; the hit follows after the position was sent.
            Vec3d way = p.getPositionVector().subtract(t.getPositionVector()).normalize().scale(REACH);
            Vec3d goal = new Vec3d(t.posX + way.x, t.posY, t.posZ + way.z);
            Vec3d middle = new Vec3d(0, p.height / 2, 0);
            boolean free = p.world.getCollisionBoxes(p, p.getEntityBoundingBox().offset(goal.subtract(p.getPositionVector()))).isEmpty()
                    && p.world.rayTraceBlocks(p.getPositionVector().add(middle), goal.add(middle), true, true, false) == null;
            if (free) p.setPosition(goal.x, goal.y, goal.z);
        }
    }

    /** The attack key held down: hits what is aimed at, but only fully charged. */
    public static final class Timing extends Module {
        private final Setting.Bool players = bool("spieler", "Spieler angreifen", false);
        private final Setting.Bool animals = bool("tiere", "Tiere und neutrale Mobs", true);

        public Timing() {
            super(Category.KAMPF, "timing", "Perfektes Timing");
        }

        private boolean allowed(Entity e) {
            if (!(e instanceof EntityLivingBase) || !e.isEntityAlive()) return false;
            Kind kind = Targets.kind(e);
            return kind != null && kind.isTarget(players.value, animals.value);
        }

        /** A hit during the first half of the protection time after the last one would do nothing. */
        private static boolean ready(EntityPlayerSP p, Entity target) {
            return p.getCooledAttackStrength(0) >= 1 && ((EntityLivingBase) target).hurtResistantTime <= 10;
        }

        /** The game's own hit would come too early and waste the charge. */
        public boolean refuses(EntityPlayerSP p, Entity target) {
            return active() && allowed(target) && !ready(p, target);
        }

        @Override protected void tick(EntityPlayerSP p) {
            if (MC.currentScreen != null || !MC.gameSettings.keyBindAttack.isKeyDown() || p.isHandActive() || MC.objectMouseOver == null) return;
            Entity target = MC.objectMouseOver.entityHit;
            if (allowed(target) && ready(p, target) && Hands.claim(this)) Hands.attack(p, (EntityLivingBase) target);
        }
    }

    public static final class AutoSteal extends Module {
        private final Setting.Num delay = num("pause", "Ticks zwischen den Klicks", 1, 0, 10, 1);
        private final Setting.Bool close = bool("schliessen", "Danach schliessen", true);
        private int menu = -1, next, wait;

        public AutoSteal() {
            super(Category.ALLTAG, "autosteal", "AutoSteal");
        }

        @Override protected void tick(EntityPlayerSP p) {
            if (Modules.AFK_MINING.storing()) return;
            Container m = p.openContainer;
            // Chests of mods with their own container class are left alone.
            if (!(m instanceof ContainerChest || m instanceof ContainerShulkerBox) || !p.inventory.getItemStack().isEmpty()) return;
            if (m.windowId != menu) {
                menu = m.windowId;
                next = 0;
                // The content arrives after the window.
                wait = 3;
            }
            if (wait-- > 0) return;
            for (; next < m.inventorySlots.size(); next++) {
                Slot s = m.inventorySlots.get(next);
                if (s.inventory == p.inventory || !s.getHasStack() || !s.canTakeStack(p)) continue;
                MC.playerController.windowClick(m.windowId, next, 0, ClickType.QUICK_MOVE, p);
                if (delay.value > 0) {
                    next++;
                    wait = delay.asInt();
                    return;
                }
            }
            // Closing with leftovers would hide that the inventory is full.
            boolean empty = m.inventorySlots.stream().noneMatch(s -> s.inventory != p.inventory && s.getHasStack());
            if (close.value && empty) p.closeScreen();
        }
    }
}
