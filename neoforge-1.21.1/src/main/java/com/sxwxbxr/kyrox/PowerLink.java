package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Damage;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** Reads how much damage the charge of the MekaSuit and the shield of Draconic Evolution still swallow. */
public final class PowerLink {
    /** In health points. @param magic also holds off what goes through armour */
    public record Reading(double left, double full, boolean magic) {
        static final Reading NONE = new Reading(0, 0, true);
    }

    private static boolean hasMekanism = ModList.get().isLoaded("mekanism"), hasDraconic = ModList.get().isLoaded("draconicevolution");

    private PowerLink() {}

    public static Reading read(LocalPlayer p) {
        Reading r = Reading.NONE;
        try {
            if (hasMekanism) r = Meka.read(p);
        } catch (LinkageError | RuntimeException x) {
            hasMekanism = false;
            unusable("Mekanism", x);
        }
        try {
            if (r.full == 0 && hasDraconic) r = Draconic.read(p);
        } catch (LinkageError | RuntimeException x) {
            hasDraconic = false;
            unusable("Draconic Evolution", x);
        }
        return r;
    }

    private static void unusable(String mod, Throwable x) {
        Kyrox.LOG.error("This version of {} does not fit", mod, x);
        Modules.message("Diese Version von " + mod + " passt nicht, die Ladung der Rüstung zählt nicht mit");
    }

    /** Own classes, so that nothing of the mods is loaded when they are missing. */
    private static final class Meka {
        static Reading read(LocalPlayer p) {
            var gear = mekanism.common.config.MekanismConfig.gear;
            long left = 0, full = 0;
            for (EquipmentSlot slot : EquipmentSlot.values()) {
                if (!slot.isArmor() || slot == EquipmentSlot.BODY) continue;
                ItemStack s = p.getItemBySlot(slot);
                // Only the full suit holds off everything.
                if (!(s.getItem() instanceof mekanism.common.item.gear.ItemMekaSuitArmor)) return Reading.NONE;
                var energy = mekanism.common.util.StorageUtils.getEnergyContainer(s, 0);
                if (energy == null) return Reading.NONE;
                left += energy.getEnergy();
                full += energy.getMaxEnergy();
            }
            long cost = gear.mekaSuitEnergyUsageDamage.get();
            // A server that lets a part through: that part hurts at once, so nothing is counted on.
            if (cost <= 0 || full <= 0 || gear.mekaSuitUnspecifiedDamageRatio.get() < 0.99f) return Reading.NONE;
            // The suit swallows before the armour counts, all else here is reckoned behind it.
            double share = Damage.taken(10, Weapons.defence(p)) / 10 / cost;
            boolean magic = gear.mekaSuitMagicDamageRatio.get() >= 0.99f && mekanism.api.gear.IModuleHelper.INSTANCE.isEnabled(p.getItemBySlot(EquipmentSlot.HEAD),
                    mekanism.common.registries.MekanismModules.INHALATION_PURIFICATION_UNIT);
            return new Reading(left * share, full * share, magic);
        }
    }

    private static final class Draconic {
        static Reading read(LocalPlayer p) {
            ItemStack s = com.brandon3055.draconicevolution.items.equipment.IModularArmor.getArmor(p);
            if (s.isEmpty()) return Reading.NONE;
            try (var host = com.brandon3055.draconicevolution.api.capability.DECapabilities.getHost(s)) {
                if (host == null) return Reading.NONE;
                return host.getEntitiesByType(com.brandon3055.draconicevolution.api.modules.ModuleTypes.SHIELD_CONTROLLER)
                        .map(e -> (com.brandon3055.draconicevolution.api.modules.entities.ShieldControlEntity) e).findAny()
                        .filter(e -> e.isShieldEnabled() && e.getShieldCapacity() > 0)
                        .map(e -> new Reading(Math.min(e.getShieldPoints(), e.getShieldCapacity()), e.getShieldCapacity(), true)).orElse(Reading.NONE);
            }
        }
    }
}
