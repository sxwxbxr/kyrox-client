package com.sxwxbxr.kyrox;

import java.util.function.Predicate;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotResult;

/** Only reads Curios slots; nothing here or in the inventory functions ever empties them. */
public final class CuriosLink {
    private static boolean loaded = ModList.get().isLoaded("curios");

    private CuriosLink() {}

    public static boolean wears(LivingEntity e, Predicate<ItemStack> what) {
        try {
            return loaded && Api.wears(e, what);
        } catch (LinkageError x) {
            return unusable(x);
        }
    }

    /** The first worn one, empty if there is none. */
    public static ItemStack worn(LivingEntity e, Predicate<ItemStack> what) {
        try {
            return loaded ? Api.worn(e, what) : ItemStack.EMPTY;
        } catch (LinkageError x) {
            unusable(x);
            return ItemStack.EMPTY;
        }
    }

    /** An empty slot accepts this item. */
    public static boolean fits(LivingEntity e, ItemStack s) {
        try {
            return loaded && Api.fits(e, s);
        } catch (LinkageError x) {
            return unusable(x);
        }
    }

    private static boolean unusable(LinkageError x) {
        loaded = false;
        Kyrox.LOG.error("This version of Curios does not fit", x);
        Modules.message("This version of Curios does not fit, totems and elytra in it do not count");
        return false;
    }

    /** Own class, so that nothing of Curios is loaded when the mod is missing. */
    private static final class Api {
        static boolean wears(LivingEntity e, Predicate<ItemStack> what) {
            return CuriosApi.getCuriosInventory(e).map(h -> h.isEquipped(what)).orElse(false);
        }

        static ItemStack worn(LivingEntity e, Predicate<ItemStack> what) {
            return CuriosApi.getCuriosInventory(e).flatMap(h -> h.findFirstCurio(what)).map(SlotResult::stack).orElse(ItemStack.EMPTY);
        }

        static boolean fits(LivingEntity e, ItemStack s) {
            return CuriosApi.getCuriosInventory(e).map(h -> h.getCurios().values().stream().anyMatch(slots -> {
                var stacks = slots.getStacks();
                for (int i = 0; i < stacks.getSlots(); i++)
                    if (stacks.getStackInSlot(i).isEmpty() && stacks.isItemValid(i, s)) return true;
                return false;
            })).orElse(false);
        }
    }
}
