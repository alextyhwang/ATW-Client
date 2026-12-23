package com.atw.modern.old;

import com.atw.modern.game.Pixels;
import java.awt.image.BufferedImage;

public final class DynamicTexture {
    private static int made;
    private final Pixels pixels;
    private final int number;

    public DynamicTexture(BufferedImage image) {
        pixels = Pixels.of("ui/" + made++, image);
        number = Textures.add(pixels.id, image);
    }

    public int getGlTextureId() {
        return number;
    }

    public void deleteGlTexture() {
        Textures.forget(number);
        pixels.drop();
    }
}
