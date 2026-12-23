package com.atw.levelhead;

/** The one thing the shared stats code (weave-mods/atw-levelhead) needs from the 1.8.9 mod's main class. */
public final class ATWLevelHead {
    private ATWLevelHead() {}

    public static boolean isHypixelNpcName(String name) {
        return name != null && com.atw.modern.feature.Names.npc(name);
    }

    public static void log(String message) {
        com.atw.modern.Atw.log("Level Head: " + message);
    }
}
