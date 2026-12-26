package com.atw.renderboost;

import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.*;

/**
 * Where the graphics card is what a frame waits for, the game runs ahead of it: a picture waits until the one or two before it are drawn, and shows input that
 * old. Here a frame begins later instead, before the mouse and the keys are read, by as much as the card is behind. The game would have waited anyway, at the
 * end of the frame. No picture is left out, and the card never has nothing to do: a little always waits for it.
 *
 * Learned from the card's own clock: for how long it still drew the frame before, once all of a frame was sent. Where the processor is the limit that is
 * nothing, and nothing changes.
 */
public final class LateStart {
    /** Can change at any time. */
    public static boolean on = Boolean.getBoolean("atw.frame.late");
    private static final int SEEN = 8;
    private static final long LEAST = 500_000L, LONGEST = 60_000_000L, CLOCKS = 2_000_000_000L;
    private static final int[] IDS = new int[SEEN];
    private static final long[] SENT = new long[SEEN];
    private static int asked, answered;
    /** When the card was done with the frame before the next answer, on Java's clock. */
    private static long doneBefore, lag, lagAt, shownAt;
    private static final Rule rule = new Rule();
    private static Boolean possible;

    private LateStart() {}

    /** For tests: how much later a frame begins, in nanoseconds. */
    public static long later() { return (long) rule.later; }

    private static boolean active() {
        if (!on) { rule.forget(); return false; }
        if (possible == null) possible = !MacOptions.mac() && GLContext.getCapabilities().OpenGL33;
        Minecraft game = Minecraft.getMinecraft();
        // With VSync the screen gives the time.
        return possible && game.theWorld != null && !game.gameSettings.enableVsync;
    }

    /** All of a frame is sent, the window is shown next. */
    public static void drawn() {
        if (!active() || asked - answered >= SEEN) return;
        if (IDS[0] == 0) for (int i = 0; i < SEEN; i++) IDS[i] = GL15.glGenQueries();
        GL33.glQueryCounter(IDS[asked % SEEN], GL33.GL_TIMESTAMP);
        SENT[asked++ % SEEN] = System.nanoTime();
    }

    /** The window is shown. */
    public static void shown() { shownAt = System.nanoTime(); }

    /** The last thing of a frame, after the sleep of an FPS limit. */
    public static void end() {
        if (!active()) return;
        clocks();
        while (answered < asked && GL15.glGetQueryObjecti(IDS[answered % SEEN], GL15.GL_QUERY_RESULT_AVAILABLE) != 0) {
            long done = GL33.glGetQueryObjectui64(IDS[answered % SEEN], GL15.GL_QUERY_RESULT) + lag;
            if (doneBefore != 0) rule.learn(doneBefore - SENT[answered % SEEN]);
            doneBefore = done;
            answered++;
        }
        if (rule.later > 200_000) Pace.until(shownAt + (long) rule.later);
    }

    /** From how long each frame waited for the card to how much later the next ones begin. */
    static final class Rule {
        double later;
        private double last, sway;

        void forget() { later = last = sway = 0; }

        /** Below nothing: the card was done before all of the frame was sent, and may have had nothing to do. That is worse than waiting a little, so it goes down faster. */
        void learn(double waited) {
            if (Math.abs(waited) > LONGEST) return;
            sway += .1 * (Math.abs(waited - last) - sway);
            last = waited;
            double wrong = waited - (LEAST + sway);
            later = Math.max(0, Math.min(LONGEST, later + (wrong > 0 ? .3 : .5) * wrong));
        }
    }

    /** Java's clock less the card's. They drift, so it is asked again now and then. */
    private static void clocks() {
        long now = System.nanoTime();
        if (lagAt != 0 && now - lagAt < CLOCKS) return;
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            long from = System.nanoTime(), card = GL32.glGetInteger64(GL33.GL_TIMESTAMP), to = System.nanoTime();
            if (to - from < best) { best = to - from; lag = from + (to - from) / 2 - card; }
        }
        lagAt = now;
    }
}
