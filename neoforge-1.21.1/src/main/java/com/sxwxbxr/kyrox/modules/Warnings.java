package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Alarm;
import com.sxwxbxr.kyrox.core.Setting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/** Tells in time that the tool in the hand breaks soon and that nothing more fits into the inventory. */
public final class Warnings extends Module {
    private final Setting.Bool tool = bool("werkzeug", "Werkzeug fast kaputt", true);
    private final Setting.Num left = num("nutzungen", "Warnen ab übrigen Nutzungen", 30, 5, 200, 5);
    private final Setting.Bool full = bool("voll", "Inventar voll", true);

    private final Alarm alarm = new Alarm();
    /** What was in each hand. */
    private final String[] held = {"", ""};

    public Warnings() {
        super(Category.ALLTAG, "warnungen", "Warnungen");
    }

    @Override protected void tick(LocalPlayer p) {
        long now = System.currentTimeMillis();
        for (InteractionHand hand : InteractionHand.values()) if (tool.value && breaks(p.getItemInHand(hand), hand.ordinal(), now)) return;
        if (full.value && alarm.due("voll", p.getInventory().getFreeSlot() < 0, now)) Modules.message("Inventar voll");
    }

    /** @return whether it has warned */
    private boolean breaks(ItemStack s, int hand, long now) {
        String what = hand + s.getDescriptionId();
        // Taken into the hand again it counts anew.
        if (!what.equals(held[hand])) alarm.due(held[hand], false, now);
        held[hand] = what;
        int uses = s.getMaxDamage() - s.getDamageValue();
        // A quarter at most, or a tool of gold would be reported from the start.
        if (!alarm.due(what, s.isDamageableItem() && uses <= Math.min(left.asInt(), s.getMaxDamage() / 4), now)) return false;
        Modules.message(s.getHoverName().getString() + ": noch " + uses + (uses == 1 ? " Nutzung" : " Nutzungen"));
        return true;
    }
}
