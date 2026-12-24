package com.atw.rebrand.skin;

/**
 * For whoever picks Technoblade's skin: a crown comes down on it, with a few gold pixels. The launcher does the same, see
 * src/gui/widgets/crown.cpp. The sound is made for these times: its main note is where the crown lands.
 */
final class Crown {
    static final String WHO = "Technoblade";
    private static final String[] SHAPE = {
            ".......l.......", "l.....lgl.....l", "gl....ggg....lg", "ggl..lgggl..lgg", "gggllgggggllggg",
            "ggggggggggggggg", "ggrggggbggggrgg", "ggggggggggggggg", "ddddddddddddddd", ".ddddddddddddd."};
    private static final char[] TONES = {'g', 'l', 'd', 'r', 'b'};
    private static final int[] COLORS = {0xFFFFC53D, 0xFFFFE9A0, 0xFFC27A1A, 0xFFE8484E, 0xFF5AC8FA};
    private static final String[][] MASKS = new String[TONES.length][];
    /** Seconds: the crown lands, is gone, and how long another click is only a click. Design pixels: one of the crown's. */
    private static final float LANDS = 0.43f, ENDS = 2.6f, AGAIN = 1.2f, CELL = 6;

    private static long since;
    private static float fromX, fromY;

    static {
        for (int i = 0; i < TONES.length; i++) {
            MASKS[i] = new String[SHAPE.length];
            for (int row = 0; row < SHAPE.length; row++) {
                StringBuilder mask = new StringBuilder();
                for (char c : SHAPE[row].toCharArray()) mask.append(c == TONES[i] ? '#' : '.');
                MASKS[i][row] = mask.toString();
            }
        }
    }

    private Crown() {}

    private static float age() { return since == 0 ? ENDS : (System.nanoTime() - since) / 1e9f; }

    static boolean shown() { return age() < ENDS; }

    /** x and y are where the pointer is, in real pixels. */
    static void begin(float x, float y) {
        if (age() < AGAIN) return;
        since = System.nanoTime();
        fromX = x;
        fromY = y;
        Sounds.play("techno");
    }

    static void end() { since = 0; }

    /** middle is the player's and head the top of its head, in design pixels. */
    static void draw(float middle, float head) {
        float t = age();
        if (t >= ENDS) return;
        float s = Paint.s, gone = Math.min(1, (ENDS - t) / 0.35f), cell = Math.max(1, Math.round(CELL * s)), wide = SHAPE[0].length() * cell, tall = SHAPE.length * cell;
        float left = Math.round(Paint.x(middle) - wide / 2), floor = Paint.y(head) + 2 * cell - tall, here = Show.CALM ? Math.min(1, t / 0.25f) : Math.min(1, t / 0.12f);
        Paint.begin();
        for (int i = 0; i < TONES.length; i++) Paint.cells(MASKS[i], left, Math.round(floor - height(t) * s), cell, faded(COLORS[i], here * gone));
        if (!Show.CALM) {
            sparks(fromX, fromY, t, 22, 1);
            sparks(left + wide / 2, floor + tall * 0.6f, t - LANDS, 26, 2);
        }
        Paint.end();
    }

    /** How far above its place the crown is: it falls, and hops once. */
    private static float height(float t) {
        if (Show.CALM) return 0;
        if (t < LANDS) return 130 * (1 - t / LANDS * (t / LANDS));
        float hop = (t - LANDS) / 0.2f;
        return hop < 1 ? 13 * 4 * hop * (1 - hop) : 0;
    }

    /** Gold pixels that fly up and fall. The same every time, so nothing has to be remembered between two frames. */
    private static void sparks(float x, float y, float t, int count, int seed) {
        if (t < 0 || t > 1) return;
        float s = Paint.s;
        for (int i = 0; i < count; i++) {
            float turn = (float) (Math.PI * (1.08 + 0.84 * noise(seed, i, 1))), speed = 150 + 210 * noise(seed, i, 2), size = Math.max(2, Math.round((3 + 4 * noise(seed, i, 3)) * s));
            float px = x + (float) Math.cos(turn) * speed * t * s, py = y + ((float) Math.sin(turn) * speed * t + 420 * t * t) * s, life = 1 - t / (0.6f + 0.4f * noise(seed, i, 4));
            if (life > 0) Paint.rect(Math.round(px - size / 2), Math.round(py - size / 2), size, size, faded(COLORS[i % 3], Math.min(1, life * 2)));
        }
    }

    private static float noise(int seed, int i, int which) {
        double wave = Math.sin(seed * 12.9898 + i * 78.233 + which * 37.719) * 43758.5453;
        return (float) (wave - Math.floor(wave));
    }

    private static int faded(int argb, float share) { return Math.round((argb >>> 24) * share) << 24 | argb & 0xFFFFFF; }
}
