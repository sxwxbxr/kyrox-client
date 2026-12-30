package com.sxwxbxr.kyrox.core;

import java.util.Map;
import java.util.TreeMap;

/** A chosen tool as text: its item and its enchantments, so that it is found again in any slot. */
public final class ToolChoice {
    private ToolChoice() {}

    public static String of(String item, Map<String, Integer> enchantments) {
        StringBuilder out = new StringBuilder(item);
        new TreeMap<>(enchantments).forEach((id, level) -> out.append(' ').append(id).append('=').append(level));
        return out.toString();
    }

    public static String item(String choice) {
        return choice.split(" ")[0];
    }

    /** @return 2 for exactly this tool, 1 for a replacement of the same item, 0 for anything else */
    public static int fits(String choice, String carried) {
        if (choice.isEmpty() || !item(choice).equals(item(carried))) return 0;
        return choice.equals(carried) ? 2 : 1;
    }
}
