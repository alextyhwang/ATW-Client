package com.atw.rebrand.skin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * The empty shape of what is still on its way, with a slow band of light over it: the launcher's (src/gui/widgets/skeleton.h) in the game's pages.
 * Each page has one and tells it in every frame whether something is missing. The shapes come after a moment and go away over what took their place.
 */
final class Skeleton {
    private static final long MS = 1_000_000, PATIENCE = 150 * MS, LEAST = 350 * MS, FADE = 180 * MS, AWAY = 500 * MS;
    /** In design pixels. Each row of the band begins a little further left than the one above. */
    private static final float ROW = 16, SLANT = 8, PART = 40, SPEED = 920;
    private static final int[] LIGHT = {6, 12, 18, 12, 6};
    private static final float BAND = PART * LIGHT.length;
    private static final Map<String, Integer> COUNTS = new HashMap<>();
    private static long lit, begun;

    private final LongSupplier clock;
    /** When something began to be missing, the shapes came, and began to leave; 0 for not. */
    private long since, shown, leaving, asked;

    Skeleton() { this(System::nanoTime); }

    Skeleton(LongSupplier clock) { this.clock = clock; }

    /** Once in a frame, before anything is drawn. */
    void expect(boolean missing) {
        long now = clock.getAsLong();
        // The page was closed meanwhile.
        if (now - asked > AWAY) since = shown = leaving = 0;
        asked = now;
        if (missing) {
            leaving = 0;
            if (since == 0) since = now;
            if (shown == 0 && now - since >= PATIENCE) shown = now;
            return;
        }
        since = 0;
        if (shown == 0) return;
        if (leaving == 0 && now - shown >= LEAST) leaving = now;
        if (leaving != 0 && (Show.CALM || now - leaving >= FADE)) shown = leaving = 0;
    }

    /** The shapes have the place, also for a moment after everything is here. */
    boolean covers() { return shown != 0 && leaving == 0; }

    /** How much of the shapes there is, 0 for none. */
    float amount() {
        if (shown == 0) return 0;
        if (Show.CALM) return 1;
        float part = Math.min(1, (asked - (leaving == 0 ? shown : leaving)) / (float) FADE);
        return leaving == 0 ? part : 1 - part;
    }

    /** A piece of a shape. */
    static void piece(float x, float y, float width, float height, int argb, float amount) {
        if (amount <= 0) return;
        Paint.begin();
        fill(x, y, width, height, Math.round((argb >>> 24) * amount) << 24 | argb & 0xFFFFFF);
        if (!Show.CALM) {
            long now = System.nanoTime();
            if (now - lit > AWAY) begun = now;
            lit = now;
            float way = Room.width + (Room.end - Room.top) * SLANT / ROW + BAND, at = 2 * (float) Math.floor((now - begun) / 1e9 * SPEED % way / 2) - BAND;
            for (int row = (int) Math.floor((y - Room.top) / ROW); Room.top + row * ROW < y + height; row++)
                for (int part = 0; part < LIGHT.length; part++) {
                    float left = Math.max(x, Room.left + at - row * SLANT + part * PART), right = Math.min(x + width, Room.left + at - row * SLANT + (part + 1) * PART);
                    float up = Math.max(y, Room.top + row * ROW), down = Math.min(y + height, Room.top + (row + 1) * ROW);
                    if (right > left && down > up) fill(left, up, right - left, down - up, Math.round(LIGHT[part] * amount) << 24 | 0xFFFFFF);
                }
        }
        Paint.end();
    }

    /** From edge to edge in whole GUI pixels, so that neighbours touch. */
    private static void fill(float x, float y, float width, float height, int argb) {
        float left = Paint.x(x), top = Paint.y(y);
        Paint.rect(left, top, Paint.x(x + width) - left, Paint.y(y + height) - top, argb);
    }

    /** Somebody standing, 16 x 32 of the skin's pixels. */
    static void figure(float x, float y, float pixel, int argb, float amount) {
        piece(x + 4 * pixel, y, 8 * pixel, 8 * pixel, argb, amount);
        piece(x, y + 8 * pixel, 16 * pixel, 12 * pixel, argb, amount);
        piece(x + 4 * pixel, y + 20 * pixel, 8 * pixel, 12 * pixel, argb, amount);
    }

    /** How many there were the last time, here or in the launcher, which keeps that in data/cache; otherwise as many as fit. */
    static int last(String what, int fits) {
        if (COUNTS.isEmpty()) {
            COUNTS.put("", 0);
            try {
                JsonObject kept = new JsonParser().parse(new String(Files.readAllBytes(Theme.folder().getParent().resolve("data/cache/shapes.json")), StandardCharsets.UTF_8)).getAsJsonObject();
                for (String each : new String[] {"skins", "capes", "packs"}) if (kept.has(each)) COUNTS.put(each, kept.get(each).getAsInt());
            } catch (IOException | RuntimeException none) { /* As many as fit. */ }
        }
        return Math.max(0, COUNTS.getOrDefault(what, fits));
    }

    static void remember(String what, int count) { COUNTS.put(what, count); }
}
