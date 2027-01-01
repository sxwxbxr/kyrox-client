package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.CuriosLink;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Use;
import com.sxwxbxr.kyrox.Weapons;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.SortPlan;
import com.sxwxbxr.kyrox.core.ToolChoice;
import com.sxwxbxr.kyrox.core.TotemPlan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SoulSandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

public final class Items {
    private Items() {}

    private static String id(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }

    public static final class AutoTotem extends Module {
        /** Keeps a shield in the offhand above this health. */
        private static final float SHIELD_ABOVE = 10;

        /** Accepted by a slot, but not put on by using it. */
        private final Set<Item> unwearable = new HashSet<>();
        private int wait;
        private Item trying;

        public AutoTotem() {
            super(Category.KAMPF, "autototem", "AutoTotem");
        }

        static boolean totem(ItemStack s) {
            return s.is(net.minecraft.world.item.Items.TOTEM_OF_UNDYING) || id(s).equals("avaritia:infinity_totem");
        }

        @Override protected void tick(LocalPlayer p) {
            if (wait-- > 0) return;
            boolean worn = CuriosLink.wears(p, AutoTotem::totem);
            if (trying != null) {
                if (!worn) unwearable.add(trying);
                trying = null;
            }
            int wearable = Use.find(p, s -> totem(s) && !unwearable.contains(s.getItem()) && CuriosLink.fits(p, s) ? 1 : 0);
            int spare = Use.find(p, s -> totem(s) ? 1 : 0);
            ItemStack off = p.getOffhandItem();
            boolean keepShield = Hands.isShield(off) && p.getHealth() > SHIELD_ABOVE;
            switch (TotemPlan.next(worn, wearable >= 0, totem(off) || keepShield, spare >= 0)) {
                case WEAR -> {
                    if (Hands.using() || !Hands.claim(this)) return;
                    // Judged by the slot afterwards: some totems fit, but cannot be put on by using them.
                    trying = p.getInventory().getItem(wearable).getItem();
                    Hands.use(this, p, wearable, 5);
                    wait = 10;
                }
                case OFFHAND -> {
                    if (!Hands.inventoryFree(p)) return;
                    Hands.click(p, spare, Inventory.SLOT_OFFHAND, ClickType.SWAP);
                    wait = 5;
                }
                case NOTHING -> {}
            }
        }
    }

    public static final class AutoEat extends Module {
        private final Setting.Num below = num("ab", "Essen ab so vielen Hungerpunkten", 14, 1, 19, 1);

        public AutoEat() {
            super(Category.ALLTAG, "autoeat", "AutoEat");
        }

        @Override protected void tick(LocalPlayer p) {
            int food = p.getFoodData().getFoodLevel();
            // Hurt players only regenerate at 18 and above.
            if (food <= below.value || food < 18 && p.getHealth() < p.getMaxHealth() * 0.9) Use.start(this, p, Use.food(p));
        }

        @Override protected void onDisable(LocalPlayer p) {
            Hands.release(this, p);
        }
    }

    public static final class AutoTool extends Module {
        /** A chosen tool with no more uses than this left stays unused, as with Baritone's own choice. */
        private static final int RESERVE = 10;

        private final Setting.Tool stone = tool("stein", "Stein und andere normale Blöcke"), ore = tool("erze", "Erze"),
                wood = tool("holz", "Holz"), earth = tool("erde", "Erde, Sand und Kies");

        public AutoTool() {
            super(Category.ALLTAG, "autotool", "AutoTool");
        }

        /** Then it also chooses for Baritone, even while switched off. */
        public boolean assigned() {
            return List.of(stone, ore, wood, earth).stream().anyMatch(t -> !t.value.isEmpty());
        }

        public static String describe(LocalPlayer p, ItemStack s) {
            Map<String, Integer> out = new HashMap<>();
            for (var e : EnchantmentHelper.getEnchantmentsForCrafting(s).entrySet()) out.put(e.getKey().getRegisteredName(), e.getIntValue());
            return ToolChoice.of(id(s), out);
        }

