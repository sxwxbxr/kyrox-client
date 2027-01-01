package com.sxwxbxr.kyrox;

import appeng.api.stacks.AEItemKey;
import appeng.core.network.serverbound.HotkeyPacket;
import appeng.helpers.InventoryAction;
import appeng.menu.me.common.GridInventoryEntry;
import appeng.menu.me.common.MEStorageMenu;
import com.refinedmods.refinedstorage.api.network.node.grid.GridExtractMode;
import com.refinedmods.refinedstorage.common.api.RefinedStorageApi;
import com.refinedmods.refinedstorage.common.grid.AbstractCraftingGridContainerMenu;
import com.refinedmods.refinedstorage.common.grid.AbstractGridContainerMenu;
import com.refinedmods.refinedstorage.common.support.packet.c2s.C2SPackets;
import com.refinedmods.refinedstorage.common.support.packet.s2c.AutocraftingResponsePacket;
import com.refinedmods.refinedstorage.common.support.resource.ItemResource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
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
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import net.p3pp3rf1y.sophisticatedbackpacks.common.gui.BackpackContainer;
import net.p3pp3rf1y.sophisticatedbackpacks.network.BackpackOpenPayload;
import net.p3pp3rf1y.sophisticatedbackpacks.network.RequestBackpackInventoryContentsPayload;
import net.p3pp3rf1y.sophisticatedbackpacks.util.PlayerInventoryProvider;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.network.ItemStackReference;

