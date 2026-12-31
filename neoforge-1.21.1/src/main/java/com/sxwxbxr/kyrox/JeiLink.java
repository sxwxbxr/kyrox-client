package com.sxwxbxr.kyrox;

import java.util.HashSet;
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
        Modules.PROCURE.viewer(() -> pointed(jei), kind -> machines(jei, kind));
    }

    @Override public void onRuntimeUnavailable() {
        Modules.PROCURE.viewer(() -> null, kind -> Set.of());
    }

    private static ItemStack pointed(IJeiRuntime jei) {
        if (jei.getIngredientListOverlay().hasKeyboardFocus()) return null;
        return jei.getRecipesGui().getIngredientUnderMouse(VanillaTypes.ITEM_STACK)
                .or(() -> jei.getIngredientListOverlay().getIngredientUnderMouse().flatMap(ITypedIngredient::getItemStack))
                .or(() -> Optional.ofNullable(jei.getBookmarkOverlay().getItemStackUnderMouse())).orElse(null);
    }

    private static Set<String> machines(IJeiRuntime jei, String kind) {
        Set<String> out = new HashSet<>();
        jei.getRecipeManager().getRecipeType(ResourceLocation.parse(kind)).ifPresent(t -> jei.getRecipeManager().createRecipeCatalystLookup(t).getItemStack().forEach(s -> out.add(Recipes.id(s))));
        return out;
    }
}
