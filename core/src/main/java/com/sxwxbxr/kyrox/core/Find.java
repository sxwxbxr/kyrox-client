package com.sxwxbxr.kyrox.core;

import java.util.Locale;

/** The search of the menu. */
public final class Find {
    private Find() {}

    /** Every word occurs somewhere, in any order; ae, oe, ue and ss stand for ä, ö, ü and ß as well. */
    public static boolean matches(String query, String text) {
        String in = plain(text);
        for (String word : plain(query).trim().split("\\s+")) if (!in.contains(word)) return false;
        return true;
    }

    private static String plain(String s) {
        return s.toLowerCase(Locale.GERMAN).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
    }
}