        private String choice(BlockState state) {
            if (state.is(Tags.Blocks.ORES)) return ore.value;
            if (state.is(BlockTags.MINEABLE_WITH_AXE)) return wood.value;
            if (state.is(BlockTags.MINEABLE_WITH_SHOVEL)) return earth.value;
            if (state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER) || state.is(Tags.Blocks.COBBLESTONES)) return stone.value;
            // Whatever else is being looked for: ores of mods without the tag, obsidian.
            if (Modules.MINE.wants(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString())) return ore.value;
            return state.is(BlockTags.MINEABLE_WITH_PICKAXE) ? stone.value : "";
        }

        /** @return inventory slot 0 to 35 of the chosen tool, or the automatic choice when it is missing, nearly broken or too weak */
        private int wanted(LocalPlayer p, BlockState state) {
            String choice = choice(state);
            int best = -1, top = 0;
            if (!choice.isEmpty()) for (int i = 0; i < 36; i++) {
                ItemStack s = p.getInventory().getItem(i);
                if (s.isEmpty() || left(s) <= RESERVE || state.requiresCorrectToolForDrops() && !s.isCorrectToolForDrops(state)) continue;
                int fits = ToolChoice.fits(choice, describe(p, s));
                if (fits > top) {
                    top = fits;
                    best = i;
                }
            }
            return best >= 0 ? best : best(p, state, BaritoneLink.digging() ? RESERVE : 1);
        }

        /** Called before the first hit at a block. */
        public void before(LocalPlayer p, BlockPos pos) {
            if (p.isCreative() || Modules.fighting() || !active() && !(assigned() && BaritoneLink.digging())) return;
            BlockState state = p.level().getBlockState(pos);
            int slot = state.isAir() ? p.getInventory().selected : wanted(p, state);
            if (slot == p.getInventory().selected || !Hands.claim(this) || !Hands.select(p, slot)) return;
            // Vanilla tells the server only with the next hit, and soft blocks are gone by then.
            p.connection.send(new ServerboundSetCarriedItemPacket(p.getInventory().selected));
        }

        /** @return hotbar slot that breaks this block fastest, the current one on a tie */
        public static int best(LocalPlayer p, BlockState state) {
            return best(p, state, 1);
        }

        private static int best(LocalPlayer p, BlockState state, int reserve) {
            int best = p.getInventory().selected;
            double top = speed(p, p.getInventory().getItem(best), state, reserve);
            for (int i = 0; i < 9; i++) {
                double v = speed(p, p.getInventory().getItem(i), state, reserve);
                if (v > top) {
                    top = v;
                    best = i;
                }
            }
            return best;
        }

        private static int left(ItemStack s) {
            return s.isDamageableItem() ? s.getMaxDamage() - s.getDamageValue() : Integer.MAX_VALUE;
        }

