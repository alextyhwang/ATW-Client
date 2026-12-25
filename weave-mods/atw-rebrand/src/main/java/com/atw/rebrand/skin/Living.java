package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.SynchronousQueue;

/**
 * The main menu's picture in motion (docs/MOTION.md, "The menu in motion"). A thread works out the next picture of the loop, the game sends what changed to one of
 * three textures, a part with each frame, and shows a blend of the two that are full. Whatever goes wrong, the still picture stays.
 */
public final class Living {
    private static final float FADE = 2;
    private static final long STEADY = 400_000_000L, KEEP = 20_000_000_000L;
    /** More pixels than this are not worked out: a larger window gets them enlarged. */
    private static final int MOST = 4_300_000;
    private static Living now;
    private static boolean never;
    private static long drawn, sized;
    private static int lastWide, lastTall;

    /** The picture with this number is in {@link #argb}; these parts of its texture are old, each with left, top, right and bottom. */
    private record Next(int number, List<int[]> parts, long area) {}

    private final int wide, tall;
    private final int[] argb;
    private final MovingTexture[] textures = new MovingTexture[3];
    private final SynchronousQueue<Next> queue = new SynchronousQueue<>();
    private final Thread thread;
    private volatile String air = "";
    /** Seconds for one picture. */
    private volatile float each = 0.1f;
    private volatile boolean ended;
    private Next next;
    private int sent, full;
    private double at;
    private float seen, seconds;

    private Living(Path file, int windowWide, int windowTall) {
        double less = MovingTexture.smooth() ? Math.min(1, Math.sqrt(MOST / ((double) windowWide * windowTall))) : 1;
        wide = Math.max(1, (int) Math.round(windowWide * less));
        tall = Math.max(1, (int) Math.round(windowTall * less));
        argb = new int[wide * tall];
        thread = new Thread(() -> work(file), "ATW menu picture");
        thread.setDaemon(true);
        thread.setPriority(Thread.NORM_PRIORITY - 1);
        thread.start();
    }

    /** Whether it is on the screen now. The game draws more frames for it than for a still menu. */
    public static boolean moving() { return now != null && now.seen > 0 && System.nanoTime() - drawn < 300_000_000L; }

    /** The main menu's background, with the still picture below while the moving one is not there. */
    static void draw(Runnable still) {
        long time = System.nanoTime();
        float passed = Math.min(0.1f, (time - drawn) / 1e9f);
        drawn = time;
        int width = Math.round(Paint.windowWidth()), height = Math.round(Paint.windowHeight());
        if (width != lastWide || height != lastTall) {
            lastWide = width;
            lastTall = height;
            sized = time;
            drop();
        }
        try {
            if (now == null && !never && !Show.CALM && !Paint.dry() && time - sized > STEADY && width > 0 && height > 0) {
                Path file = file();
                if (file == null) never = true;
                else now = new Living(file, width, height);
            }
            if (now != null) now.go(passed);
            if (now == null || now.seen < 1) still.run();
            if (now != null) now.show(width, height);
        } catch (RuntimeException | LinkageError | OutOfMemoryError failed) {
            never = true;
            drop();
            ATWRebrand.log("The menu's picture stands still: " + failed);
            still.run();
        }
    }

    /** Asked every tick: in a world or on another page its memory is given back after a while. */
    public static void tick() { if (now != null && System.nanoTime() - drawn > KEEP) drop(); }

    private static void drop() {
        if (now == null) return;
        now.ended = true;
        now.thread.interrupt();
        for (MovingTexture texture : now.textures) if (texture != null) texture.drop();
        now = null;
    }

    /** Beside the picture of this version. A player's own picture has none. */
    private static Path file() {
        String scene = System.getProperty("atw.scene", "");
        if (scene.isEmpty() || Files.isRegularFile(Theme.folder().resolve("background.png"))) return null;
        Path file = Path.of(scene + ".loop");
        return Files.isRegularFile(file) ? file : null;
    }

    // ---- On the game's thread ----

    private void go(float passed) {
        seconds += passed;
        if (ended) {
            // Its thread has given up: back to the still picture, as softly as it came.
            seen -= passed / FADE;
            if (seen <= 0) { never = true; drop(); }
            return;
        }
        at = Math.min(at + passed / each, Math.max(0, full - 1));
        // The picture three before is no longer needed once the one after it is all that is seen.
        if (next == null) next = queue.poll();
        if (next != null && (next.number < 3 || (int) at >= next.number - 2)) send(passed);
        if (full >= 3) seen = Math.min(1, seen + passed / FADE);
    }

