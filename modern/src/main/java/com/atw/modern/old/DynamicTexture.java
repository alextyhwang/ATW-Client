package com.atw.modern.old;

import com.atw.modern.game.FirstFrames;
import com.atw.modern.game.Mc;
import com.atw.modern.game.Pixels;
import java.awt.image.BufferedImage;

public final class DynamicTexture {
    private static int made;
    private final String name = "ui/" + made++;
    private final Object id;
    private final int number;
    private Pixels pixels;
    private BufferedImage waiting;

    public DynamicTexture(BufferedImage image) {
        if (FirstFrames.painting()) {
            // The game makes textures on its own thread only. Painting in memory needs none.
            id = Mc.id("atw", name);
            waiting = image;
            Textures.LATER.put(id, this);
        } else {
            pixels = Pixels.of(name, image);
            id = pixels.id;
        }
        number = Textures.add(id, image);
    }

    /** On the game's thread, when it is really drawn for the first time. */
    void make() {
        pixels = Pixels.of(name, waiting);
        waiting = null;
    }

    public int getGlTextureId() {
        return number;
    }

    public void deleteGlTexture() {
        Textures.forget(number);
        if (pixels != null) pixels.drop();
        else Textures.LATER.remove(id);
    }
}
