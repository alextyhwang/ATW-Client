package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;

/** Menu sounds: our own, under the master volume. */
public final class Sounds {
    private Sounds() {}

    static void play(String name) {
        if (Theme.sounds()) Mc.play(name);
    }

    /** Whether Minecraft's button click gives way to ours. */
    public static boolean ours() { return Theme.sounds(); }
}
