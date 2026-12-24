package com.atw.rebrand.skin;

import java.util.ArrayList;
import java.util.List;

/**
 * The size of Minecraft's own interface: which sizes a window has room for, and how a change is seen.
 *
 * Our pages keep their size at every GUI scale, so for a moment after a change the game behind them is clear, and its hotbar shows the new size.
 * On the main menu, where there is none, an empty one is drawn.
 */
public final class GuiScale {
    private static final long SHOWN_NANOS = 2_500_000_000L;
    private static long changed;

    private GuiScale() {}

    /** 0 is Auto, the largest that fits. With the thin letters Minecraft uses even sizes only, so the others would change nothing. */
    public static List<Integer> sizes(int width, int height, boolean even) {
        List<Integer> sizes = new ArrayList<>(List.of(0, 1));
        for (int size = 2; width / size >= 320 && height / size >= 240; size++) if (!even || size % 2 == 0) sizes.add(size);
        return sizes;
    }

    /** One from a larger window counts as the largest that fits here, as Minecraft does it. */
    private static int at(List<Integer> sizes, int now) {
        int at = 0;
        for (int i = 0; i < sizes.size(); i++) if (sizes.get(i) <= now) at = i;
        return at;
    }

    public static String size(List<Integer> sizes, int now) { return now <= 0 ? "Auto" : String.valueOf(sizes.get(at(sizes, now))); }

    public static int next(List<Integer> sizes, int now, int by) { return sizes.get(Math.floorMod(at(sizes, now) + by, sizes.size())); }

    public static void changed() { changed = System.nanoTime(); }

    static boolean shown() { return changed != 0 && System.nanoTime() - changed < SHOWN_NANOS; }

    /** Minecraft's hotbar is 182 by 22 with nine places of 20. unit is how many pixels one of these has. */
    static void hotbar(float unit) {
        float left = Math.round(Paint.windowWidth() / 2 - 91 * unit), top = Paint.windowHeight() - 22 * unit;
        Paint.begin();
        Paint.rect(left, top, 182 * unit, 22 * unit, 0xFF0C0C0E);
        for (int i = 0; i < 9; i++) {
            float x = left + (1 + 20 * i) * unit, y = top + unit;
            Paint.rect(x, y, 20 * unit, 20 * unit, 0xFF8B8B8B);
            Paint.rect(x + unit, y + unit, 18 * unit, 18 * unit, 0xFF3A3A3E);
        }
        Paint.outline(left - unit, top - unit, 24 * unit, 23 * unit, 2 * unit, 0xFFFFFFFF);
        Paint.end();
    }
}
