package com.atw.optimalzone;

import java.util.function.Consumer;

/**
 * One thing Overlay draws or watches. Weave hands errors on to the game, which would end it. So each part catches its own,
 * and one that keeps failing switches itself off: until the next start, or until a setting of Overlay is changed.
 */
enum OverlayPart {
    OUTLINES("Player outlines"), ZONE("Best place to aim"), PATHS("Arrow and pearl path"), MAP("Map"), ALERTS("Base alerts");

    private static final int ERRORS = 5;
    private static final long WITHIN = 10_000_000_000L;
    static Consumer<String> chat = text -> {};

    private final String title;
    private final long[] errors = new long[ERRORS];
    private int next;
    private boolean off;
    private String told = "";

    OverlayPart(String title) {
        this.title = title;
    }

    <T> Consumer<T> guard(Consumer<T> work) {
        return event -> {
            if (off) return;
            try {
                work.accept(event);
            } catch (Exception | LinkageError failed) {
                failed(failed, System.nanoTime());
            }
        };
    }

    void failed(Throwable error, long now) {
        String kind = error.getClass().getName();
        if (!kind.equals(told)) {
            told = kind;
            OptimalZoneMod.log(title + " failed: " + error);
            error.printStackTrace();
        }
        errors[next] = now;
        next = (next + 1) % ERRORS;
        long oldest = errors[next];      // of the last five, this one included
        if (off || oldest == 0 || now - oldest > WITHIN) return;
        off = true;
        OptimalZoneMod.log(title + " is off until the next start.");
        chat.accept(title + " stopped working and is off for now.");
    }

    boolean isOff() {
        return off;
    }

    static void retryAll() {
        for (OverlayPart part : values()) {
            part.off = false;
            part.told = "";
            java.util.Arrays.fill(part.errors, 0);
        }
    }
}
