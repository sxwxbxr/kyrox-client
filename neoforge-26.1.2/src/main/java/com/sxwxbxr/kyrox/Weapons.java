package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Damage;
import com.sxwxbxr.kyrox.core.Fight.Weapon;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.neoforge.common.ItemAbilities;

/** Hotbar weapons judged by their attributes, so mod weapons count like vanilla ones. */
public final class Weapons {
    /** @param slots hotbar slot of each weapon, same order */
    public record Hotbar(List<Weapon> weapons, List<Integer> slots) {}

    private Weapons() {}

    public static int level(LocalPlayer p, ItemStack s, ResourceKey<Enchantment> e) {
        return p.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(e).map(s::getEnchantmentLevel).orElse(0);
    }

    public static Weapon melee(LocalPlayer p, ItemStack s) {
        var m = s.getAttributeModifiers();
        double damage = m.compute(Attributes.ATTACK_DAMAGE, p.getAttributeBaseValue(Attributes.ATTACK_DAMAGE), EquipmentSlot.MAINHAND);
        double speed = m.compute(Attributes.ATTACK_SPEED, p.getAttributeBaseValue(Attributes.ATTACK_SPEED), EquipmentSlot.MAINHAND);
        int sharp = level(p, s, Enchantments.SHARPNESS);
        var strength = p.getEffect(MobEffects.STRENGTH);
        if (strength != null) damage += 3 * (strength.getAmplifier() + 1);
        if (p.hasEffect(MobEffects.WEAKNESS)) damage -= 4 * (p.getEffect(MobEffects.WEAKNESS).getAmplifier() + 1);
        // Critical hits count only as far as they really happen; they do not multiply the enchantment.
        damage *= 1 + 0.5 * Modules.CRITICALS.share();
        if (sharp > 0) damage += 0.5 * sharp + 0.5;
        return new Weapon(Math.max(0, damage), 20 / Math.max(0.1, speed), s.canPerformAction(ItemAbilities.SWORD_SWEEP), false);
    }

    public static Hotbar hotbar(LocalPlayer p) {
        Hotbar out = new Hotbar(new ArrayList<>(), new ArrayList<>());
        int selected = p.getInventory().getSelectedSlot();
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            boolean breaking = s.nextDamageWillBreak();
            // Spears attack by holding the key, which this client does not do.
            boolean usable = !breaking && !s.has(DataComponents.PIERCING_WEAPON);
            if (usable || i == selected) {
                Weapon w = usable ? melee(p, s) : new Weapon(1, 5, false, false);
                out.weapons.add(i == selected ? w.held(p.getAttackStrengthScale(0)) : w);
                out.slots.add(i);
            }
            if (!breaking && !p.getProjectile(s).isEmpty()) {
                if (s.getItem() instanceof BowItem) {
                    int power = level(p, s, Enchantments.POWER);
                    out.weapons.add(new Weapon(6 + (power > 0 ? 1.5 * power + 1.5 : 0), 24, false, true));
                    out.slots.add(i);
                } else if (s.getItem() instanceof CrossbowItem) {
                    out.weapons.add(new Weapon(7, CrossbowItem.getChargeDuration(s, p) + 6, false, true));
                    out.slots.add(i);
                }
            }
        }
        return out;
    }

    public static Damage.Defence defence(LivingEntity e) {
        var resistance = e.getEffect(MobEffects.RESISTANCE);
        return new Damage.Defence(e.getArmorValue(), e.getAttributes().hasAttribute(Attributes.ARMOR_TOUGHNESS) ? e.getAttributeValue(Attributes.ARMOR_TOUGHNESS) : 0,
                e instanceof LocalPlayer p ? protection(p) : 0, resistance == null ? 0 : resistance.getAmplifier() + 1);
    }

    private static double protection(LocalPlayer p) {
        int sum = 0;
        for (EquipmentSlot slot : EquipmentSlot.values()) if (slot.isArmor()) sum += level(p, p.getItemBySlot(slot), Enchantments.PROTECTION);
        return sum;
    }

    public static double health(LivingEntity e) {
        return e.getHealth() + e.getAbsorptionAmount();
    }

    /** Slot of the melee weapon that kills this target fastest. */
    public static int best(LocalPlayer p, LivingEntity target, int group) {
        Hotbar h = hotbar(p);
        var e = new com.sxwxbxr.kyrox.core.Fight.Enemy(0, health(target), defence(target), 0, 20, 0, false, false, true, true);
        int i = com.sxwxbxr.kyrox.core.Fight.bestWeapon(h.weapons, e, false, group);
        return i < 0 ? p.getInventory().getSelectedSlot() : h.slots.get(i);
    }
}