    /** A part with each frame, so none of them takes long; done after half the time there is. */
    private void send(float passed) {
        int into = next.number % 3;
        if (textures[into] == null) textures[into] = new MovingTexture("living" + into, wide, tall);
        long most = (long) Math.max(150_000, next.area * passed / (next.number < 3 ? 0.3f : each / 2));
        while (sent < next.parts.size() && most > 0) {
            int[] part = next.parts.get(sent++);
            textures[into].part(argb, part[0], part[1], part[2] - part[0], part[3] - part[1]);
            most -= (long) (part[2] - part[0]) * (part[3] - part[1]);
        }
        if (sent < next.parts.size()) return;
        full = next.number + 1;
        next = null;
        sent = 0;
        synchronized (queue) { queue.notifyAll(); }
    }

    private void show(int width, int height) {
        if (seen <= 0) return;
        float shown = seen * seen * (3 - 2 * seen), part = (float) (at - (int) at), above = shown * part;
        int below = (int) at;
        // Two layers over the still one that together are the blend of all three.
        picture(below, above >= 1 ? 0 : shown * (1 - part) / (1 - above), width, height);
        if (part > 0 && below + 1 < full) picture(below + 1, above, width, height);
        Air.draw(air, seconds, shown, width, height);
    }

    private void picture(int number, float alpha, int width, int height) {
        int shown = Math.round(alpha * 255);
        if (shown > 0) Paint.texture(textures[number % 3].id(), 0, 0, width, height, 0, 0, 1, 1, shown << 24 | 0xFFFFFF);
    }

    // ---- On its own thread ----

    private void work(Path file) {
        MovingPicture picture = null;
        try {
            picture = new MovingPicture(file);
            air = picture.air;
            float usual = each = picture.seconds / picture.keys;
            boolean[][] changed = new boolean[3][picture.across * picture.down];
            for (boolean[] all : changed) java.util.Arrays.fill(all, true);
            double busy = 0;
            for (int number = 0; !ended; number++) {
                long start = System.nanoTime();
                if (number > 0) picture.next();
                if (number > 2) System.arraycopy(picture.changed, 0, changed[number % 3], 0, picture.changed.length);
                if (number > 0) paint(picture, picture.changed);
                else picture.paint(argb, wide, tall, 0, 0, wide, tall);
                // Its texture still has what was there three pictures ago.
                boolean[] old = new boolean[picture.across * picture.down];
                long area = 0;
                for (boolean[] one : changed) for (int i = 0; i < old.length; i++) old[i] |= one[i];
                List<int[]> parts = parts(picture, old, 6);
                for (int[] part : parts) area += (long) (part[2] - part[0]) * (part[3] - part[1]);
                busy = busy * 0.9 + (System.nanoTime() - start) / 1e9 * 0.1;
                // A busy computer moves it more slowly, which looks better than stops.
                if (number > 10) each = (float) Math.max(usual, busy * 1.6);
                if (number > 40 && busy > usual * 2.5) throw new java.io.IOException("this computer is too slow for it, " + Math.round(busy * 1000) + " ms");
                queue.put(new Next(number, parts, area));
                synchronized (queue) { while (full <= number && !ended) queue.wait(); }
            }
        } catch (InterruptedException left) {
            // The menu is gone.
        } catch (Exception | OutOfMemoryError | LinkageError failed) {
            if (!ended) ATWRebrand.log("The menu's picture stands still: " + failed);
        } finally {
            ended = true;
            if (picture != null) picture.close();
        }
    }

    private void paint(MovingPicture picture, boolean[] changed) {
        for (int[] part : parts(picture, changed, 1)) picture.paint(argb, wide, tall, part[0], part[1], part[2], part[3]);
    }

    /** The squares as parts of the window, row by row. So many unchanged ones between two are taken along. */
    private List<int[]> parts(MovingPicture picture, boolean[] changed, int along) {
        List<int[]> out = new ArrayList<>();
        for (int row = 0; row < picture.down; row++) for (int column = 0; column < picture.across; column++) {
            if (!changed[row * picture.across + column]) continue;
            int from = column, to = column;
            for (int i = column + 1; i < picture.across && i - to <= along + 1; i++) if (changed[row * picture.across + i]) to = i;
            int[] part = picture.reach(from, to, row, wide, tall);
            if (part[2] > part[0] && part[3] > part[1]) out.add(part);
            column = to;
        }
        return out;
    }
}
