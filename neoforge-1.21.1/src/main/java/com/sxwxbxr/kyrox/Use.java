package com.sxwxbxr.kyrox;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.LingeringPotionItem;
import net.minecraft.world.item.SplashPotionItem;
import net.minecraft.world.item.ChorusFruitItem;
import net.minecraft.world.item.SuspiciousStewItem;
import net.minecraft.world.item.UseAnim;

/** Finds food, healing and potions in the inventory by what they do, not by name. */
public final class Use {
    private Use() {}

    /** Everything that eating, drinking or throwing this gives. */
    private static List<MobEffectInstance> effects(ItemStack s) {
        List<MobEffectInstance> out = new ArrayList<>();
        var potion = s.get(DataComponents.POTION_CONTENTS);
        if (potion != null) potion.getAllEffects().forEach(out::add);
        var food = s.get(DataComponents.FOOD);
        if (food != null) food.effects().forEach(e -> out.add(e.effect()));
        return out;
    }

    private static boolean harmless(ItemStack s) {
        // Teleports, and a stew does not show what is in it.
        if (s.getItem() instanceof ChorusFruitItem || s.getItem() instanceof SuspiciousStewItem) return false;
        return effects(s).stream().noneMatch(e -> e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL);
    }

    private static boolean has(ItemStack s, Holder<MobEffect> effect) {
        return effects(s).stream().anyMatch(e -> e.is(effect));
    }

    private static boolean consumable(ItemStack s) {
        return s.getUseAnimation() == UseAnim.EAT || s.getUseAnimation() == UseAnim.DRINK;
    }

    public static boolean thrown(ItemStack s) {
        return s.getItem() instanceof SplashPotionItem;
    }

    /** Inventory slot 0 to 35 with the highest score above zero, or -1. */
    public static int find(LocalPlayer p, ToDoubleFunction<ItemStack> score) {
        int best = -1;
        double top = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.isEmpty() || p.getCooldowns().isOnCooldown(s.getItem())) continue;
            double v = score.applyAsDouble(s);
            if (v > top) {
                top = v;
                best = i;
            }
        }
        return best;
    }

    public static int food(LocalPlayer p) {
        int missing = 20 - p.getFoodData().getFoodLevel();
        return find(p, s -> {
            var food = s.get(DataComponents.FOOD);
            // Items with effects are kept for fights.
            if (food == null || !consumable(s) || !effects(s).isEmpty() || !harmless(s)) return 0;
            return Math.min(food.nutrition(), missing) + 0.1 * food.saturation() - 0.2 * Math.max(0, food.nutrition() - missing) + 0.01;
        });
    }

    public static boolean meal(ItemStack s) {
        return s.has(DataComponents.FOOD) && consumable(s) && effects(s).isEmpty() && harmless(s);
    }

    /** Plain food items in the inventory. */
    public static int meals(LocalPlayer p) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (meal(s)) n += s.getCount();
        }
        return n;
    }

    /** Healing potion or golden apple; plain food only heals over time and counts little. */
    public static int healing(LocalPlayer p) {
        boolean regenerating = p.hasEffect(MobEffects.REGENERATION);
        return find(p, s -> {
            if (!harmless(s) || s.getItem() instanceof LingeringPotionItem) return 0;
            boolean usable = consumable(s) || thrown(s);
            if (!usable) return 0;
            if (has(s, MobEffects.HEAL)) return thrown(s) ? 10 : 8;
            if (!regenerating && has(s, MobEffects.REGENERATION)) return has(s, MobEffects.ABSORPTION) ? 6 : 5;
            var food = s.get(DataComponents.FOOD);
            return food != null && effects(s).isEmpty() && p.getFoodData().needsFood() ? 1 + 0.1 * food.saturation() : 0;
        });
    }

    /** Healing potions and golden apples in the inventory. */
    public static int heals(LocalPlayer p) {
        int n = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (harmless(s) && (has(s, MobEffects.HEAL) || has(s, MobEffects.REGENERATION))) n += s.getCount();
        }
        return n;
    }

    /** Strength, speed or fire resistance that is not running yet. */
    public static int preparation(LocalPlayer p) {
        return find(p, s -> {
            if (s.has(DataComponents.FOOD) || !harmless(s) || s.getItem() instanceof LingeringPotionItem) return 0;
            if (!consumable(s) && !thrown(s)) return 0;
            for (var e : List.of(MobEffects.DAMAGE_BOOST, MobEffects.MOVEMENT_SPEED, MobEffects.FIRE_RESISTANCE)) if (!p.hasEffect(e) && has(s, e)) return 1;
            return 0;
        });
    }

    /** Eats, drinks or throws at the own feet. */
    public static boolean start(Object who, LocalPlayer p, int slot) {
        if (slot < 0 || Hands.using()) return false;
        if (thrown(p.getInventory().getItem(slot))) p.setXRot(90);
        return Hands.use(who, p, slot, 100);
    }
}
