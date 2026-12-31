package com.sxwxbxr.kyrox;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** JEI finds this class by itself; without the mod nobody loads it. Tells what lies under the mouse and which machine a kind of recipe needs. */
@JeiPlugin
public final class JeiLink implements IModPlugin {
    @Override public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("kyrox", "jei");
    }

    @Override public void onRuntimeAvailable(IJeiRuntime jei) {
        Kyrox.LOG.info("JEI is there");
        Modules.PROCURE.viewer(() -> pointed(jei), machines(jei));
    }

    @Override public void onRuntimeUnavailable() {
        Modules.PROCURE.viewer(() -> null, Map.of());
    }

    private static ItemStack pointed(IJeiRuntime jei) {
        if (jei.getIngredientListOverlay().hasKeyboardFocus()) return null;
        return jei.getRecipesGui().getIngredientUnderMouse(VanillaTypes.ITEM_STACK)
                .or(() -> jei.getIngredientListOverlay().getIngredientUnderMouse().flatMap(ITypedIngredient::getItemStack))
                .or(() -> Optional.ofNullable(jei.getBookmarkOverlay().getItemStackUnderMouse())).orElse(null);
    }

    /** Which machines stand beside each kind of recipe. Without this only the machines the planner knows by itself count. */
    private static Map<String, Set<String>> machines(IJeiRuntime jei) {
        Map<String, Set<String>> out = new HashMap<>();
        try {
            jei.getRecipeManager().createRecipeCategoryLookup().get().forEach(c -> {
                Set<String> all = new HashSet<>();
                jei.getRecipeManager().createRecipeCatalystLookup(c.getRecipeType()).getItemStack().forEach(s -> all.add(Recipes.id(s)));
                out.put(c.getRecipeType().getUid().toString(), Set.copyOf(all));
            });
        } catch (RuntimeException | LinkageError e) {
            Kyrox.LOG.error("JEI does not tell its machines", e);
        }
        return Map.copyOf(out);
    }
}