/** Backpack and wireless storage carried by the player. Uses the window each mod opens for its own key, so the server needs nothing. */
public enum Stores {
    BACKPACK("Backpack", "sophisticatedbackpacks", "(.*_)?backpack") {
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
            if (number < all.size()) PacketDistributor.sendToServer(all.get(number));
        });
    }

    /** Filled places of the open backpack. */
    public static List<Slot> packed(AbstractContainerMenu m) {
        List<Slot> out = new ArrayList<>();
        BACKPACK.guard(() -> out.addAll(Backpack.slots(m)));
        return out;
    }

    /** Asks for what the worn backpacks hold, like their tooltip does. @return the ones that will answer, and null for one that never does */
    public static Set<String> ask(LocalPlayer p) {
        Set<String> out = new HashSet<>();
        BACKPACK.guard(() -> Backpack.ask(p, out));
        return out;
    }

    /** Plain items the open storage network has a pattern for. */
    public static Map<String, Integer> patterns(LocalPlayer p) {
        Map<String, Integer> out = new HashMap<>();
        REFINED.guard(() -> Refined.patterns(p.containerMenu, out));
        return out;
    }

    /** The nine places and the result of an open Crafting Grid, empty for every other window. */
    public static List<Slot> crafting(AbstractContainerMenu m) {
        List<Slot> out = new ArrayList<>();
        REFINED.guard(() -> out.addAll(Refined.crafting(m)));
        return out;
    }

    /** Empties its nine places. @param bag into the inventory instead of the network */
    public static void sweep(boolean bag) {
        REFINED.guard(() -> C2SPackets.sendCraftingGridClear(bag));
    }

    private static final Map<UUID, String> ASKED = new ConcurrentHashMap<>();
    private static final Map<String, Boolean> BEGUN = new ConcurrentHashMap<>();

    /** Asks the open storage network to make some; nothing comes when it lacks the material. */
    public static void order(String item, int n) {
        UUID id = UUID.randomUUID();
        BEGUN.remove(item);
        ASKED.put(id, item);
        REFINED.guard(() -> C2SPackets.sendAutocraftingRequest(id, new ItemResource(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item))), n, false));
    }

    /** @return whether the network makes the last order of it, null while it has not answered */
    public static Boolean begun(String item) {
        return BEGUN.get(item);
    }

    /** Network thread. */
    public static void heard(Object payload) {
        if (!ASKED.isEmpty()) REFINED.guard(() -> Refined.heard(payload));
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
            Modules.message(label + ": this version is not supported");
        }
    }

    /** Up to n out of one slot into an empty one. @return how many */
    public static int part(LocalPlayer p, AbstractContainerMenu m, Slot from, Slot to, int n) {
        click(p, m, from.index, 0);
        int part = Math.min(n, m.getCarried().getCount());
        if (part == m.getCarried().getCount()) click(p, m, to.index, 0);
        else for (int i = 0; i < part; i++) click(p, m, to.index, 1);
        if (!m.getCarried().isEmpty()) click(p, m, from.index, 0);
        return part;
    }

    private static void click(LocalPlayer p, AbstractContainerMenu m, int slot, int button) {
        Minecraft.getInstance().gameMode.handleInventoryMouseClick(m.containerId, slot, button, ClickType.PICKUP, p);
    }

    private static int count(long n) {
        return (int) Math.min(n, 1_000_000);
    }

    // Own classes, so that nothing of a missing mod is loaded.

    private static final class Backpack {
        static void open() {
            PacketDistributor.sendToServer(new BackpackOpenPayload());
        }

        static List<BackpackOpenPayload> all(LocalPlayer p) {
            List<BackpackOpenPayload> out = new ArrayList<>();
            PlayerInventoryProvider.get().runOnBackpacks(p, (stack, handler, identifier, slot) -> {
                out.add(new BackpackOpenPayload(slot, identifier, handler));
                return false;
            });
            return out;
        }

        static void ask(LocalPlayer p, Set<String> out) {
            PlayerInventoryProvider.get().runOnBackpacks(p, (stack, handler, identifier, slot) -> {
                var id = stack.get(ModCoreDataComponents.STORAGE_UUID);
                if (stack.has(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT) || !MixinCheck.works("BackpackMixin")) out.add(null);
                else if (id != null && out.add(id.toString()))
                    PacketDistributor.sendToServer(new RequestBackpackInventoryContentsPayload(id, new ItemStackReference(ItemStackReference.EQUIPMENT_HANDLER, slot, handler, identifier)));
                return false;
            });
        }

        static boolean shows(AbstractContainerMenu m) {
            return m instanceof BackpackContainer;
        }

        static Map<String, Integer> list(AbstractContainerMenu m) {
            Map<String, Integer> out = new HashMap<>();
            for (Slot s : slots(m)) if (s.getItem().getComponentsPatch().isEmpty()) out.merge(Recipes.id(s.getItem()), s.getItem().getCount(), Integer::sum);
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
                if (!Recipes.id(from.getItem()).equals(item) || !from.getItem().getComponentsPatch().isEmpty()) continue;
                n -= part(p, m, from, to, n);
            }
        }
    }

    private static final class Refined {
        static void open(LocalPlayer p, Predicate<ItemStack> device) {
            RefinedStorageApi.INSTANCE.useSlotReferencedItem(p, BuiltInRegistries.ITEM.stream().filter(i -> device.test(i.getDefaultInstance())).toArray(Item[]::new));
        }

        static boolean shows(AbstractContainerMenu m) {
            return m instanceof AbstractGridContainerMenu;
        }

        static Map<String, Integer> list(AbstractContainerMenu m) {
            Map<String, Integer> out = new HashMap<>();
            for (var r : ((AbstractGridContainerMenu) m).getRepository().copyBackingList().copyState())
                if (r.resource() instanceof ItemResource i && i.components().isEmpty()) out.merge(BuiltInRegistries.ITEM.getKey(i.item()).toString(), count(r.amount()), Integer::sum);
            return out;
        }

        static void heard(Object payload) {
            if (!(payload instanceof AutocraftingResponsePacket answer)) return;
            String item = ASKED.remove(answer.id());
            if (item != null) BEGUN.put(item, answer.success());
        }

        static List<Slot> crafting(AbstractContainerMenu m) {
            if (!(m instanceof AbstractCraftingGridContainerMenu g)) return List.of();
            List<Slot> out = new ArrayList<>(g.getCraftingMatrixSlots());
            out.add(m.slots.get(out.getLast().index + 1));
            return out;
        }

        static void patterns(AbstractContainerMenu m, Map<String, Integer> out) {
            var all = ((AbstractGridContainerMenu) m).getRepository();
            for (Item i : BuiltInRegistries.ITEM) if (all.isSticky(new ItemResource(i))) out.put(BuiltInRegistries.ITEM.getKey(i).toString(), 1);
        }

        static void move(String item, int n) {
            ItemResource what = new ItemResource(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)));
            int stack = what.item().getDefaultMaxStackSize();
            for (int i = 0; i < n / stack; i++) C2SPackets.sendGridExtract(what, GridExtractMode.ENTIRE_RESOURCE, false);
            for (int i = 0; i < n % stack; i++) C2SPackets.sendGridExtract(what, GridExtractMode.SINGLE_RESOURCE, false);
        }
    }

    private static final class Applied {
        static void open() {
            PacketDistributor.sendToServer(new HotkeyPacket("wireless_terminal"));
        }

        static boolean shows(AbstractContainerMenu m) {
            return m instanceof MEStorageMenu s && s.getClientRepo() != null;
        }

        static Map<String, Integer> list(AbstractContainerMenu m) {
            Map<String, Integer> out = new HashMap<>();
            for (GridInventoryEntry e : ((MEStorageMenu) m).getClientRepo().getAllEntries())
                if (e.getWhat() instanceof AEItemKey k && !k.hasComponents() && e.getStoredAmount() > 0) out.merge(BuiltInRegistries.ITEM.getKey(k.getItem()).toString(), count(e.getStoredAmount()), Integer::sum);
            return out;
        }

        static void move(AbstractContainerMenu m, String item, int n) {
            for (GridInventoryEntry e : ((MEStorageMenu) m).getClientRepo().getAllEntries())
                if (e.getWhat() instanceof AEItemKey k && !k.hasComponents() && BuiltInRegistries.ITEM.getKey(k.getItem()).toString().equals(item)) {
                    for (int i = 0; i < n; i++) ((MEStorageMenu) m).handleInteraction(e.getSerial(), InventoryAction.PICKUP_SINGLE);
                    return;
                }
        }
    }
}
