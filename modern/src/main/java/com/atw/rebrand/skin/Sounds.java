package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;

/** ATW menu actions follow the interface sounds setting. */
public final class Sounds {
    private Sounds() {}

    static void play(String name) {
        if (Theme.sounds()) Mc.play(name);
    }
}
