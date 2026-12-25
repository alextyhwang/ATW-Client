package com.atw.feel;

import net.minecraft.client.Minecraft;

/**
 * Keeps mouse movements from standing in the way of clicks. LWJGL 2 puts both into one line of 200 and hands over 50 of them a tick, a thousand a second.
 * A mouse that reports more often fills it: clicks then wait a quarter of a second, or find no place and are lost. While somebody plays, the game turns
 * the view by the sum of the movements, which LWJGL counts apart, and throws the single ones away. So they do not get into the line at all.
 */
public final class Moves {
    /** Also read by the thread of macOS that brings the events, which must not ask LWJGL: the game may hold its lock and wait for that thread. */
    private static volatile boolean playing;
    /** For the tests: movements left out. */
    public static volatile int skipped;

    private Moves() {}

    static void look() {
        Minecraft mc = Minecraft.getMinecraft();
        playing = mc.inGameHasFocus && mc.currentScreen == null && Feel.on("moves");
    }

    /** Whether nobody will miss this event: no button and no wheel. */
    public static boolean needless(byte button, int wheel) {
        if (!playing || button != -1 || wheel != 0) return false;
        skipped++;
        return true;
    }
}
