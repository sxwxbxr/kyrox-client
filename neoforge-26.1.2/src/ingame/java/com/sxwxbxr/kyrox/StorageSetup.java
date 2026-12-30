package com.sxwxbxr.kyrox;

import appeng.api.config.Actionable;
import appeng.api.networking.GridHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.blockentity.storage.DriveBlockEntity;
import com.refinedmods.refinedstorage.api.core.Action;
import com.refinedmods.refinedstorage.api.network.storage.StorageNetworkComponent;
import com.refinedmods.refinedstorage.api.storage.Actor;
import com.refinedmods.refinedstorage.common.api.support.network.AbstractNetworkNodeContainerBlockEntity;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Fills a small storage network of each mod. All of it runs on the server. */
final class StorageSetup {
    private StorageSetup() {}

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
    }

    static final class Refined {
        private static StorageNetworkComponent storage(ServerLevel level, BlockPos at) {
            for (var c : ((AbstractNetworkNodeContainerBlockEntity<?>) level.getBlockEntity(at)).getContainerProvider().getContainers())
                return c.getNode().getNetwork().getComponent(StorageNetworkComponent.class);
            throw new IllegalStateException("no network");
        }

        static long put(ServerLevel level, BlockPos at, String id, long n) {
            return storage(level, at).insert(new ItemResource(item(id)), n, Action.EXECUTE, Actor.EMPTY);
        }

        static long amount(ServerLevel level, BlockPos at, String id) {
            return storage(level, at).get(new ItemResource(item(id)));
        }
    }

    static final class Applied {
        static void cell(ServerLevel level, BlockPos drive) {
            ((DriveBlockEntity) level.getBlockEntity(drive)).getInternalInventory().setItemDirect(0, new ItemStack(item("ae2:item_storage_cell_1k")));
        }

        private static appeng.api.storage.MEStorage storage(ServerLevel level, BlockPos drive) {
            for (Direction d : Direction.values()) {
                var node = GridHelper.getExposedNode(level, drive, d);
                if (node != null) return node.getGrid().getStorageService().getInventory();
            }
            throw new IllegalStateException("no grid");
        }

        /** Why nothing can be stored, if so. */
        static String state(ServerLevel level, BlockPos drive) {
            var at = (DriveBlockEntity) level.getBlockEntity(drive);
            var node = at.getMainNode();
            return "ready " + node.isReady() + ", powered " + node.isPowered() + ", online " + node.isOnline() + ", nodes " + (node.getGrid() == null ? 0 : node.getGrid().size())
                    + ", cell " + at.getInternalInventory().getStackInSlot(0) + " " + at.getCellStatus(0);
        }

        static long put(ServerLevel level, BlockPos drive, String id, long n) {
            return storage(level, drive).insert(AEItemKey.of(item(id)), n, Actionable.MODULATE, IActionSource.empty());
        }

        static long amount(ServerLevel level, BlockPos drive, String id) {
            return storage(level, drive).getAvailableStacks().get(AEItemKey.of(item(id)));
        }
    }
}
