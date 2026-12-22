package com.atw.rebrand;

/** The 1.8.9 mod's main class, as far as the shared menu pages need it. */
public final class ATWRebrand {
    private ATWRebrand() {}

    public static void log(String line) {
        com.atw.modern.Atw.log(line);
    }
}
