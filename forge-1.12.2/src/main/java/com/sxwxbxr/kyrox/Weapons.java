package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Damage;
import com.sxwxbxr.kyrox.core.Fight.Weapon;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttribute;
import net.minecraft.init.Enchantments;
import net.minecraft.init.MobEffects;
import net.minecraft.inventory.EntityEquipmentSlot;
import net.minecraft.item.ItemArrow;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.potion.PotionEffect;

/** Hotbar weapons judged by their attributes, so mod weapons count like vanilla ones. */
public final class Weapons {
    public static final class Hotbar {
        private final List<Weapon> weapons = new ArrayList<>();
        /** Hotbar slot of each weapon, same order. */
        private final List<Integer> slots = new ArrayList<>();

        public List<Weapon> weapons() {
            return weapons;
        }

        public List<Integer> slots() {
            return slots;
        }
    }

    private Weapons() {}

    public static int level(ItemStack s, Enchantment e) {
        return EnchantmentHelper.getEnchantmentLevel(e, s);
    }

    /** Base value of the player with the modifiers this item has in the main hand. */
    private static double with(EntityPlayerSP p, ItemStack s, IAttribute attribute) {
        double base = p.getEntityAttribute(attribute).getBaseValue(), add = base;
        var modifiers = s.getAttributeModifiers(EntityEquipmentSlot.MAINHAND).get(attribute.getName());
        for (AttributeModifier m : modifiers) if (m.getOperation() == 0) add += m.getAmount();
        double out = add;
        for (AttributeModifier m : modifiers) if (m.getOperation() == 1) out += add * m.getAmount();
        for (AttributeModifier m : modifiers) if (m.getOperation() == 2) out *= 1 + m.getAmount();
        return out;
    }

    public static Weapon melee(EntityPlayerSP p, ItemStack s) {
        double damage = with(p, s, SharedMonsterAttributes.ATTACK_DAMAGE);
        double speed = with(p, s, SharedMonsterAttributes.ATTACK_SPEED);
        int sharp = level(s, Enchantments.SHARPNESS);
        PotionEffect strength = p.getActivePotionEffect(MobEffects.STRENGTH);
        if (strength != null) damage += 3 * (strength.getAmplifier() + 1);
        if (p.isPotionActive(MobEffects.WEAKNESS)) damage -= 4 * (p.getActivePotionEffect(MobEffects.WEAKNESS).getAmplifier() + 1);
        // Critical hits count only as far as they really happen; they do not multiply the enchantment.
        damage *= 1 + 0.5 * Modules.CRITICALS.share();
        if (sharp > 0) damage += 0.5 * sharp + 0.5;
        return new Weapon(Math.max(0, damage), 20 / Math.max(0.1, speed), s.getItem() instanceof ItemSword, false);
    }

    /** One more use may break it. */
    public static boolean breaking(ItemStack s) {
        return s.isItemStackDamageable() && s.getItemDamage() >= s.getMaxDamage();
    }

    private static boolean arrows(EntityPlayerSP p) {
        for (int i = 0; i < p.inventory.getSizeInventory(); i++) if (p.inventory.getStackInSlot(i).getItem() instanceof ItemArrow) return true;
        return false;
    }

    public static Hotbar hotbar(EntityPlayerSP p) {
        Hotbar out = new Hotbar();
        boolean ammo = arrows(p);
        for (int i = 0; i < 9; i++) {
            ItemStack s = p.inventory.getStackInSlot(i);
            boolean usable = !breaking(s);
            if (usable || i == p.inventory.currentItem) {
                Weapon w = usable ? melee(p, s) : new Weapon(1, 5, false, false);
                out.weapons.add(i == p.inventory.currentItem ? w.held(p.getCooledAttackStrength(0)) : w);
                out.slots.add(i);
            }
            // Vanilla bows and everything built on them; other ranged weapons of mods are left alone.
            if (usable && ammo && s.getItem() instanceof ItemBow) {
                int power = level(s, Enchantments.POWER);
                out.weapons.add(new Weapon(6 + (power > 0 ? 1.5 * power + 1.5 : 0), 24, false, true));
                out.slots.add(i);
            }
        }
        return out;
    }

    public static Damage.Defence defence(EntityLivingBase e) {
        PotionEffect resistance = e.getActivePotionEffect(MobEffects.RESISTANCE);
        var toughness = e.getEntityAttribute(SharedMonsterAttributes.ARMOR_TOUGHNESS);
        return new Damage.Defence(e.getTotalArmorValue(), toughness == null ? 0 : toughness.getAttributeValue(),
                e instanceof EntityPlayerSP ? protection((EntityPlayerSP) e) : 0, resistance == null ? 0 : resistance.getAmplifier() + 1);
    }

    private static double protection(EntityPlayerSP p) {
        int sum = 0;
        for (ItemStack s : p.inventory.armorInventory) sum += level(s, Enchantments.PROTECTION);
        return sum;
    }

    /**
     * What counts as health. With First Aid the head or the body alone kill, so the worst of them bounds the total,
     * expressed in points of the whole.
     */
    public static double health(EntityLivingBase e) {
        double total = e.getHealth() + e.getAbsorptionAmount();
        if (!(e instanceof EntityPlayerSP)) return total;
        double[] vital = RlLink.vital((EntityPlayerSP) e);
        return vital == null ? total : Math.min(total, vital[1] * e.getMaxHealth());
    }

    /** Slot of the melee weapon that kills this target fastest. */
    public static int best(EntityPlayerSP p, EntityLivingBase target, int group) {
        Hotbar h = hotbar(p);
        var e = new com.sxwxbxr.kyrox.core.Fight.Enemy(0, health(target), defence(target), 0, 20, 0, false, false, true, true);
        int i = com.sxwxbxr.kyrox.core.Fight.bestWeapon(h.weapons, e, false, group);
        return i < 0 ? p.inventory.currentItem : h.slots.get(i);
    }
}
