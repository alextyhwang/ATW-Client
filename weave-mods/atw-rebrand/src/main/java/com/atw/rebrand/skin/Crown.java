package com.atw.rebrand.skin;

import java.awt.image.BufferedImage;

/**
 * For whoever picks Technoblade's skin: the crown on its head, which is the skin's own second layer, lights up piece by piece,
 * flashes and goes on glowing for a moment, and gold flies off. The launcher does the same, see
 * src/gui/widgets/crown.cpp. The sound is made for these times: its main note is where the crown is complete.
 */
final class Crown {
    static final String WHO = "Technoblade";
    /** Seconds: the crown begins, is complete, is over, and how long another click is only a click. */
    private static final float BEGINS = 0.08f, COMPLETE = 0.43f, ENDS = 2.7f, AGAIN = 1.2f, FRAMES = 30;
    /** Where the second layer of the head is in a skin. */
    private static final int LEFT = 32, WIDE = 32, TOP = 0, TALL = 16;
    private static final int HOT = 0xFFFFFBE0, GLOW = 0xFFFFC62E;
    private static final int[] GOLD = {0xFFFFC53D, 0xFFFFE9A0, 0xFFE0A020};

    private static long since;
    private static BufferedImage worn;
    private static final BufferedImage[] LIT = new BufferedImage[(int) (ENDS * FRAMES) + 1];

    private Crown() {}

    private static float age() { return since == 0 ? ENDS : (System.nanoTime() - since) / 1e9f; }

    static void begin(BufferedImage skin) {
        if (age() < AGAIN) return;
        since = System.nanoTime();
        if (worn != skin) java.util.Arrays.fill(LIT, null);
        worn = skin;
        Sounds.play("techno");
    }

    static void end() {
        since = 0;
        worn = null;
        java.util.Arrays.fill(LIT, null);
    }

    /** The skin as it is now: a few pictures a second, each made once. */
    static BufferedImage now(BufferedImage skin) {
        float t = age();
        if (skin != worn || t >= ENDS) return skin;
        int frame = (int) (t * FRAMES);
        if (LIT[frame] == null) LIT[frame] = lit(skin, Show.CALM ? Math.max(t, 1.7f) : frame / FRAMES);
        return LIT[frame];
    }

    private static BufferedImage lit(BufferedImage skin, float t) {
        int wide = skin.getWidth(), tall = skin.getHeight();
        BufferedImage picture = new BufferedImage(wide, tall, BufferedImage.TYPE_INT_ARGB);
        picture.setRGB(0, 0, wide, tall, skin.getRGB(0, 0, wide, tall, null, 0, wide), 0, wide);
        for (int x = 0; x < WIDE; x++) for (int y = 0; y < TALL; y++) {
            int color = picture.getRGB(LEFT + x, TOP + y);
            if (color >>> 24 != 0) picture.setRGB(LEFT + x, TOP + y, heat(t, x) < 0 ? 0 : Paint.mix(color, HOT, heat(t, x)));
        }
        return picture;
    }

    /** How bright the crown is around the head, from 0 for as it is to 1 for white hot. Below 0 it is not there yet. */
    static float heat(float t, int column) {
        float comes = BEGINS + (COMPLETE - BEGINS) * ((column * 5 + 9) % WIDE) / WIDE;
        if (t < comes) return -1;
        if (t < COMPLETE) return 0.85f;
        float after = t - COMPLETE, flash = (float) Math.exp(-after / 0.22f);
        // A glint runs around it, twice.
        float glint = 0;
        for (float start : new float[] {0.45f, 1.15f}) {
            float at = (after - start) / 0.55f * (WIDE + 8) - 4, far = Math.abs(column - at);
            if (after > start && far < 3) glint = Math.max(glint, 0.9f * (1 - far / 3));
        }
        return Math.min(1, Math.max(flash, glint));
    }

    /** How much light is around the crown. */
    private static float light(float t) {
        if (t < BEGINS || t >= ENDS) return 0;
        if (t < COMPLETE) return 0.45f * (t - BEGINS) / (COMPLETE - BEGINS);
        float after = t - COMPLETE, calm = 0.5f + 0.08f * (float) Math.sin(after * 9);
        return (calm + 0.5f * (float) Math.exp(-after / 0.25f)) * Math.min(1, (ENDS - t) / 0.6f);
    }

    /** The light behind the player. middle and head, where the crown is, in design pixels; unit is one of the skin's. */
    static void behind(float middle, float head, float unit) {
        float light = light(age()), s = Paint.s;
        if (light <= 0) return;
        Paint.begin();
        glow(middle, head, 12 * unit * s, 7 * unit * s, 6 * unit * s, light * 0.95f);
        glow(middle, head, 9 * unit * s, 4 * unit * s, 2.6f * unit * s, light * 1.2f);
        Paint.end();
    }

    /** What is in front of it: a little of the light, and gold. */
    static void front(float middle, float head, float unit) {
        float t = age(), s = Paint.s;
        if (t >= ENDS) return;
        Paint.begin();
        glow(middle, head, 8 * unit * s, 2 * unit * s, 2.4f * unit * s, light(t) * 0.3f);
        if (!Show.CALM) {
            float after = t - COMPLETE;
            for (int i = 0; i < 44; i++) fly(middle, head, after, i, unit);
        }
        Paint.end();
    }

    private static void glow(float middle, float head, float wide, float tall, float blur, float share) {
        Paint.softShadow(Paint.x(middle) - wide / 2, Paint.y(head) - tall / 2, wide, tall, blur, Math.round(255 * Math.min(1, share)) << 24 | GLOW & 0xFFFFFF);
    }

    /** One piece of gold: up, to a side and down again. The same every time, so nothing has to be remembered between two frames. */
    private static void fly(float middle, float head, float t, int i, float unit) {
        t -= 0.12f * noise(i, 5);
        float lives = 0.7f + 0.8f * noise(i, 4);
        if (t < 0 || t > lives) return;
        float s = Paint.s, scale = unit / 11.8f, turn = (float) (Math.PI * (1.04 + 0.92 * noise(i, 1))), speed = (160 + 300 * noise(i, 2)) * scale;
        float x = Paint.x(middle + (float) Math.cos(turn) * (speed * t + 40 * scale)), y = Paint.y(head + (float) Math.sin(turn) * speed * t + 430 * scale * t * t);
        float size = Math.max(2, Math.round((3 + 4 * noise(i, 3)) * s * scale)), share = Math.min(1, (lives - t) / 0.3f);
        // It twinkles.
        Paint.rect(Math.round(x - size / 2), Math.round(y - size / 2), size, size, faded(GOLD[(i + (int) (t * 12)) % 3], share));
    }

    private static float noise(int i, int which) {
        double wave = Math.sin(25.9796 + i * 78.233 + which * 37.719) * 43758.5453;
        return (float) (wave - Math.floor(wave));
    }

    private static int faded(int argb, float share) { return Math.round((argb >>> 24) * share) << 24 | argb & 0xFFFFFF; }
}
