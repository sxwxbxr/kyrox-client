package com.sxwxbxr.hausclient;

import java.util.List;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.init.Items;
import net.minecraft.init.MobEffects;
import net.minecraft.item.Item;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemLingeringPotion;
import net.minecraft.item.ItemPotion;
import net.minecraft.item.ItemSplashPotion;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.potion.PotionUtils;
import net.minecraftforge.fml.relauncher.ReflectionHelper;

/** Finds food, healing and potions in the inventory by what they do, as far as 1.12 tells it. */
public final class Use {
    private Use() {}

    /** Effect of a food, which 1.12 keeps private. */
    private static final java.lang.reflect.Field FOOD_EFFECT = ReflectionHelper.findField(ItemFood.class, "potionId", "field_77851_ca");

    private static List<PotionEffect> effects(ItemStack s) {
        return s.getItem() instanceof ItemPotion ? PotionUtils.getEffectsFromStack(s) : java.util.Collections.emptyList();
    }

    /** Food without any effect, good or bad. */
    private static boolean plain(ItemStack s) {
        Item i = s.getItem();
        if (!(i instanceof ItemFood) || i == Items.GOLDEN_APPLE || i == Items.CHORUS_FRUIT || i == Items.ROTTEN_FLESH || i == Items.SPIDER_EYE
                || i == Items.POISONOUS_POTATO || i == Items.CHICKEN || i == Items.FISH && s.getMetadata() == 3) return false;
        try {
            return FOOD_EFFECT.get(i) == null;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean harmless(ItemStack s) {
        return effects(s).stream().noneMatch(e -> e.getPotion().isBadEffect());
    }

    private static boolean has(ItemStack s, Potion effect) {
        return effects(s).stream().anyMatch(e -> e.getPotion() == effect);
    }

    public static boolean thrown(ItemStack s) {
        return s.getItem() instanceof ItemSplashPotion;
    }

    private static boolean drinkable(ItemStack s) {
        return s.getItem() instanceof ItemPotion && !(s.getItem() instanceof ItemLingeringPotion) && harmless(s);
    }

    /** Inventory slot 0 to 35 with the highest score above zero, or -1. */
    public static int find(EntityPlayerSP p, ToDoubleFunction<ItemStack> score) {
        int best = -1;
        double top = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.inventory.getStackInSlot(i);
            if (s.isEmpty() || p.getCooldownTracker().hasCooldown(s.getItem())) continue;
            double v = score.applyAsDouble(s);
            if (v > top) {
                top = v;
                best = i;
            }
        }
        return best;
    }

    public static int food(EntityPlayerSP p) {
        int missing = 20 - p.getFoodStats().getFoodLevel();
        return find(p, s -> {
            // Items with effects are kept for fights.
            if (!plain(s)) return 0;
            ItemFood food = (ItemFood) s.getItem();
            int points = food.getHealAmount(s);
            return Math.min(points, missing) + 0.2 * points * food.getSaturationModifier(s) - 0.2 * Math.max(0, points - missing) + 0.01;
        });
    }

    /** Plain food items in the inventory. */
    public static int meals(EntityPlayerSP p) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.inventory.getStackInSlot(i);
            if (plain(s)) n += s.getCount();
        }
        return n;
    }

    /** Healing potion or golden apple; plain food only heals over time and counts little. */
    public static int healing(EntityPlayerSP p) {
        boolean regenerating = p.isPotionActive(MobEffects.REGENERATION);
        return find(p, s -> {
            if (s.getItem() == Items.GOLDEN_APPLE) return regenerating ? 0 : 6;
            if (drinkable(s)) {
                if (has(s, MobEffects.INSTANT_HEALTH)) return thrown(s) ? 10 : 8;
                return !regenerating && has(s, MobEffects.REGENERATION) ? 5 : 0;
            }
            // RLCraft's First Aid turns off natural regeneration, so food heals nothing there.
            return !RlLink.firstAid() && plain(s) && p.getFoodStats().needFood() ? 1 : 0;
        });
    }

    /** Healing potions and golden apples in the inventory. */
    public static int heals(EntityPlayerSP p) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.inventory.getStackInSlot(i);
            if (s.getItem() == Items.GOLDEN_APPLE || drinkable(s) && (has(s, MobEffects.INSTANT_HEALTH) || has(s, MobEffects.REGENERATION))) n += s.getCount();
        }
        return n;
    }

    /** Strength, speed or fire resistance that is not running yet. */
    public static int preparation(EntityPlayerSP p) {
        return find(p, s -> {
            if (!drinkable(s)) return 0;
            for (Potion e : new Potion[] {MobEffects.STRENGTH, MobEffects.SPEED, MobEffects.FIRE_RESISTANCE}) if (!p.isPotionActive(e) && has(s, e)) return 1;
            return 0;
        });
    }

    /** Eats, drinks or throws at the own feet. */
    public static boolean start(Object who, EntityPlayerSP p, int slot) {
        if (slot < 0 || Hands.using()) return false;
        if (thrown(p.inventory.getStackInSlot(slot))) p.rotationPitch = 90;
        return Hands.use(who, p, slot, 100);
    }
}
