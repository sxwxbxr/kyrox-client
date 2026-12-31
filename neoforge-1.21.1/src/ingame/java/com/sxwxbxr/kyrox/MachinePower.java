package com.sxwxbxr.kyrox;

import mekanism.common.tile.base.TileEntityMekanism;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Own class, so that nothing of Mekanism is loaded when the mod is missing. */
final class MachinePower {
    static void fill(ServerLevel level, BlockPos at) {
        if (level.getBlockEntity(at) instanceof TileEntityMekanism m) m.getEnergyContainers(null).forEach(c -> c.setEnergy(c.getMaxEnergy()));
    }
}
