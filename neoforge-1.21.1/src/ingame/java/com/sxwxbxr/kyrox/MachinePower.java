package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Order;
import java.util.List;
import java.util.Map;
import java.util.function.BiPredicate;
import mekanism.api.chemical.ChemicalStack;
import mekanism.common.inventory.slot.OutputInventorySlot;
import mekanism.common.registries.MekanismChemicals;
import mekanism.common.tile.base.TileEntityMekanism;
import mekanism.common.tile.machine.TileEntityMetallurgicInfuser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

/** Own class, so that nothing of Mekanism is loaded when the mod is missing. */
final class MachinePower {
    static void fill(ServerLevel level, BlockPos at) {
        if (level.getBlockEntity(at) instanceof TileEntityMekanism m) m.getEnergyContainers(null).forEach(c -> c.setEnergy(c.getMaxEnergy()));
    }

    static long energy(ServerLevel level, BlockPos at) {
        return level.getBlockEntity(at) instanceof TileEntityMekanism m ? m.getEnergyContainers(null).stream().mapToLong(c -> c.getEnergy()).sum() : -1;
    }

    /** As fast as a machine of this mod gets, without running dry between two charges. */
    static void speed(ServerLevel level, BlockPos at) {
        if (!(level.getBlockEntity(at) instanceof TileEntityMekanism m)) return;
        m.getComponent().addUpgrades(mekanism.api.Upgrade.SPEED, 8);
        m.getComponent().addUpgrades(mekanism.api.Upgrade.ENERGY, 8);
    }

    /** Something of another one in the output, as pipes would put it. */
    static void put(ServerLevel level, BlockPos at, ItemStack s) {
        if (level.getBlockEntity(at) instanceof TileEntityMekanism m) m.getInventorySlots(null).stream().filter(o -> o instanceof OutputInventorySlot).findFirst().orElseThrow().setStack(s);
    }

    /** An infuser full of redstone takes no more for now. */
    static void infuse(ServerLevel level, BlockPos at) {
        if (level.getBlockEntity(at) instanceof TileEntityMetallurgicInfuser m) m.infusionTank.setStack(new ChemicalStack(MekanismChemicals.REDSTONE, m.infusionTank.getCapacity()));
    }

    static boolean full(ServerLevel level, BlockPos at) {
        return level.getBlockEntity(at) instanceof TileEntityMetallurgicInfuser m && m.infusionTank.getStored() == m.infusionTank.getCapacity() && m.infusionTank.getStack().is(MekanismChemicals.REDSTONE);
    }

    /** Redstone in both forms. */
    static int count(ServerLevel level, BlockPos at) {
        return level.getBlockEntity(at) instanceof TileEntityMekanism m ? m.getInventorySlots(null).stream().map(o -> o.getStack())
                .filter(s -> Recipes.id(s).equals("minecraft:redstone") || Recipes.id(s).equals("mekanism:enriched_redstone")).mapToInt(ItemStack::getCount).sum() : -1;
    }

    /** Lets the chamber enrich dirt, which it does not take. */
    static void refused() {
        try {
            Class<?> c = Modules.PROCURE.getClass();
            var phase = c.getDeclaredField("phase");
            phase.setAccessible(true);
            for (Object o : phase.getType().getEnumConstants()) if (o.toString().equals("MACHINE")) phase.set(Modules.PROCURE, o);
            var go = Modules.HOME.getClass().getDeclaredMethod("operate", LocalPlayer.class, List.class, BiPredicate.class);
            go.setAccessible(true);
            BiPredicate<String, String> chamber = (kind, block) -> block.equals("mekanism:enrichment_chamber");
            go.invoke(Modules.HOME, Minecraft.getInstance().player, List.of(new Order.Step("mekanism:enriched_redstone", 4, "mekanism:enriching", Map.of("minecraft:dirt", 4L), 4)), chamber);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
