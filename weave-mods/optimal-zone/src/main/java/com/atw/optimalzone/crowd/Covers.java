package com.atw.optimalzone.crowd;

import com.atw.fast.crowd.Cover;

import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Of every small texture: where it is solid and where it shows nothing. Called where the game sends its points, before they are only on the graphics card. */
public final class Covers {
    /** Skins and armor are smaller, and nobody else asks. */
    private static final int LARGEST = 128 * 128;
    private static final Map<Integer, Cover> ALL = new ConcurrentHashMap<>();

    private Covers() {}

    /** For a texture that came another way. */
    static Cover of(int texture) { return ALL.get(texture); }
    static void gone(int texture) { ALL.remove(texture); }

    public static void sent(int texture, BufferedImage picture) {
        int width = picture.getWidth(), height = picture.getHeight();
        if (width * height > LARGEST) { ALL.remove(texture); GlBoxes.changed(texture); }
        else sent(texture, picture.getRGB(0, 0, width, height, null, 0, width), width, height);
    }

    public static void sent(int texture, int[] points, int width, int height) {
        GlBoxes.changed(texture);
        if (width * height > LARGEST || width * height > points.length) ALL.remove(texture);
        else ALL.put(texture, new Cover(points, width, height));
    }
}
