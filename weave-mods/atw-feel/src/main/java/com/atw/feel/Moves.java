package com.atw.feel;

import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;

/**
 * Keeps mouse movements from standing in the way of clicks, at every rate a mouse can have. LWJGL 2 puts both into one line of 200 and hands over 50 of them
 * a tick, a thousand a second. A mouse that reports more often fills it: clicks then wait half a second, or find no place and are lost.
 *
 * While somebody plays, the game turns the view by the sum of the movements, which LWJGL counts apart, and throws the single ones away. So they do not get
 * into the line at all. In a window with a pointer the newest place takes that of the one before it, so that one movement is left for every 4 ms. Clicks,
 * releases and the wheel all stay, in their order, and a movement never passes one of them.
 */
public final class Moves {
    /** Button, state, x, y, wheel, time. Keys have a line of the same kind with shorter events. */
    private static final int EVENT = 22, WHEEL = 10, TIME = 14, CROWDED = 50 * EVENT;
    private static final long STEP = 4_000_000;
    /** Read by the thread of macOS that brings the events, which must not ask LWJGL: the game may hold its lock and wait for that thread. */
    private static volatile boolean playing;
    /** Only that thread uses these. */
    private static int held;
    private static long begun;
    /** For the tests: movements left out. */
    public static volatile int skipped;

    private Moves() {}

    static void look() {
        Minecraft mc = Minecraft.getMinecraft();
        playing = Feel.on("moves") && mc.inGameHasFocus && mc.currentScreen == null;
    }

    /** What stands at the end of LWJGL's line, and what wants to get behind it. True if that is done with. The line is locked by then. */
    public static boolean join(ByteBuffer line, ByteBuffer event) {
        if (event.remaining() != EVENT || !Feel.on("moves")) return false;
        int at = event.position(), button = event.get(at);
        long time = event.getLong(at + TIME);
        if (button != -1 || event.getInt(at + WHEEL) != 0) {
            if (button >= 0) held = event.get(at + 1) != 0 ? held | 1 << button : held & ~(1 << button);
            return false;
        }
        if (playing) return left();
        int last = line.position() - EVENT;
        boolean waits = last >= 0 && line.get(last) == -1 && line.getInt(last + WHEEL) == 0, soon = time >= begun && time - begun < STEP;
        if (waits && (soon || last > CROWDED)) {
            for (int i = 0; i < EVENT; i++) line.put(last + i, event.get(at + i));
            return left();
        }
        // The game has the one before already. With a button held it needs this one too, or something dragged would stop short of the pointer.
        if (soon && held == 0) return left();
        begun = time;
        return false;
    }

    private static boolean left() { skipped++; return true; }
}
