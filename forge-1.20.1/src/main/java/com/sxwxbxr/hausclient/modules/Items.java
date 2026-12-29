package com.sxwxbxr.hausclient.modules;

import com.sxwxbxr.hausclient.CuriosLink;
import com.sxwxbxr.hausclient.Hands;
import com.sxwxbxr.hausclient.Module;
import com.sxwxbxr.hausclient.Modules;
import com.sxwxbxr.hausclient.Use;
import com.sxwxbxr.hausclient.Weapons;
import com.sxwxbxr.hausclient.core.Setting;
import com.sxwxbxr.hausclient.core.SortPlan;
import com.sxwxbxr.hausclient.core.TotemPlan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SoulSandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;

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
            if (food <= below.value || food < 18 && p.getHealth() < p.getMaxHealth() * 0.7) Use.start(this, p, Use.food(p));
        }

        @Override protected void onDisable(LocalPlayer p) {
            Hands.release(this, p);
        }
    }

    public static final class AutoTool extends Module {
        public AutoTool() {
            super(Category.ALLTAG, "autotool", "AutoTool");
        }

        /** @return hotbar slot that breaks this block fastest, the current one on a tie */
        public static int best(LocalPlayer p, BlockState state) {
            int best = p.getInventory().selected;
            double top = speed(p, p.getInventory().getItem(best), state);
            for (int i = 0; i < 9; i++) {
                double v = speed(p, p.getInventory().getItem(i), state);
                if (v > top) {
                    top = v;
                    best = i;
                }
            }
            return best;
        }

        private static double speed(LocalPlayer p, ItemStack s, BlockState state) {
            if (s.isDamageableItem() && s.getDamageValue() >= s.getMaxDamage() - 1) return 0;
            double v = s.getDestroySpeed(state);
            int efficiency = Weapons.level(s, Enchantments.BLOCK_EFFICIENCY);
            if (v > 1 && efficiency > 0) v += efficiency * efficiency + 1;
            // Without drops breaking also takes 100 instead of 30 parts.
            return state.requiresCorrectToolForDrops() && !s.isCorrectToolForDrops(state) ? v * 0.3 : v;
        }

        @Override protected void tick(LocalPlayer p) {
            if (MC.screen != null || p.isCreative() || !MC.options.keyAttack.isDown() || MC.hitResult == null || MC.hitResult.getType() != HitResult.Type.BLOCK) return;
            BlockState state = p.level().getBlockState(((BlockHitResult) MC.hitResult).getBlockPos());
            if (!state.isAir() && Hands.claim(this)) p.getInventory().selected = best(p, state);
        }
    }

    /** Only the 27 slots between hotbar and armour; hotbar, armour, offhand and Curios stay as they are. */
    public static final class Sort extends Module {
        public Sort() {
            super(Category.ALLTAG, "sortieren", "Inventar sortieren", true);
        }

        @Override protected void run(LocalPlayer p) {
            if (!Hands.inventoryFree(p)) return;
            for (int i = 9; i < 36; i++) for (int j = i + 1; j < 36; j++) {
                ItemStack a = p.getInventory().getItem(i), b = p.getInventory().getItem(j);
                if (a.isEmpty() || a.getCount() >= a.getMaxStackSize() || !ItemStack.isSameItemSameTags(a, b)) continue;
                click(p, j);
                click(p, i);
                if (!p.inventoryMenu.getCarried().isEmpty()) click(p, j);
            }
            List<ItemStack> slots = new ArrayList<>();
            for (int i = 9; i < 36; i++) slots.add(p.getInventory().getItem(i).isEmpty() ? null : p.getInventory().getItem(i).copy());
            Comparator<ItemStack> order = Comparator.<ItemStack, String>comparing(Items::id).thenComparing(s -> s.getHoverName().getString())
                    .thenComparing(s -> String.valueOf(s.getTag()).hashCode()).thenComparing(s -> -s.getCount());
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
            if (!Hands.inventoryFree(p)) return;
            int thrown = 0, keep = Modules.SHELTER.largest(p);
            for (int i = 0; i < 36; i++) {
                ItemStack s = p.getInventory().getItem(i);
                // Named, enchanted or filled items are never trash.
                if (i == keep || s.isEmpty() || marked(s) || !list.value.contains(id(s))) continue;
                Hands.click(p, i, 1, ClickType.THROW);
                thrown++;
            }
            Modules.message(list.value.isEmpty() ? "Die Müll-Liste ist leer (Menü, Alltag)" : thrown + " Stapel weggeworfen");
        }

        /** Carries data of its own. An unused tool only says that it has no damage, which counts as none. */
        private static boolean marked(ItemStack s) {
            var tag = s.getTag();
            return tag != null && !(tag.getAllKeys().equals(java.util.Set.of("Damage")) && s.getDamageValue() == 0);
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
                    if (tool ? s.is(was.getItem()) : ItemStack.isSameItemSameTags(s, was)) from = j;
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

        public AutoFarm() {
            super(Category.ALLTAG, "autofarm", "AutoFarm");
        }

        @Override protected void tick(LocalPlayer p) {
            if (p.tickCount % 2 != 0 || Hands.using()) return;
            BlockPos plant = null;
            for (BlockPos pos : BlockPos.betweenClosed(p.blockPosition().offset(-RADIUS, -2, -RADIUS), p.blockPosition().offset(RADIUS, 2, RADIUS))) {
                if (!p.canReach(pos, 0)) continue;
                BlockState s = p.level().getBlockState(pos);
                boolean ripe = s.getBlock() instanceof CropBlock c ? c.isMaxAge(s) : s.getBlock() instanceof NetherWartBlock && s.getValue(NetherWartBlock.AGE) == 3;
                if (ripe) {
                    if (!Hands.claim(this)) return;
                    MC.gameMode.startDestroyBlock(pos.immutable(), Direction.UP);
                    p.swing(InteractionHand.MAIN_HAND);
                    return;
                }
                if (plant == null && s.isAir() && seed(p, pos) >= 0) plant = pos.immutable();
            }
            if (plant == null || !Hands.claim(this)) return;
            int slot = seed(p, plant);
            if (!Hands.select(p, slot)) return;
            BlockPos soil = plant.below();
            MC.gameMode.useItemOn(p, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(soil).add(0, 0.45, 0), Direction.UP, soil, false));
        }

        private static int seed(LocalPlayer p, BlockPos pos) {
            var soil = p.level().getBlockState(pos.below()).getBlock();
            if (soil instanceof FarmBlock) return Use.find(p, s -> s.getItem() instanceof BlockItem b && b.getBlock() instanceof CropBlock ? 1 : 0);
            if (soil instanceof SoulSandBlock) return Use.find(p, s -> s.getItem() instanceof BlockItem b && b.getBlock() instanceof NetherWartBlock ? 1 : 0);
            return -1;
        }
    }

    /** The server accepts a block from 70 % progress on, so 1.4 times the speed is the honest maximum. */
    public static final class FastBreak extends Module {
        public FastBreak() {
            super(Category.ALLTAG, "fastbreak", "FastBreak");
            MinecraftForge.EVENT_BUS.addListener((PlayerEvent.BreakSpeed e) -> {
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
