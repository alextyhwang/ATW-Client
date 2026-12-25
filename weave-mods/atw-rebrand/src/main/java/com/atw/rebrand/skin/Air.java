package com.atw.rebrand.skin;

import java.util.Random;

/** What floats in front of the menu's moving picture: snow in the ice cave, specks under water, sparks over the lobby's portal. Every one comes back to its start after a round. */
final class Air {
    private static final float ROUND = 12, FULL = 6.2831853f;
    private static String kind = "";
    /** Direction and height from the middle, distance, its own place in the round, its sway and its size. */
    private static float[] turn, far, from, sway, size;
    private static int portal;

    private Air() {}

    private static void fill(String wanted) {
        kind = wanted;
        int count = switch (wanted) { case "snow" -> 300; case "specks" -> 110; case "sparks" -> 160; default -> 0; };
        portal = wanted.equals("sparks") ? 90 : 0;
        turn = new float[count];
        far = new float[count];
        from = new float[count];
        sway = new float[count];
        size = new float[count];
        Random random = new Random(7);
        for (int i = 0; i < count; i++) {
            turn[i] = (random.nextFloat() - 0.5f) * 2.1f;
            far[i] = 1.2f + 11.8f * random.nextFloat();
            from[i] = random.nextFloat();
            sway[i] = FULL * random.nextFloat();
            size[i] = 0.7f + 0.6f * random.nextFloat();
        }
    }

    static void draw(String wanted, float seconds, float shown, float width, float height) {
        if (!wanted.equals(kind) || turn == null) fill(wanted);
        if (turn.length == 0) return;
        boolean snow = kind.equals("snow"), specks = kind.equals("specks");
        // The camera's lens, for a picture 16 : 9 that covers the window.
        float tall = Math.max(height, width * 9 / 16), lens = tall / 2 / (float) Math.tan(Math.toRadians(snow ? 37 : specks ? 37.5 : 27.5));
        int color = snow ? 0xE8F6FF : specks ? 0xCDF0FF : 0xFFCD96;
        float wide = snow ? 0.028f : specks ? 0.034f : 0.02f, strong = snow ? 0.85f : specks ? 0.42f : 0.6f, swing = snow ? 0.35f : specks ? 0.18f : 0.5f;
        Paint.begin();
        for (int i = 0; i < turn.length; i++) {
            boolean spark = i < portal;
            float round = seconds / ROUND, q = (round * (far[i] < 5 ? 2 : 1) + from[i]) % 1, up, away = far[i], side;
            if (spark) {
                away = 9;
                side = (float) Math.toRadians(-27 + 4 * Math.sin(3 * sway[i]) + 9 * (turn[i] / 2.1f + 0.5f) * q);
                up = -3.6f + 1.1f * (2 * from[i] - 1) * (1 - q) + 1.9f * q * (float) Math.pow(Math.sin(sway[i]), 2);
            } else {
                side = turn[i] + swing * (float) Math.sin(2 * FULL * round + sway[i]) / away;
                up = snow ? 5 - 10 * q : specks ? -5 + 10 * q : -4 + 8 * q;
            }
            up += 0.1f * (float) Math.sin(3 * FULL * round + sway[i]);
            if (Math.abs(side) > 1.05f) continue;
            float x = width / 2 + lens * (float) Math.tan(side), y = height / 2 - up / away / (float) Math.cos(side) * lens, one = wide * size[i] / away * lens;
            // A new one and an old one fade. What would be smaller than a pixel is a pixel, but fainter.
            float seen = shown * strong * Math.min(1, 8 * Math.min(q, 1 - q));
            if (spark) one *= 1.6f;
            else seen *= Math.min(1, one * 1.2f * 720 / tall);
            square(x, y, Math.max(1, one), spark ? 0xBE46FF : color, seen);
        }
        Paint.end();
    }

    /** Its edges may lie between two pixels, which then have only a share of it. So it glides instead of jumping. */
    private static void square(float x, float y, float side, int color, float seen) {
        float left = x - side / 2, top = y - side / 2, right = left + side, bottom = top + side;
        int column = (int) Math.floor(left), row = (int) Math.floor(top), columns = (int) Math.ceil(right) - column, rows = (int) Math.ceil(bottom) - row;
        for (int j = 0; j < 3; j++) {
            int down = j == 0 ? row : j == 1 ? row + 1 : row + rows - 1, high = j == 1 ? rows - 2 : 1;
            if (high <= 0 || j == 2 && rows < 2) continue;
            float part = j == 1 ? 1 : Math.min(down + 1, bottom) - Math.max(down, top);
            for (int i = 0; i < 3; i++) {
                int over = i == 0 ? column : i == 1 ? column + 1 : column + columns - 1, broad = i == 1 ? columns - 2 : 1;
                if (broad <= 0 || i == 2 && columns < 2) continue;
                int alpha = Math.round(255 * seen * part * (i == 1 ? 1 : Math.min(over + 1, right) - Math.max(over, left)));
                if (alpha > 0) Paint.rect(over, down, broad, high, alpha << 24 | color);
            }
        }
    }
}
