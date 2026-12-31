package com.sxwxbxr.kyrox;

import java.util.List;
import mekanism.common.inventory.container.slot.ContainerSlotType;
import mekanism.common.inventory.container.slot.InventoryContainerSlot;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.neoforged.fml.ModList;

/** The slots of an open machine of Mekanism. A power slot takes redstone too, so asking what fits is not enough. */
public final class Machines {
    private static boolean usable = true;

    private Machines() {}

    public static List<Slot> inputs(AbstractContainerMenu m) {
        return slots(m, true);
    }

    public static List<Slot> outputs(AbstractContainerMenu m) {
        return slots(m, false);
    }

    private static List<Slot> slots(AbstractContainerMenu m, boolean in) {
        if (!usable || !ModList.get().isLoaded("mekanism")) return List.of();
        try {
            return Link.slots(m, in);
        } catch (LinkageError e) {
            usable = false;
            Kyrox.LOG.error("This version of Mekanism does not fit", e);
            return List.of();
        }
    }

    /** Own class, so that nothing of Mekanism is loaded when the mod is missing. */
    private static final class Link {
        static List<Slot> slots(AbstractContainerMenu m, boolean in) {
            return m.slots.stream().filter(s -> s instanceof InventoryContainerSlot i && i.getSlotType() == (in ? ContainerSlotType.INPUT : ContainerSlotType.OUTPUT)).toList();
        }
    }
}
