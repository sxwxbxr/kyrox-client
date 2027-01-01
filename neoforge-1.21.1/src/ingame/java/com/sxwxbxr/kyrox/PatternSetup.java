package com.sxwxbxr.kyrox;

import com.refinedmods.refinedstorage.api.resource.ResourceAmount;
import com.refinedmods.refinedstorage.common.autocrafting.CraftingPatternState;
import com.refinedmods.refinedstorage.common.autocrafting.PatternState;
import com.refinedmods.refinedstorage.common.autocrafting.ProcessingPatternState;
import com.refinedmods.refinedstorage.common.autocrafting.autocrafter.AutocrafterBlockEntity;
import com.refinedmods.refinedstorage.common.autocrafting.patterngrid.PatternType;
import com.refinedmods.refinedstorage.common.content.DataComponents;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import java.util.List;
import java.util.Optional;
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
        put(level, at, pattern);
    }

    /** Teaches it to have a machine or nobody in front of it make one thing of another. */
    static void process(ServerLevel level, BlockPos at, String from, String to, int n) throws ReflectiveOperationException {
        ItemStack pattern = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("refinedstorage:pattern")));
        pattern.set(DataComponents.INSTANCE.getPatternState(), new PatternState(UUID.randomUUID(), PatternType.PROCESSING));
        pattern.set(DataComponents.INSTANCE.getProcessingPatternState(), new ProcessingPatternState(List.of(Optional.of(new ProcessingPatternState.ProcessingIngredient(amount(from, 1), List.of()))), List.of(Optional.of(amount(to, n)))));
        put(level, at, pattern);
    }

    private static ResourceAmount amount(String id, int n) {
        return new ResourceAmount(new ItemResource(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))), n);
    }

    private static void put(ServerLevel level, BlockPos at, ItemStack pattern) throws ReflectiveOperationException {
        var patterns = AutocrafterBlockEntity.class.getDeclaredMethod("getPatternContainer");
        patterns.setAccessible(true);
        ((Container) patterns.invoke(level.getBlockEntity(at))).setItem(0, pattern);
    }
}
