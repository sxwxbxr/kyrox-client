package com.sxwxbxr.hausclient;

import java.util.function.Predicate;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import top.theillusivec4.curios.api.CuriosApi;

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
        Hausclient.LOG.error("This version of Curios does not fit", x);
        Modules.message("Diese Curios-Version passt nicht, Totems dort zählen nicht");
        return false;
    }

    /** Own class, so that nothing of Curios is loaded when the mod is missing. */
    private static final class Api {
        static boolean wears(LivingEntity e, Predicate<ItemStack> what) {
            return CuriosApi.getCuriosInventory(e).map(h -> h.isEquipped(what)).orElse(false);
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
