package com.atw.rebrand.skin;

import com.atw.rebrand.hook.LunarNames;
import java.util.Collection;

/** The startup screen: title, what is loading, and how far along it is. */
public final class Loading {
    /** How full the bar is; it goes on from where the launcher's stopped. */
    static float done;
    static long lastDrawn;
    private static String text = "Loading";

    private Loading() {}

    /** Lunar has already set up a matrix in real pixels. False leaves its own bar. */
    public static boolean draw(Object loader) {
        try {
            Safe.test("loading");
            Paint.open();
            try {
                float s = Paint.s, base = Show.base();
                done = Math.max(done, base + (1 - base) * progress(loader));
                lastDrawn = System.nanoTime();
                Backdrop.arriving(done);
                Wordmark.draw(Wordmark.NAME, Paint.x(720), Paint.y(Room.NAME), Room.MARK);
                text = Surface.sentenceCase(message(loader));
                if (!Type.canDraw(text)) text = "Loading";
                // Lunar's words for the first and the last step. By then the launcher has said the first one long ago.
                if (text.equals("Starting Minecraft")) text = "Loading Minecraft";
                if (text.equals("Finalizing")) text = "Almost there";
                Show.loading(done, text);
                track();
                float bar = Room.bar() * s * done;
                if (bar >= 1) Surface.raised(Paint.x(720 - Room.bar() / 2), Paint.y(Room.TRACK + 6), Math.max(16 * s, bar), Room.BAR_HIGH * s, Surface.Size.SWITCH, Theme.accent(), 0, false, true);
                footer();
            } finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            Safe.loading(done);
            return Safe.caught(error);
        }
    }

    /** Words and the recessed track, without the bar. Also drawn while they fade into the main menu. */
    static void track() {
        String percent = Math.round(done * 100) + "%";
        float s = Paint.s, x = Paint.x(720 - Room.track / 2), size = Type.of(Type.ROW), y = Paint.y(Room.WORDS), end = x + (Room.track - Page.width(percent, Type.ROW)) * s;
        Type.draw(text, size, x, y, 0xFFFFFFFF, 2 * s, Surface.DROP);
        // Letters are never too small to read, so a tiny window may have no room for both.
        if (end >= x + Type.width(text, size) + size) Type.draw(percent, size, end, y, 0xFFFFFFFF, 2 * s, Surface.DROP);
        Paint.begin();
        Paint.rect(x, Paint.y(Room.TRACK + 2), Room.track * s, 28 * s, 0x20FFFFFF);
        Paint.rect(x, Paint.y(Room.TRACK), Room.track * s, 28 * s, 0xFF121216);
        Paint.end();
    }

    /** Where the main menu then has its own, in the same letters. */
    static void footer() {
        MainMenu.footer("Minecraft 1.8.9", MainMenu.corner(32), MainMenu.bottom(758), Type.of(Type.ROW), Surface.TEXT);
    }

    private static String message(Object loader) {
        Object now = Lunar.get(loader, LunarNames.LOADING_NOW);
        String text = now == null ? Lunar.get(loader, LunarNames.LOADING_TEXT) : Lunar.call(now, "getCategory");
        return text == null || text.isEmpty() ? "Loading" : now == null ? text : "Loading " + text.toLowerCase(java.util.Locale.ROOT);
    }

    /** Finished groups plus the finished part of the current one, as Lunar's own bar counts. */
    private static float progress(Object loader) {
        Collection<?> all = Lunar.get(loader, LunarNames.LOADING_ALL), done = Lunar.get(loader, LunarNames.LOADING_DONE);
        Object now = Lunar.get(loader, LunarNames.LOADING_NOW);
        if (all.isEmpty()) return 0;
        float count = 0;
        for (Object group : all) {
            if (done.contains(group)) count++;
            else if (group == now) {
                int size = Lunar.call(loader, LunarNames.LOADING_COUNT, group), step = Lunar.get(loader, LunarNames.LOADING_STEP);
                count += size == 0 ? 0 : Math.min(size, step) / (float) size;
            }
        }
        return Math.min(1, count / all.size());
    }
}
