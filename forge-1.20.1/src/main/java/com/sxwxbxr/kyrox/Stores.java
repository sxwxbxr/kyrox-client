package com.sxwxbxr.kyrox;

import appeng.api.stacks.AEItemKey;
import appeng.client.Hotkeys;
import appeng.core.sync.network.NetworkHandler;
import appeng.core.sync.packets.HotkeyPacket;
import appeng.helpers.InventoryAction;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.MEStorageMenu;
import com.refinedmods.refinedstorage.RS;
import com.refinedmods.refinedstorage.api.network.grid.handler.IItemGridHandler;
import com.refinedmods.refinedstorage.container.GridContainerMenu;
import com.refinedmods.refinedstorage.network.grid.GridItemPullMessage;
import com.refinedmods.refinedstorage.screen.KeyInputListener;
import com.refinedmods.refinedstorage.screen.grid.GridScreen;
import com.refinedmods.refinedstorage.screen.grid.stack.ItemGridStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import net.p3pp3rf1y.sophisticatedbackpacks.common.gui.BackpackContainer;
import net.p3pp3rf1y.sophisticatedbackpacks.network.BackpackOpenMessage;
import net.p3pp3rf1y.sophisticatedbackpacks.network.SBPPacketHandler;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider;

/** Backpack and wireless storage carried by the player. Uses the window each mod opens for its own key, so the server needs nothing. */
public enum Stores {
    BACKPACK("Rucksack", "sophisticatedbackpacks", "(.*_)?backpack") {
        @Override void request(LocalPlayer p) {
            Backpack.open();
        }

        @Override boolean shows(AbstractContainerMenu m) {
            return Backpack.shows(m);
        }

        @Override Map<String, Integer> list(AbstractContainerMenu m) {
            return Backpack.list(m);
        }

        @Override void move(LocalPlayer p, AbstractContainerMenu m, String item, int n) {
            Backpack.move(p, m, item, n);
        }
    },
    REFINED("Refined Storage", "refinedstorage", "(creative_)?(wireless|portable)(_crafting)?_grid") {
        @Override void request(LocalPlayer p) {
            Refined.open(p, this::device);
        }

        @Override boolean shows(AbstractContainerMenu m) {
            return Refined.shows(m);
        }

        @Override Map<String, Integer> list(AbstractContainerMenu m) {
            return Refined.list(m);
        }

        @Override void move(LocalPlayer p, AbstractContainerMenu m, String item, int n) {
            Refined.move(item, n);
        }
    },
    APPLIED("AE2", "ae2", "wireless_.*terminal") {
        @Override void request(LocalPlayer p) {
            Applied.open();
        }

        @Override boolean shows(AbstractContainerMenu m) {
            return Applied.shows(m);
        }

        @Override Map<String, Integer> list(AbstractContainerMenu m) {
            return Applied.list(m);
        }

        @Override void move(LocalPlayer p, AbstractContainerMenu m, String item, int n) {
            Applied.move(m, item, n);
        }
    };

    public final String label;
    private final String mod, items;
    /** Set when the installed version does not fit. */
    private boolean unusable;

    Stores(String label, String mod, String items) {
        this.label = label;
        this.mod = mod;
        this.items = items;
    }

    /** Asked late: the modules are built before the list of mods is complete. */
    private boolean loaded() {
        return !unusable && ModList.get().isLoaded(mod);
    }

    abstract void request(LocalPlayer p);

    abstract boolean shows(AbstractContainerMenu m);

    abstract Map<String, Integer> list(AbstractContainerMenu m);

    abstract void move(LocalPlayer p, AbstractContainerMenu m, String item, int n);

    public boolean device(ItemStack s) {
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(s.getItem());
        // Addons such as ae2wtlib or Quartz Arsenal start with the same name.
        return id.getNamespace().startsWith(mod) && id.getPath().matches(items);
    }

    /** The player has a device for it in the inventory or a Curios slot. */
    public boolean carried(LocalPlayer p) {
        return loaded() && (has(p, this::device) || CuriosLink.wears(p, this::device));
    }

