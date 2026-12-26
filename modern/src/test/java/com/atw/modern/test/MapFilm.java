package com.atw.modern.test;

import com.atw.modern.game.Mc;
import java.util.Arrays;
import java.util.Locale;

/** Whether what we draw moves in every frame: how often the map and the marks in the world are drawn, how long that takes, and the game's own picture of each frame while the view turns. */
public final class MapFilm {
    private static long begun, start;
    private static final String[] WHAT = {"map", "path", "zone", "tags"};
    private static final long[][] took = new long[WHAT.length][100_000];
    private static final int[] draws = new int[WHAT.length];
    private static int frames, left, film, at;
    private static String name;
    private static float yaw, pitch;

    /** See KeptMixin. */
    public static boolean kept, inside;

    private MapFilm() {}

    static boolean running() { return left > 0 || name != null; }

    /** mapdraws FRAMES */
    static void count(int count) {
        Arrays.fill(draws, 0);
        frames = 0;
        start = System.nanoTime();
        left = count;
    }

    /** mapfilm NAME FRAMES: a degree a frame. Not faster than half the frames Lunar keeps its HUD for, or every picture would be a new one anyway: see ms. */
    static void film(String with) {
        name = with.split(" ")[0];
        film = Integer.parseInt(with.split(" ")[1]);
        yaw = Mc.bodyYaw(Mc.mc().player);
        pitch = Mc.bodyPitch(Mc.mc().player);
        at = 0;
        start = System.nanoTime();
    }

    public static void enter() { begun = System.nanoTime(); }

    /** what: the place in WHAT. */
    public static void leave(int what) { if (left > 0 && draws[what] < took[what].length) took[what][draws[what]++] = System.nanoTime() - begun; }

    /** Before a frame: the last one is finished. */
    static void frame() {
        if (left > 0 && ++frames == left) {
            left = 0;
            StringBuilder all = new StringBuilder(String.format(Locale.ROOT, "MAPDRAWS frames=%d fps=%.0f", frames, frames * 1e9 / (System.nanoTime() - start)));
            for (int w = 0; w < WHAT.length; w++) {
                int n = draws[w];
                Arrays.sort(took[w], 0, n);
                long sum = 0;
                for (int i = 0; i < n; i++) sum += took[w][i];
                all.append(String.format(Locale.ROOT, " | %s %d times, us each avg=%.1f p50=%.1f p99=%.1f", WHAT[w], n, n == 0 ? 0 : sum / 1e3 / n, n == 0 ? 0 : took[w][n / 2] / 1e3, n == 0 ? 0 : took[w][n * 99 / 100] / 1e3));
            }
            Driver.say(all.toString());
        }
        if (name == null) return;
        if (at > 0) Driver.picture(String.format("%s-%03d", name, at - 1), said -> {});
        if (at == film) {
            Driver.say(String.format(Locale.ROOT, "MAPFILM %s frames=%d ms a frame=%.1f", name, film, (System.nanoTime() - start) / 1e6 / film));
            name = null;
            return;
        }
        Driver.turn(Mc.mc().player, yaw + ++at, pitch);
    }
}
