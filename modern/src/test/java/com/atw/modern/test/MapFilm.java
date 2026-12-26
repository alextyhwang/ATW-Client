package com.atw.modern.test;

import com.atw.modern.game.Mc;
import java.util.Arrays;
import java.util.Locale;

/** Whether the map moves in every frame: how often it is drawn, how long that takes, and the game's own picture of each frame while the view turns. */
public final class MapFilm {
    private static long begun, start;
    private static final long[] took = new long[100_000];
    private static int draws, frames, left, film, at;
    private static String name;
    private static float yaw, pitch;

    private MapFilm() {}

    static boolean running() { return left > 0 || name != null; }

    /** mapdraws FRAMES */
    static void count(int count) {
        draws = frames = 0;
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

    public static void leave() { if (left > 0 && draws < took.length) took[draws++] = System.nanoTime() - begun; }

    /** Before a frame: the last one is finished. */
    static void frame() {
        if (left > 0 && ++frames == left) {
            left = 0;
            Arrays.sort(took, 0, draws);
            long sum = 0;
            for (int i = 0; i < draws; i++) sum += took[i];
            Driver.say(String.format(Locale.ROOT, "MAPDRAWS frames=%d draws=%d fps=%.0f us a draw avg=%.1f p50=%.1f p99=%.1f", frames, draws, frames * 1e9 / (System.nanoTime() - start),
                    draws == 0 ? 0 : sum / 1e3 / draws, draws == 0 ? 0 : took[draws / 2] / 1e3, draws == 0 ? 0 : took[draws * 99 / 100] / 1e3));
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
