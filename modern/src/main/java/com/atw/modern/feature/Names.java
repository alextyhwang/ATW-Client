package com.atw.modern.feature;

import java.util.Locale;
import java.util.regex.Pattern;

public final class Names {
    private static final Pattern NPC = Pattern.compile("[a-z][0-9]{2}n[0-9]{6}");
    private static final int[] TEAM = {0xFF5555, 0x5555FF, 0x55FF55, 0xFFFF55, 0x55FFFF, 0xFFFFFF, 0xFF55FF, 0xAAAAAA};
    private static final int[] DARK = {0xAA0000, 0x0000AA, 0x00AA00, 0xFFAA00, 0x00AAAA, 0xFFFFFF, 0xAA00AA, 0x555555};
    private static final String[] NAMES = {"Red", "Blue", "Green", "Yellow", "Aqua", "White", "Pink", "Gray"};

    private Names() {}

    public static boolean npc(String name) {
        return name.length() == 10 && NPC.matcher(name).matches();
    }

    /** 1 to 8 for a Bed Wars team colour, 0 for none. */
    public static int team(int rgb) {
        for (int i = 0; i < TEAM.length; i++) if (rgb == TEAM[i] || rgb == DARK[i]) return i + 1;
        return 0;
    }

    public static String teamName(int team) {
        return team < 1 || team > 8 ? "Unknown" : NAMES[team - 1];
    }

    public static int teamRgb(int team) {
        return team < 1 || team > 8 ? 0xFFFFFF : TEAM[team - 1];
    }

    static boolean teamLine(String line) {
        for (String name : NAMES) if (line.contains(name.toUpperCase(Locale.ROOT) + ":")) return true;
        return false;
    }
}
