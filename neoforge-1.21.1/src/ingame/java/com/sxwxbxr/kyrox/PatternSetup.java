package com.sxwxbxr.kyrox;

import com.refinedmods.refinedstorage.common.autocrafting.CraftingPatternState;
import com.refinedmods.refinedstorage.common.autocrafting.PatternState;
import com.refinedmods.refinedstorage.common.autocrafting.autocrafter.AutocrafterBlockEntity;
import com.refinedmods.refinedstorage.common.autocrafting.patterngrid.PatternType;
import com.refinedmods.refinedstorage.common.content.DataComponents;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;

/** Own class, so that nothing of Refined Storage is loaded when the mod is missing. */
final class PatternSetup {
    /** Teaches an autocrafter to make planks. */
    static void planks(ServerLevel level, BlockPos at) throws ReflectiveOperationException {
        ItemStack pattern = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("refinedstorage:pattern")));
        pattern.set(DataComponents.INSTANCE.getPatternState(), new PatternState(UUID.randomUUID(), PatternType.CRAFTING));
        pattern.set(DataComponents.INSTANCE.getCraftingPatternState(), new CraftingPatternState(false, CraftingInput.ofPositioned(1, 1, List.of(new ItemStack(Items.OAK_LOG)))));
        var patterns = AutocrafterBlockEntity.class.getDeclaredMethod("getPatternContainer");
        patterns.setAccessible(true);
        ((Container) patterns.invoke(level.getBlockEntity(at))).setItem(0, pattern);
    }
}
