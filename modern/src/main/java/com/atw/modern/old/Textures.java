package com.atw.modern.old;

import com.atw.modern.game.Mc;
import com.atw.modern.game.Pixels;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;

/** The menus shared with 1.8.9 name textures by number. Here a number stands for one of the game's texture names. */
public final class Textures {
    private static final Map<Integer, Object> NAMES = new HashMap<>();
    private static final Map<Object, Integer> NUMBERS = new HashMap<>();
    private static final Map<Integer, BufferedImage> IMAGES = new HashMap<>();
    private static int next = 1;

    private Textures() {}

    static int add(Object name, BufferedImage image) {
        NAMES.put(next, name);
        if (image != null) IMAGES.put(next, image);
        return next++;
    }

    static void forget(int number) {
        NAMES.remove(number);
        IMAGES.remove(number);
    }

    public static Object name(int number) {
        return NAMES.get(number);
    }

    /** A texture the game loads itself, such as a skin. */
    public static int game(Object name) {
        return NUMBERS.computeIfAbsent(name, n -> add(n, null));
    }

    /** The pixels behind a name. */
    public static BufferedImage image(Object name) {
        for (Map.Entry<Integer, Object> each : NAMES.entrySet()) if (each.getValue().equals(name)) return image((int) each.getKey());
        return null;
    }

    /** Its pixels, from memory or from the game's files. Null if neither has them. */
    public static BufferedImage image(int number) {
        if (IMAGES.containsKey(number)) return IMAGES.get(number);
        BufferedImage read = null;
        try (InputStream in = Mc.resource(NAMES.get(number))) {
            if (in != null) read = ImageIO.read(in);
        } catch (Exception unreadable) {
            // Remembered as missing.
        }
        IMAGES.put(number, read);
        return read;
    }
}
