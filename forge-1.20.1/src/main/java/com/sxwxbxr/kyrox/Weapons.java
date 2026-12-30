package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Damage;
import com.sxwxbxr.kyrox.core.Fight.Weapon;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.common.ToolActions;

/** Hotbar weapons judged by their attributes, so mod weapons count like vanilla ones. */
public final class Weapons {
    /** @param slots hotbar slot of each weapon, same order */
    public record Hotbar(List<Weapon> weapons, List<Integer> slots) {}

    private Weapons() {}

    public static int level(ItemStack s, Enchantment e) {
        return EnchantmentHelper.getTagEnchantmentLevel(e, s);
    }

    /** What an attribute becomes with this item in the main hand. */
    public static double attribute(ItemStack s, Attribute attribute, double base) {
        var modifiers = s.getAttributeModifiers(EquipmentSlot.MAINHAND).get(attribute);
        double added = base;
        for (var m : modifiers) if (m.getOperation() == Operation.ADDITION) added += m.getAmount();
        double out = added;
        for (var m : modifiers) if (m.getOperation() == Operation.MULTIPLY_BASE) out += added * m.getAmount();
        for (var m : modifiers) if (m.getOperation() == Operation.MULTIPLY_TOTAL) out *= 1 + m.getAmount();
        return out;
    }

    /** True when the next use would break the item. */
    private static boolean breaking(ItemStack s) {
        return s.isDamageableItem() && s.getDamageValue() >= s.getMaxDamage() - 1;
    }

    public static Weapon melee(LocalPlayer p, ItemStack s) {
        double damage = attribute(s, Attributes.ATTACK_DAMAGE, p.getAttributeBaseValue(Attributes.ATTACK_DAMAGE));
        double speed = attribute(s, Attributes.ATTACK_SPEED, p.getAttributeBaseValue(Attributes.ATTACK_SPEED));
        var strength = p.getEffect(MobEffects.DAMAGE_BOOST);
        if (strength != null) damage += 3 * (strength.getAmplifier() + 1);
        if (p.hasEffect(MobEffects.WEAKNESS)) damage -= 4 * (p.getEffect(MobEffects.WEAKNESS).getAmplifier() + 1);
        // Critical hits count only as far as they really happen; they do not multiply the enchantment.
        damage = damage * (1 + 0.5 * Modules.CRITICALS.share()) + EnchantmentHelper.getDamageBonus(s, MobType.UNDEFINED);
        return new Weapon(Math.max(0, damage), 20 / Math.max(0.1, speed), s.canPerformAction(ToolActions.SWORD_SWEEP), false);
    }

    public static Hotbar hotbar(LocalPlayer p) {
        Hotbar out = new Hotbar(new ArrayList<>(), new ArrayList<>());
        int selected = p.getInventory().selected;
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.getInventory().getItem(i);
            boolean usable = !breaking(s);
            if (usable || i == selected) {
                Weapon w = usable ? melee(p, s) : new Weapon(1, 5, false, false);
                out.weapons.add(i == selected ? w.held(p.getAttackStrengthScale(0)) : w);
                out.slots.add(i);
            }
            if (usable && !p.getProjectile(s).isEmpty()) {
                if (s.getItem() instanceof BowItem) {
                    int power = level(s, Enchantments.POWER_ARROWS);
                    out.weapons.add(new Weapon(6 + (power > 0 ? 1.5 * power + 1.5 : 0), 24, false, true));
                    out.slots.add(i);
                } else if (s.getItem() instanceof CrossbowItem) {
                    out.weapons.add(new Weapon(7, CrossbowItem.getChargeDuration(s) + 6, false, true));
                    out.slots.add(i);
                }
            }
        }
        return out;
    }

    public static Damage.Defence defence(LivingEntity e) {
        var resistance = e.getEffect(MobEffects.DAMAGE_RESISTANCE);
        return new Damage.Defence(e.getArmorValue(), e.getAttributes().hasAttribute(Attributes.ARMOR_TOUGHNESS) ? e.getAttributeValue(Attributes.ARMOR_TOUGHNESS) : 0,
                e instanceof LocalPlayer p ? protection(p) : 0, resistance == null ? 0 : resistance.getAmplifier() + 1);
    }

    private static double protection(LocalPlayer p) {
        int sum = 0;
        for (ItemStack s : p.getArmorSlots()) sum += level(s, Enchantments.ALL_DAMAGE_PROTECTION);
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
        return i < 0 ? p.getInventory().selected : h.slots.get(i);
    }
}