    private static boolean has(LocalPlayer p, Predicate<ItemStack> what) {
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) if (what.test(p.getInventory().getItem(i))) return true;
        return false;
    }

    /** Asks the server for the window. */
    public void open(LocalPlayer p) {
        guard(() -> request(p));
    }

    /** Number of backpacks that can be opened without putting them down. */
    public static int backpacks(LocalPlayer p) {
        int[] out = {0};
        BACKPACK.guard(() -> out[0] = Backpack.all(p).size());
        return out[0];
    }

    public static void openBackpack(LocalPlayer p, int number) {
        BACKPACK.guard(() -> {
            var all = Backpack.all(p);
            if (number < all.size()) SBPPacketHandler.INSTANCE.sendToServer(all.get(number));
        });
    }

    public boolean isOpen(LocalPlayer p) {
        boolean[] out = {false};
        guard(() -> out[0] = shows(p.containerMenu));
        return out[0];
    }

    /** Plain items without own data. */
    public Map<String, Integer> read(LocalPlayer p) {
        Map<String, Integer> out = new HashMap<>();
        guard(() -> out.putAll(list(p.containerMenu)));
        return out;
    }

    /** May end up in the inventory or at the cursor. */
    public void take(LocalPlayer p, String item, int n) {
        guard(() -> move(p, p.containerMenu, item, n));
    }

    /** A version of the mod that does not fit only costs this way. */
    private void guard(Runnable what) {
        if (loaded()) try {
            what.run();
        } catch (LinkageError e) {
            unusable = true;
            Kyrox.LOG.error("This version of {} does not fit", mod, e);
            Modules.message(label + ": diese Version wird nicht unterstützt");
        }
    }

    private static int count(long n) {
        return (int) Math.min(n, 1_000_000);
    }

    // Own classes, so that nothing of a missing mod is loaded.

    private static final class Backpack {
        static void open() {
            SBPPacketHandler.INSTANCE.sendToServer(new BackpackOpenMessage());
        }

        static List<BackpackOpenMessage> all(LocalPlayer p) {
            List<BackpackOpenMessage> out = new ArrayList<>();
            PlayerInventoryProvider.get().runOnBackpacks(p, (stack, handler, identifier, slot) -> {
                out.add(new BackpackOpenMessage(slot, identifier, handler));
                return false;
            });
            return out;
        }

        static boolean shows(AbstractContainerMenu m) {
            return m instanceof BackpackContainer;
        }

        static Map<String, Integer> list(AbstractContainerMenu m) {
            Map<String, Integer> out = new HashMap<>();
            for (Slot s : slots(m)) if (Recipes.plain(s.getItem())) out.merge(Recipes.id(s.getItem()), s.getItem().getCount(), Integer::sum);
            return out;
        }

        private static List<Slot> slots(AbstractContainerMenu m) {
            List<Slot> out = new ArrayList<>();
            for (int i = 0; i < m.slots.size(); i++) if (((BackpackContainer) m).isStorageInventorySlot(i) && m.slots.get(i).hasItem()) out.add(m.slots.get(i));
            return out;
        }

        static void move(LocalPlayer p, AbstractContainerMenu m, String item, int n) {
            for (Slot from : slots(m)) {
                Slot to = m.slots.stream().filter(s -> s.container == p.getInventory() && s.getContainerSlot() < 36 && !s.hasItem()).findFirst().orElse(null);
                if (n <= 0 || to == null) return;
                if (!Recipes.id(from.getItem()).equals(item) || !Recipes.plain(from.getItem())) continue;
                click(p, m, from.index, 0);
                int part = Math.min(n, m.getCarried().getCount());
                if (part == m.getCarried().getCount()) click(p, m, to.index, 0);
                else for (int i = 0; i < part; i++) click(p, m, to.index, 1);
                if (!m.getCarried().isEmpty()) click(p, m, from.index, 0);
                n -= part;
            }
        }

        private static void click(LocalPlayer p, AbstractContainerMenu m, int slot, int button) {
            Minecraft.getInstance().gameMode.handleInventoryMouseClick(m.containerId, slot, button, ClickType.PICKUP, p);
        }
    }

    private static final class Refined {
        static void open(LocalPlayer p, Predicate<ItemStack> device) {
            // What the key of the mod does: looks in the inventory and in Curios.
            KeyInputListener.findAndOpen(BuiltInRegistries.ITEM.stream().filter(i -> device.test(i.getDefaultInstance())).toArray(Item[]::new));
        }

        /** The content is only kept by the screen. */
        static boolean shows(AbstractContainerMenu m) {
            return m instanceof GridContainerMenu && Minecraft.getInstance().screen instanceof GridScreen;
        }

        private static List<ItemGridStack> stacks() {
            List<ItemGridStack> out = new ArrayList<>();
            if (Minecraft.getInstance().screen instanceof GridScreen g) for (var s : g.getView().getAllStacks())
                if (s instanceof ItemGridStack i && i.getQuantity() > 0 && Recipes.plain(i.getStack())) out.add(i);
            return out;
        }

        static Map<String, Integer> list(AbstractContainerMenu m) {
            Map<String, Integer> out = new HashMap<>();
            for (ItemGridStack s : stacks()) out.merge(Recipes.id(s.getStack()), s.getQuantity(), Integer::sum);
            return out;
        }

        static void move(String item, int n) {
            for (ItemGridStack s : stacks()) if (Recipes.id(s.getStack()).equals(item)) {
                for (int i = 0; i < n; i++) RS.NETWORK_HANDLER.sendToServer(new GridItemPullMessage(s.getId(), IItemGridHandler.EXTRACT_SINGLE));
                return;
            }
        }
    }

    private static final class Applied {
        static void open() {
            var key = Hotkeys.getHotkeyMapping("wireless_terminal");
            if (key != null) NetworkHandler.instance().sendToServer(new HotkeyPacket(key));
        }

        static boolean shows(AbstractContainerMenu m) {
            return m instanceof MEStorageMenu s && s.getClientRepo() != null;
        }

        private static boolean plain(AEItemKey k) {
            return Recipes.plain(k.toStack());
        }

        static Map<String, Integer> list(AbstractContainerMenu m) {
            Map<String, Integer> out = new HashMap<>();
            for (GridInventoryEntry e : ((MEStorageMenu) m).getClientRepo().getAllEntries())
                if (e.getWhat() instanceof AEItemKey k && plain(k) && e.getStoredAmount() > 0) out.merge(BuiltInRegistries.ITEM.getKey(k.getItem()).toString(), count(e.getStoredAmount()), Integer::sum);
            return out;
        }

        static void move(AbstractContainerMenu m, String item, int n) {
            for (GridInventoryEntry e : ((MEStorageMenu) m).getClientRepo().getAllEntries())
                if (e.getWhat() instanceof AEItemKey k && plain(k) && BuiltInRegistries.ITEM.getKey(k.getItem()).toString().equals(item)) {
                    for (int i = 0; i < n; i++) ((MEStorageMenu) m).handleInteraction(e.getSerial(), InventoryAction.PICKUP_SINGLE);
                    return;
                }
        }
    }
}
