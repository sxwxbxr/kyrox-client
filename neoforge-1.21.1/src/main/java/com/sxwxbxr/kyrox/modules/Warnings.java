package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.CuriosLink;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Alarm;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.ItemStack;

/** Tells in time that the tool in the hand or something worn breaks soon and that nothing more fits into the inventory. */
public final class Warnings extends Module {
    private final Setting.Bool tool = bool("werkzeug", "Werkzeug fast kaputt", true);
    private final Setting.Bool armour = bool("ruestung", "Rüstung und Elytra fast kaputt", true);
    private final Setting.Num left = num("nutzungen", "Warnen ab übrigen Nutzungen", 30, 5, 200, 5);
    private final Setting.Bool full = bool("voll", "Inventar voll", true);

    private final Alarm alarm = new Alarm();
    /** What was in each hand and worn, the Elytra in a Curios slot last. */
    private final String[] held = new String[EquipmentSlot.values().length + 1];

    public Warnings() {
        super(Category.ALLTAG, "warnungen", "Warnungen");
    }

    @Override protected void tick(LocalPlayer p) {
        long now = System.currentTimeMillis();
        // One notice for all, a second one would hide the first.
        List<String> found = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values())
            if ((slot.getType() == EquipmentSlot.Type.HAND ? tool : armour).value) breaks(p.getItemBySlot(slot), slot.ordinal(), now, found);
        if (armour.value) breaks(CuriosLink.worn(p, s -> s.getItem() instanceof ElytraItem), held.length - 1, now, found);
        if (full.value && alarm.due("voll", p.getInventory().getFreeSlot() < 0, now)) found.add("Inventar voll");
        if (!found.isEmpty()) Modules.message(String.join(", ", found));
    }

    private void breaks(ItemStack s, int slot, long now, List<String> found) {
        String what = slot + s.getDescriptionId();
        // Taken into the hand or put on again it counts anew.
        if (!what.equals(held[slot])) alarm.due(held[slot], false, now);
        held[slot] = what;
        int uses = s.getMaxDamage() - s.getDamageValue();
        // A quarter at most, or a tool of gold would be reported from the start.
        if (!alarm.due(what, s.isDamageableItem() && uses <= Math.min(left.asInt(), s.getMaxDamage() / 4), now)) return;
        // The last one of an Elytra does not fly any more.
        if (s.getItem() instanceof ElytraItem) uses--;
        found.add(s.getHoverName().getString() + ": noch " + uses + (uses == 1 ? " Nutzung" : " Nutzungen"));
    }
}
