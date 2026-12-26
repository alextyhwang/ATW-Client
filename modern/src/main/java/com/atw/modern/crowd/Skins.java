//#only MC >= 260200 || MC == 12111
package com.atw.modern.crowd;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;

/**
 * Which pictures have only points that are there or not there. The game draws skins with a type whose faces it sorts from back to front, because a skin could have half
 * see-through points. Without any, the order makes no difference. A picture is looked at once, on another thread, when it goes to the graphics card; nothing is read back.
 */
public final class Skins {
    private static final int LARGEST = 256 * 256;
    /** By the game's texture: true, false, or anything else while nobody has looked yet. */
    private static final Map<Object, Object> CLEAR = Collections.synchronizedMap(new WeakHashMap<>());

    /** Only bodies ask. Else every small picture would be copied for nothing. */
    private static final boolean wanted = "1".equals(System.getenv("ATW_COPIES_BODIES"));

    private Skins() {}

    /** A whole picture has gone to this texture. */
    public static void sent(Object texture, NativeImage picture) {
        if (!wanted) return;
        if (picture.format() != NativeImage.Format.RGBA || (long) picture.getWidth() * picture.getHeight() > LARGEST) { CLEAR.remove(texture); return; }
        int[] points = picture.getPixelsABGR();
        Object looking = new Object();
        CLEAR.put(texture, looking);
        CompletableFuture.runAsync(() -> CLEAR.replace(texture, looking, clear(points)));
    }

    /** Something else has gone to it. */
    public static void changed(Object texture) { CLEAR.remove(texture); }

    static boolean clear(Object texture) { return CLEAR.get(texture) == Boolean.TRUE; }

    private static boolean clear(int[] points) {
        for (int point : points) if (point >>> 24 != 0 && point >>> 24 != 255) return false;
        return true;
    }
}