        private static double speed(LocalPlayer p, ItemStack s, BlockState state, int reserve) {
            if (left(s) <= reserve) return 0;
            double v = s.getDestroySpeed(state);
            int efficiency = Weapons.level(p, s, Enchantments.EFFICIENCY);
            if (v > 1 && efficiency > 0) v += efficiency * efficiency + 1;
            // Without drops breaking also takes 100 instead of 30 parts.
            return state.requiresCorrectToolForDrops() && !s.isCorrectToolForDrops(state) ? v * 0.3 : v;
        }
    }

    /** Only the 27 slots between hotbar and armour; hotbar, armour, offhand and Curios stay as they are. */
    public static final class Sort extends Module {
        public Sort() {
            super(Category.ALLTAG, "sortieren", "Inventar sortieren", true);
        }

        @Override protected void run(LocalPlayer p) {
            // While eating, the tool lies in the slot of the food and has to be found there again.
            if (!Hands.inventoryFree(p) || Hands.using()) return;
            for (int i = 9; i < 36; i++) for (int j = i + 1; j < 36; j++) {
                ItemStack a = p.getInventory().getItem(i), b = p.getInventory().getItem(j);
                if (a.isEmpty() || a.getCount() >= a.getMaxStackSize() || !ItemStack.isSameItemSameComponents(a, b)) continue;
                click(p, j);
                click(p, i);
                if (!p.inventoryMenu.getCarried().isEmpty()) click(p, j);
            }
            List<ItemStack> slots = new ArrayList<>();
            for (int i = 9; i < 36; i++) slots.add(p.getInventory().getItem(i).isEmpty() ? null : p.getInventory().getItem(i).copy());
            Comparator<ItemStack> order = Comparator.<ItemStack, String>comparing(Items::id).thenComparing(s -> s.getHoverName().getString())
                    .thenComparing(s -> s.getComponents().hashCode()).thenComparing(s -> -s.getCount());
            for (int[] swap : SortPlan.swaps(slots, order)) {
                click(p, swap[0] + 9);
                click(p, swap[1] + 9);
                click(p, swap[0] + 9);
            }
        }

        private static void click(LocalPlayer p, int slot) {
            Hands.click(p, slot, 0, ClickType.PICKUP);
        }
    }

    public static final class Trash extends Module {
        private final Setting.Ids list = ids("liste", "Was Müll ist", false, "minecraft:cobblestone", "minecraft:cobbled_deepslate",
                "minecraft:dirt", "minecraft:gravel", "minecraft:andesite", "minecraft:diorite", "minecraft:granite", "minecraft:tuff", "minecraft:netherrack");

        public Trash() {
            super(Category.ALLTAG, "muell", "Müll wegwerfen", true);
        }

        @Override protected void run(LocalPlayer p) {
            // While eating, the tool lies in the slot of the food and has to be found there again.
            if (!Hands.inventoryFree(p) || Hands.using()) return;
            int thrown = 0, keep = Modules.SHELTER.largest(p);
            for (int i = 0; i < 36; i++) {
                ItemStack s = p.getInventory().getItem(i);
                // Named, enchanted or filled items are never trash.
                if (i == keep || s.isEmpty() || !s.getComponentsPatch().isEmpty() || !list.value.contains(id(s))
                        || p.getInventory().countItem(s.getItem()) - s.getCount() < Modules.RESTOCK.needed(s)) continue;
                Hands.click(p, i, 1, ClickType.THROW);
                thrown++;
            }
            Modules.message(list.value.isEmpty() ? "Die Müll-Liste ist leer (Menü, Alltag)" : thrown + " Stapel weggeworfen");
        }
    }

    public static final class Refill extends Module {
        private final Setting.Num below = num("ab", "Auffüllen ab Anzahl", 8, 1, 32, 1);
        private final ItemStack[] last = new ItemStack[9];

        public Refill() {
            super(Category.ALLTAG, "nachfuellen", "Hotbar nachfüllen");
        }

        @Override protected void onEnable(LocalPlayer p) {
            remember(p);
        }

        private void remember(LocalPlayer p) {
            for (int i = 0; i < 9; i++) last[i] = p.getInventory().getItem(i).copy();
        }

        @Override protected void tick(LocalPlayer p) {
            // With a window open the player is moving items on purpose.
            if (MC.screen == null && Hands.inventoryFree(p) && !Hands.using()) for (int i = 0; i < 9; i++) {
                ItemStack was = last[i], now = p.getInventory().getItem(i);
                if (was == null || was.isEmpty()) continue;
                boolean ranOut = now.isEmpty() && was.getCount() <= 1;
                boolean low = !now.isEmpty() && now.getMaxStackSize() > 1 && now.getCount() <= Math.min(below.value, now.getMaxStackSize() / 2);
                if (!ranOut && !low) continue;
                boolean tool = was.isDamageableItem();
                int from = -1;
                for (int j = 9; j < 36 && from < 0; j++) {
                    ItemStack s = p.getInventory().getItem(j);
                    if (tool ? s.is(was.getItem()) : ItemStack.isSameItemSameComponents(s, was)) from = j;
                }
                if (from < 0) continue;
                if (ranOut) {
                    Hands.click(p, from, i, ClickType.SWAP);
                } else {
                    Hands.click(p, from, 0, ClickType.PICKUP);
                    Hands.click(p, i, 0, ClickType.PICKUP);
                    if (!p.inventoryMenu.getCarried().isEmpty()) Hands.click(p, from, 0, ClickType.PICKUP);
                }
                break;
            }
            remember(p);
        }
    }

    /** Breaks ripe crops around the player and plants again. */
    public static final class AutoFarm extends Module {
        private static final int RADIUS = 4;

        /** What was harvested and is not planted again yet. */
        private final Map<BlockPos, Item> grew = new HashMap<>();

        public AutoFarm() {
            super(Category.ALLTAG, "autofarm", "AutoFarm");
        }

        @Override protected void onEnable(LocalPlayer p) {
            grew.clear();
        }

        @Override protected void tick(LocalPlayer p) {
            if (p.tickCount % 2 != 0 || Hands.using()) return;
            BlockPos plant = null;
            for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-RADIUS, -2, -RADIUS), p.blockPosition().offset(RADIUS, 2, RADIUS))) {
                if (!p.canInteractWithBlock(pos, 0)) continue;
                BlockState s = p.level().getBlockState(pos);
                if (ripe(s)) {
                    if (!Hands.claim(this)) return;
                    // Some plants of mods have no seed that is known by the plant; there any seed will do.
                    if (s.getBlock().asItem() instanceof BlockItem b && b.getBlock() == s.getBlock()) grew.put(pos.immutable(), b);
                    else grew.remove(pos);
                    MC.gameMode.startDestroyBlock(pos.immutable(), Direction.UP);
                    p.swing(InteractionHand.MAIN_HAND);
                    return;
                }
                if (plant == null && s.isAir() && seed(p, pos, grew.get(pos)) >= 0) plant = pos.immutable();
            }
            if (plant == null || !Hands.claim(this)) return;
            int slot = seed(p, plant, grew.get(plant));
            if (!Hands.select(p, slot)) return;
            plant(p, plant);
            grew.remove(plant);
        }

        /** With the seed in the main hand. */
        static void plant(LocalPlayer p, BlockPos at) {
            BlockPos soil = at.below();
            MC.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(soil).add(0, 0.45, 0), Direction.UP, soil, false));
        }

        static boolean plant(BlockState s) {
            return s.getBlock() instanceof CropBlock || s.getBlock() instanceof NetherWartBlock;
        }

        static boolean ripe(BlockState s) {
            return s.getBlock() instanceof CropBlock c ? c.isMaxAge(s) : s.getBlock() instanceof NetherWartBlock && s.getValue(NetherWartBlock.AGE) == 3;
        }

        /** @param same the one from before, so that a field with several sorts stays as it was; null for any seed */
        static int seed(LocalPlayer p, BlockPos pos, Item same) {
            var soil = p.level().getBlockState(pos.below()).getBlock();
            if (soil instanceof FarmBlock) return Use.find(p, s -> s.getItem() instanceof BlockItem b && b.getBlock() instanceof CropBlock && (same == null || s.is(same)) ? 1 : 0);
            if (soil instanceof SoulSandBlock) return Use.find(p, s -> s.getItem() instanceof BlockItem b && b.getBlock() instanceof NetherWartBlock && (same == null || s.is(same)) ? 1 : 0);
            return -1;
        }
    }

    /** The server accepts a block from 70 % progress on, so 1.4 times the speed is the honest maximum. */
    public static final class FastBreak extends Module {
        public FastBreak() {
            super(Category.ALLTAG, "fastbreak", "FastBreak");
            NeoForge.EVENT_BUS.addListener(PlayerEvent.BreakSpeed.class, e -> {
                if (active() && e.getEntity() == MC.player) e.setNewSpeed(e.getNewSpeed() * 1.4f);
            });
        }

        @Override protected void tick(LocalPlayer p) {
            MC.gameMode.destroyDelay = 0;
        }
    }

    public static final class FastPlace extends Module {
        public FastPlace() {
            super(Category.ALLTAG, "fastplace", "FastPlace");
        }

        @Override protected void tick(LocalPlayer p) {
            if (p.getMainHandItem().getItem() instanceof BlockItem) MC.rightClickDelay = 0;
        }
    }
}
