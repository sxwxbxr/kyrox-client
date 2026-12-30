package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Hands;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Recipes;
import com.sxwxbxr.kyrox.Use;
import com.sxwxbxr.kyrox.Weapons;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.SortPlan;
import com.sxwxbxr.kyrox.core.ToolChoice;
import com.sxwxbxr.kyrox.core.TotemPlan;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.block.BlockCrops;
import net.minecraft.block.BlockFarmland;
import net.minecraft.block.BlockNetherWart;
import net.minecraft.block.BlockSoulSand;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.init.Blocks;
import net.minecraft.init.Enchantments;
import net.minecraft.inventory.ClickType;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.play.client.CPacketHeldItemChange;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumHand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.RayTraceResult;
import net.minecraft.util.math.Vec3d;
import net.minecraftforge.common.IPlantable;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.ReflectionHelper;
import net.minecraftforge.oredict.OreDictionary;

public final class Items {
    private Items() {}

    private static String id(ItemStack s) {
        return String.valueOf(s.getItem().getRegistryName());
    }

    /** 1.12 has no second hand slot for a totem besides the offhand, and vanilla only checks the hands. */
    public static final class AutoTotem extends Module {
        /** Keeps a shield in the offhand above this health. */
        private static final float SHIELD_ABOVE = 10;
        private int wait;

        public AutoTotem() {
            super(Category.KAMPF, "autototem", "AutoTotem");
        }

        static boolean totem(ItemStack s) {
            return s.getItem() == net.minecraft.init.Items.TOTEM_OF_UNDYING;
        }

        @Override protected void tick(EntityPlayerSP p) {
            if (wait-- > 0) return;
            int spare = Use.find(p, s -> totem(s) ? 1 : 0);
            ItemStack off = p.getHeldItemOffhand();
            boolean keepShield = Hands.isShield(off) && p.getHealth() > SHIELD_ABOVE;
            if (TotemPlan.next(false, false, totem(off) || keepShield, spare >= 0) != TotemPlan.Step.OFFHAND || !Hands.inventoryFree(p)) return;
            Hands.toOffhand(p, spare);
            wait = 5;
        }
    }

    public static final class AutoEat extends Module {
        private final Setting.Num below = num("ab", "Essen ab so vielen Hungerpunkten", 14, 1, 19, 1);

        public AutoEat() {
            super(Category.ALLTAG, "autoeat", "AutoEat");
        }

        @Override protected void tick(EntityPlayerSP p) {
            int food = p.getFoodStats().getFoodLevel();
            // Hurt players only regenerate at 18 and above.
            if (food <= below.value || food < 18 && p.getHealth() < p.getMaxHealth() * 0.9) Use.start(this, p, Use.food(p));
        }

        @Override protected void onDisable(EntityPlayerSP p) {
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

        public static String describe(ItemStack s) {
            Map<String, Integer> out = new HashMap<>();
            EnchantmentHelper.getEnchantments(s).forEach((e, level) -> out.put(String.valueOf(e.getRegistryName()), level));
            return ToolChoice.of(id(s), out);
        }

        private String choice(IBlockState state) {
            Block b = state.getBlock();
            ItemStack item = new ItemStack(b, 1, b.damageDropped(state));
            if (!item.isEmpty()) for (int id : OreDictionary.getOreIDs(item)) if (OreDictionary.getOreName(id).startsWith("ore")) return ore.value;
            // Lit while somebody looks at it, and without an item.
            if (b == Blocks.LIT_REDSTONE_ORE) return ore.value;
            String tool = b.getHarvestTool(state);
            Material m = state.getMaterial();
            if ("axe".equals(tool) || tool == null && m == Material.WOOD) return wood.value;
            if ("shovel".equals(tool)) return earth.value;
            if (b == Blocks.STONE || b == Blocks.COBBLESTONE || b == Blocks.NETHERRACK) return stone.value;
            // Whatever else is being looked for: ores of mods without a list entry, obsidian.
            if (Modules.MINE.wants(String.valueOf(b.getRegistryName()))) return ore.value;
            return "pickaxe".equals(tool) || m == Material.ROCK ? stone.value : "";
        }

        private static boolean harvests(ItemStack s, IBlockState state) {
            return state.getMaterial().isToolNotRequired() || s.canHarvestBlock(state);
        }

        /** @return inventory slot 0 to 35 of the chosen tool, or the automatic choice when it is missing, nearly broken or too weak */
        private int wanted(EntityPlayerSP p, IBlockState state) {
            String choice = choice(state);
            int best = -1, top = 0;
            if (!choice.isEmpty()) for (int i = 0; i < 36; i++) {
                ItemStack s = p.inventory.getStackInSlot(i);
                if (s.isEmpty() || left(s) <= RESERVE || !harvests(s, state)) continue;
                int fits = ToolChoice.fits(choice, describe(s));
                if (fits > top) {
                    top = fits;
                    best = i;
                }
            }
            return best >= 0 ? best : best(p, state, BaritoneLink.digging() ? RESERVE : 1);
        }

        /** Called before the first hit at a block. */
        public void before(EntityPlayerSP p, BlockPos pos) {
            if (p.isCreative() || Modules.fighting() || !active() && !(assigned() && BaritoneLink.digging())) return;
            IBlockState state = p.world.getBlockState(pos);
            int slot = state.getMaterial() == Material.AIR ? p.inventory.currentItem : wanted(p, state);
            if (slot == p.inventory.currentItem || !Hands.claim(this) || !Hands.select(p, slot)) return;
            // Vanilla tells the server only with the next hit, and soft blocks are gone by then.
            p.connection.sendPacket(new CPacketHeldItemChange(p.inventory.currentItem));
        }

        /** @return hotbar slot that breaks this block fastest, the current one on a tie */
        public static int best(EntityPlayerSP p, IBlockState state) {
            return best(p, state, 1);
        }

        private static int best(EntityPlayerSP p, IBlockState state, int reserve) {
            int best = p.inventory.currentItem;
            double top = speed(p, p.inventory.getStackInSlot(best), state, reserve);
            for (int i = 0; i < 9; i++) {
                double v = speed(p, p.inventory.getStackInSlot(i), state, reserve);
                if (v > top) {
                    top = v;
                    best = i;
                }
            }
            return best;
        }

        private static int left(ItemStack s) {
            return s.isItemStackDamageable() ? s.getMaxDamage() - s.getItemDamage() : Integer.MAX_VALUE;
        }

        private static double speed(EntityPlayerSP p, ItemStack s, IBlockState state, int reserve) {
            if (left(s) <= reserve) return 0;
            double v = s.getDestroySpeed(state);
            int efficiency = Weapons.level(s, Enchantments.EFFICIENCY);
            if (v > 1 && efficiency > 0) v += efficiency * efficiency + 1;
            // Without drops breaking also takes 100 instead of 30 parts.
            return !harvests(s, state) ? v * 0.3 : v;
        }
    }

