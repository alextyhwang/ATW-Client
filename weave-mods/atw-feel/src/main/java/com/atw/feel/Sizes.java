package com.atw.feel;

/** What the X server said about the size of a window, for a tenth of a second. LWJGL only asks on its own thread, about the game's window and the whole screen. */
public final class Sizes {
    private static final int KEEP = 4;
    private static final long LONG = 100_000_000;
    private static final long[] windows = new long[KEEP], at = new long[KEEP];
    private static final int[] whichs = new int[KEEP], sizes = new int[KEEP];
    private static int next;

    private Sizes() {}

    /** -1 if it has to be asked for. */
    public static int known(long window, int which) {
        if (Feel.on("moves")) for (int i = 0; i < KEEP; i++)
            if (windows[i] == window && whichs[i] == which && at[i] != 0 && System.nanoTime() - at[i] < LONG) return sizes[i];
        return -1;
    }

    public static int learn(long window, int which, int size) {
        int place = next;
        for (int i = 0; i < KEEP; i++) if (windows[i] == window && whichs[i] == which) place = i;
        if (place == next) next = (next + 1) % KEEP;
        windows[place] = window; whichs[place] = which; sizes[place] = size; at[place] = System.nanoTime() | 1;
        return size;
    }
}
