package com.atw.fast.crowd;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** Places for many small textures in one large one, in rows of equal height. It only keeps the books: the caller copies the pixels. */
public final class Atlas {
    public static final class Slot {
        public final int texture, x, y, width, height;
        /** The caller has not copied it yet, or its picture changed. */
        public boolean stale = true;
        private Slot(int texture, int x, int y, int width, int height) { this.texture = texture; this.x = x; this.y = y; this.width = width; this.height = height; }
        public int place() { return x | y << 16; }
        /** Texels of this slot for one of a model whose texture is that large, in 1/256. */
        public int texels(float modelWidth, float modelHeight) { return Math.round(width / modelWidth * 256) | Math.round(height / modelHeight * 256) << 16; }
    }

    private static final int GRID = 16;
    public final int size;
    private final Map<Integer, Slot> slots = new HashMap<Integer, Slot>();
    /** How far each column of 16 texels is filled. */
    private final int[] filled;

    public Atlas(int size) { this.size = size; filled = new int[size / GRID]; }

    public Slot find(int texture) { return slots.get(texture); }
    public Iterable<Slot> all() { return slots.values(); }
    public int count() { return slots.size(); }

    /** A new place, or null when nothing is free: then clear and begin again. */
    public Slot add(int texture, int width, int height) {
        int wide = (width + GRID - 1) / GRID, best = -1, top = size - height + 1;
        for (int i = 0; i + wide <= filled.length; i += Math.max(1, wide)) {
            int high = 0;
            for (int k = i; k < i + wide; k++) high = Math.max(high, filled[k]);
            if (high < top) { top = high; best = i; }
        }
        if (best < 0) return null;
        Arrays.fill(filled, best, best + wide, (top + height + GRID - 1) / GRID * GRID);
        Slot slot = new Slot(texture, best * GRID, top, width, height);
        slots.put(texture, slot);
        return slot;
    }

    public void forget(int texture) { slots.remove(texture); }

    public void clear() { slots.clear(); Arrays.fill(filled, 0); }
}