    /** Only the 27 slots between hotbar and armour; hotbar, armour, offhand and Baubles stay as they are. */
    public static final class Sort extends Module {
        public Sort() {
            super(Category.ALLTAG, "sortieren", "Inventar sortieren", true);
        }

        @Override protected void run(EntityPlayerSP p) {
            if (!Hands.inventoryFree(p)) return;
            for (int i = 9; i < 36; i++) for (int j = i + 1; j < 36; j++) {
                ItemStack a = p.inventory.getStackInSlot(i), b = p.inventory.getStackInSlot(j);
                if (a.isEmpty() || a.getCount() >= a.getMaxStackSize() || !same(a, b)) continue;
                click(p, j);
                click(p, i);
                if (!p.inventory.getItemStack().isEmpty()) click(p, j);
            }
            List<ItemStack> slots = new ArrayList<>();
            for (int i = 9; i < 36; i++) slots.add(p.inventory.getStackInSlot(i).isEmpty() ? null : p.inventory.getStackInSlot(i).copy());
            Comparator<ItemStack> order = Comparator.<ItemStack, String>comparing(Items::id).thenComparing(ItemStack::getMetadata)
                    .thenComparing(s -> s.getDisplayName()).thenComparing(s -> String.valueOf(s.getTagCompound())).thenComparing(s -> -s.getCount());
            for (int[] swap : SortPlan.swaps(slots, order)) {
                click(p, swap[0] + 9);
                click(p, swap[1] + 9);
                click(p, swap[0] + 9);
            }
        }

        private static void click(EntityPlayerSP p, int slot) {
            Hands.click(p, slot, 0, ClickType.PICKUP);
        }
    }

    private static boolean same(ItemStack a, ItemStack b) {
        return ItemStack.areItemsEqual(a, b) && ItemStack.areItemStackTagsEqual(a, b);
    }

    public static final class Trash extends Module {
        /** An id may carry ":meta"; here stone 1, 3, 5 are granite, diorite and andesite. */
        private final Setting.Ids list = ids("liste", "Was Müll ist", false, "minecraft:cobblestone", "minecraft:dirt", "minecraft:gravel",
                "minecraft:netherrack", "minecraft:stone:1", "minecraft:stone:3", "minecraft:stone:5");

        public Trash() {
            super(Category.ALLTAG, "muell", "Müll wegwerfen", true);
        }

