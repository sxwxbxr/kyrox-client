package com.sxwxbxr.kyrox;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.inventory.ClickType;
import net.minecraft.item.ItemShield;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumActionResult;
import net.minecraft.util.EnumHand;

/** One owner at a time for hotbar, hands and look, so that modules do not work against each other. */
public final class Hands {
    /** Index of the offhand in the player inventory, as in {@code InventoryPlayer.getStackInSlot}. */
    public static final int OFFHAND = 40;

    private static long now, until;
    private static Object owner;
    private static boolean using;
    private static long useEnds;
    private static int oldSelected, swappedWith;

    private Hands() {}

    static void tick(EntityPlayerSP p) {
        now++;
        if (!using) return;
        if (p == null || !p.isHandActive() || now >= useEnds) stopUsing(p);
        else until = now + 1;
    }

    /** Holds for this and the next tick; ask again every tick. */
    public static boolean claim(Object who) {
        if (owner != null && owner != who && until >= now) return false;
        owner = who;
        until = now + 1;
        return true;
    }

    /** An emergency: ends whatever another one does with the hands. */
    public static void take(Object who, EntityPlayerSP p) {
        if (using && owner != who) stopUsing(p);
        owner = who;
        until = now + 1;
    }

    public static boolean using(Object who) {
        return using && owner == who;
    }

    /** An item is being eaten, drunk, drawn or blocked with by a module. */
    public static boolean using() {
        return using;
    }

    /** Main inventory clicks only work while no other container is open. */
    public static boolean inventoryFree(EntityPlayerSP p) {
        return p.openContainer == p.inventoryContainer && p.inventory.getItemStack().isEmpty();
    }

    /** Takes the inventory slot (0 to 35) into the main hand. */
    public static boolean select(EntityPlayerSP p, int slot) {
        if (slot < 9) {
            p.inventory.currentItem = slot;
            return true;
        }
        if (!inventoryFree(p)) return false;
        // Never swaps a weapon or tool into the backpack, where nothing would look for it again.
        for (int i = 8; i >= 0 && p.inventory.getCurrentItem().isItemStackDamageable(); i--) if (!p.inventory.getStackInSlot(i).isItemStackDamageable()) p.inventory.currentItem = i;
        click(p, slot, p.inventory.currentItem, ClickType.SWAP);
        return true;
    }

    /** @param slot inventory index 0 to 35, or {@link #OFFHAND} */
    public static void click(EntityPlayerSP p, int slot, int button, ClickType type) {
        int window = slot == OFFHAND ? 45 : slot < 9 ? slot + 36 : slot;
        Minecraft.getMinecraft().playerController.windowClick(p.inventoryContainer.windowId, window, button, type, p);
    }

    /** 1.12 has no swap key for the offhand, so the stack is carried over. */
    public static void toOffhand(EntityPlayerSP p, int slot) {
        click(p, slot, 0, ClickType.PICKUP);
        click(p, OFFHAND, 0, ClickType.PICKUP);
        if (!p.inventory.getItemStack().isEmpty()) click(p, slot, 0, ClickType.PICKUP);
    }

    /** Uses an item until it is finished, released or the time is over; the old slot comes back by itself. */
    public static boolean use(Object who, EntityPlayerSP p, int slot, int maxTicks) {
        if (using || p.isHandActive() || !claim(who)) return false;
        Minecraft mc = Minecraft.getMinecraft();
        oldSelected = p.inventory.currentItem;
        swappedWith = -1;
        if (slot != OFFHAND) {
            if (!select(p, slot)) return false;
            if (slot >= 9) swappedWith = slot;
        }
        EnumHand hand = slot == OFFHAND ? EnumHand.OFF_HAND : EnumHand.MAIN_HAND;
        EnumActionResult result = mc.playerController.processRightClick(p, mc.world, hand);
        using = true;
        useEnds = now + maxTicks;
        // The key keeps the use going; it is pressed only now, so it cannot open the block in front.
        if (p.isHandActive()) KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), true);
        else stopUsing(p);
        return result == EnumActionResult.SUCCESS;
    }

    public static void release(Object who, EntityPlayerSP p) {
        if (using(who)) stopUsing(p);
    }

    private static void stopUsing(EntityPlayerSP p) {
        using = false;
        Minecraft mc = Minecraft.getMinecraft();
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindUseItem.getKeyCode(), false);
        if (p == null) return;
        if (p.isHandActive()) mc.playerController.onStoppedUsingItem(p);
        if (swappedWith >= 0 && inventoryFree(p)) click(p, swappedWith, p.inventory.currentItem, ClickType.SWAP);
        p.inventory.currentItem = oldSelected;
    }

    public static void attack(EntityPlayerSP p, EntityLivingBase target) {
        Modules.CRITICALS.before(p, target);
        Minecraft.getMinecraft().playerController.attackEntity(p, target);
        p.swingArm(EnumHand.MAIN_HAND);
    }

    public static boolean isShield(ItemStack s) {
        return s.getItem() instanceof ItemShield || s.getItem().isShield(s, null);
    }
}
