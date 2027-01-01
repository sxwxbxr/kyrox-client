package com.sxwxbxr.kyrox;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;

/** One owner at a time for hotbar, hands and look, so that modules do not work against each other. */
public final class Hands {
    public static final int OFFHAND = Inventory.SLOT_OFFHAND;

    private static long now, until;
    private static Object owner;
    private static boolean using;
    private static long useEnds;
    private static int oldSelected, swappedWith;

    private Hands() {}

    static void tick(LocalPlayer p) {
        now++;
        if (!using) return;
        if (p == null || !p.isUsingItem() || now >= useEnds) stopUsing(p);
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
    public static void take(Object who, LocalPlayer p) {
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
    public static boolean inventoryFree(LocalPlayer p) {
        return p.containerMenu == p.inventoryMenu && p.inventoryMenu.getCarried().isEmpty();
    }

    /** No window the player is working in: the pause menu opens by itself as soon as another program is in front, and mining goes on below it. */
    public static boolean screenFree() {
        Minecraft mc = Minecraft.getInstance();
        return mc.screen == null || mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen || mc.screen instanceof com.sxwxbxr.kyrox.MenuScreen && !mc.isWindowActive();
    }

    /** Takes the inventory slot (0 to 35) into the main hand. */
    public static boolean select(LocalPlayer p, int slot) {
        Inventory inv = p.getInventory();
        if (slot < 9) {
            inv.selected = slot;
            return true;
        }
        if (!inventoryFree(p)) return false;
        // Never swaps a weapon or tool into the backpack, where nothing would look for it again.
        for (int i = 8; i >= 0 && inv.getSelected().isDamageableItem(); i--) if (!inv.getItem(i).isDamageableItem()) inv.selected = i;
        click(p, slot, inv.selected, ClickType.SWAP);
        return true;
    }

    /** @param slot inventory index 0 to 35 */
    public static void click(LocalPlayer p, int slot, int button, ClickType input) {
        Minecraft.getInstance().gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, slot < 9 ? slot + 36 : slot, button, input, p);
    }

    /** Uses an item until it is finished, released or the time is over; the old slot comes back by itself. */
    public static boolean use(Object who, LocalPlayer p, int slot, int maxTicks) {
        if (using || p.isUsingItem() || !claim(who)) return false;
        Minecraft mc = Minecraft.getInstance();
        oldSelected = p.getInventory().selected;
        swappedWith = -1;
        if (slot != OFFHAND) {
            if (!select(p, slot)) return false;
            if (slot >= 9) swappedWith = slot;
        }
        InteractionHand hand = slot == OFFHAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        var result = mc.gameMode.useItem(p, hand);
        using = true;
        useEnds = now + maxTicks;
        // The key keeps the use going; it is pressed only now, so it cannot open the block in front.
        if (p.isUsingItem()) mc.options.keyUse.setDown(true);
        else stopUsing(p);
        return result.consumesAction();
    }

    public static void release(Object who, LocalPlayer p) {
        if (using(who)) stopUsing(p);
    }

    private static void stopUsing(LocalPlayer p) {
        using = false;
        Minecraft mc = Minecraft.getInstance();
        mc.options.keyUse.setDown(false);
        if (p == null) return;
        if (p.isUsingItem()) mc.gameMode.releaseUsingItem(p);
        if (swappedWith >= 0 && inventoryFree(p)) click(p, swappedWith, p.getInventory().selected, ClickType.SWAP);
        p.getInventory().selected = oldSelected;
    }

    public static void attack(LocalPlayer p, LivingEntity target) {
        Modules.CRITICALS.before(p, target);
        Modules.MESSAGE.hit(target);
        Minecraft.getInstance().gameMode.attack(p, target);
        p.swing(InteractionHand.MAIN_HAND);
    }

    public static boolean isShield(ItemStack s) {
        return s.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHIELD_BLOCK);
    }
}