        @Override protected void run(EntityPlayerSP p) {
            if (!Hands.inventoryFree(p)) return;
            int thrown = 0, keep = Modules.SHELTER.largest(p);
            for (int i = 0; i < 36; i++) {
                ItemStack s = p.inventory.getStackInSlot(i);
                // Named, enchanted or filled items are never trash.
                if (i == keep || s.isEmpty() || s.hasTagCompound() || !list.value.contains(id(s)) && !list.value.contains(id(s) + ":" + s.getMetadata())
                        || Recipes.count(p, Recipes.id(s)) - s.getCount() < Modules.RESTOCK.needed(s)) continue;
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

        @Override protected void onEnable(EntityPlayerSP p) {
            remember(p);
        }

        private void remember(EntityPlayerSP p) {
            for (int i = 0; i < 9; i++) last[i] = p.inventory.getStackInSlot(i).copy();
        }

        @Override protected void tick(EntityPlayerSP p) {
            // With a window open the player is moving items on purpose.
            if (MC.currentScreen == null && Hands.inventoryFree(p) && !Hands.using()) for (int i = 0; i < 9; i++) {
                ItemStack was = last[i], now = p.inventory.getStackInSlot(i);
                if (was == null || was.isEmpty()) continue;
                boolean ranOut = now.isEmpty() && was.getCount() <= 1;
                boolean low = !now.isEmpty() && now.getMaxStackSize() > 1 && now.getCount() <= Math.min(below.value, now.getMaxStackSize() / 2);
                if (!ranOut && !low) continue;
                boolean tool = was.isItemStackDamageable();
                int from = -1;
                for (int j = 9; j < 36 && from < 0; j++) {
                    ItemStack s = p.inventory.getStackInSlot(j);
                    if (tool ? s.getItem() == was.getItem() : same(s, was)) from = j;
                }
                if (from < 0) continue;
                if (ranOut) {
                    Hands.click(p, from, i, ClickType.SWAP);
                } else {
                    Hands.click(p, from, 0, ClickType.PICKUP);
                    Hands.click(p, i, 0, ClickType.PICKUP);
                    if (!p.inventory.getItemStack().isEmpty()) Hands.click(p, from, 0, ClickType.PICKUP);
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

        @Override protected void tick(EntityPlayerSP p) {
            if (p.ticksExisted % 2 != 0 || Hands.using()) return;
            BlockPos at = new BlockPos(p), plant = null;
            double reach = MC.playerController.getBlockReachDistance();
            for (BlockPos pos : BlockPos.getAllInBox(at.add(-RADIUS, -2, -RADIUS), at.add(RADIUS, 2, RADIUS))) {
                if (p.getPositionEyes(1).distanceTo(new Vec3d(pos).add(0.5, 0.5, 0.5)) > reach) continue;
                IBlockState s = p.world.getBlockState(pos);
                boolean ripe = s.getBlock() instanceof BlockCrops ? ((BlockCrops) s.getBlock()).isMaxAge(s)
                        : s.getBlock() instanceof BlockNetherWart && s.getValue(BlockNetherWart.AGE) == 3;
                if (ripe) {
                    if (!Hands.claim(this)) return;
                    MC.playerController.clickBlock(pos, EnumFacing.UP);
                    p.swingArm(EnumHand.MAIN_HAND);
                    return;
                }
                if (plant == null && p.world.isAirBlock(pos) && seed(p, pos) >= 0) plant = pos;
            }
            if (plant == null || !Hands.claim(this)) return;
            if (!Hands.select(p, seed(p, plant))) return;
            BlockPos soil = plant.down();
            MC.playerController.processRightClickBlock(p, MC.world, soil, EnumFacing.UP, new Vec3d(soil).add(0.5, 0.95, 0.5), EnumHand.MAIN_HAND);
        }

        private static int seed(EntityPlayerSP p, BlockPos pos) {
            net.minecraft.block.Block soil = p.world.getBlockState(pos.down()).getBlock();
            if (!(soil instanceof BlockFarmland || soil instanceof BlockSoulSand)) return -1;
            return Use.find(p, s -> {
                if (!(s.getItem() instanceof IPlantable)) return 0;
                net.minecraft.block.Block crop = ((IPlantable) s.getItem()).getPlant(p.world, pos).getBlock();
                return (soil instanceof BlockFarmland ? crop instanceof BlockCrops : crop instanceof BlockNetherWart) ? 1 : 0;
            });
        }
    }

    /** The server accepts a block from 70 % progress on, so 1.4 times the speed is the honest maximum. */
    public static final class FastBreak extends Module {
        private final Field hitDelay = ReflectionHelper.findField(PlayerControllerMP.class, "blockHitDelay", "field_78781_i");

        public FastBreak() {
            super(Category.ALLTAG, "fastbreak", "FastBreak");
            MinecraftForge.EVENT_BUS.register(this);
        }

        @SubscribeEvent
        public void speed(PlayerEvent.BreakSpeed e) {
            if (active() && e.getEntityPlayer() == MC.player) e.setNewSpeed(e.getNewSpeed() * 1.4f);
        }

        @Override protected void tick(EntityPlayerSP p) {
            try {
                hitDelay.setInt(MC.playerController, 0);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    public static final class FastPlace extends Module {
        private final Field delay = ReflectionHelper.findField(Minecraft.class, "rightClickDelayTimer", "field_71467_ac");

        public FastPlace() {
            super(Category.ALLTAG, "fastplace", "FastPlace");
        }

        @Override protected void tick(EntityPlayerSP p) {
            if (!(p.getHeldItemMainhand().getItem() instanceof ItemBlock)) return;
            try {
                delay.setInt(MC, 0);
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
