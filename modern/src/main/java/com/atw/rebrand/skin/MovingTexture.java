package com.atw.rebrand.skin;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.Pixels;
import com.atw.modern.old.Textures;

/** A texture that is sent in parts, as 1.8.9 has one of the same name. */
final class MovingTexture {
    private final Pixels pixels;

    MovingTexture(String name, int width, int height) {
        pixels = new Pixels("ui/" + name, width, height);
        Canvas.smooth(pixels.id);
    }

    /** Whether it may be drawn larger than it is without steps. */
    static boolean smooth() { return Canvas.SMOOTH; }

    int id() { return Textures.game(pixels.id); }

    void part(int[] argb, int x, int y, int wide, int high) { pixels.part(argb, x, y, wide, high); }

    void drop() { pixels.drop(); }
}
