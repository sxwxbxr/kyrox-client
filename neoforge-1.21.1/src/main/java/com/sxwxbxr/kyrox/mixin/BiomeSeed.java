package com.sxwxbxr.kyrox.mixin;

import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The scrambled seed of the world, the same in all its dimensions. */
@Mixin(BiomeManager.class)
public interface BiomeSeed {
    @Accessor("biomeZoomSeed")
    long kyroxSeed();
}
