package com.atw.measure;

import java.lang.reflect.Field;
import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

/**
 * Two ways of drawing, compared within one run: a switch is thrown at random every eight frames, and the graphics chip clocks each frame from its first call to the
 * swap. Whatever else the computer does meets both ways alike. Works on Apple's OpenGL 2.1 too.
 */
final class Flip {
    private static final int LATE = 6, BLOCK = 8, SETTLE = 2, MOST = 60_000;
    private static final int[] ids = new int[LATE], way = new int[LATE];
    private static final boolean[] asked = new boolean[LATE], counts = new boolean[LATE];
    private static final LongBuffer one = BufferUtils.createLongBuffer(1);
    private static final double[][] chip = new double[2][MOST], wall = new double[2][MOST], work = new double[2][MOST];
    private static final int[] n = new int[2], walls = new int[2], works = new int[2];
    private static final Random random = new Random(189);
    private static String name;
    private static Field field;
    private static boolean before, open, old;
    private static int turn, block, now;
    private static long end, last, began;

    private Flip() {}

    static boolean busy() { return name != null; }

    static void begin(String what, double seconds, String type, String of) throws Exception {
        field = Class.forName(type).getDeclaredField(of);
        field.setAccessible(true);
        before = field.getBoolean(null);
        old = !GLContext.getCapabilities().OpenGL33;
        if (ids[0] == 0) for (int i = 0; i < LATE; i++) ids[i] = GL15.glGenQueries();
        Arrays.fill(asked, false);
        n[0] = n[1] = walls[0] = walls[1] = works[0] = works[1] = 0;
        block = 0;
        last = 0;
        end = System.nanoTime() + (long) (seconds * 1e9);
        name = what;
    }

    /** Just before the frame is shown. */
    static void swap() {
        if (!open) return;
        // Without the wait for the display and for the chip.
        if (counts[turn] && works[now] < MOST) work[now][works[now]++] = (System.nanoTime() - began) / 1e6;
        GL15.glEndQuery(GL33.GL_TIME_ELAPSED);
        open = false;
        asked[turn] = true;
        turn = (turn + 1) % LATE;
    }

    /** The next frame begins. */
    static void next() {
        if (name == null) return;
        long time = System.nanoTime();
        if (last != 0 && block >= SETTLE && walls[now] < MOST) wall[now][walls[now]++] = (time - last) / 1e6;
        last = time;
        if (asked[turn]) {
            one.clear();
            if (old) EXTTimerQuery.glGetQueryObjectuEXT(ids[turn], GL15.GL_QUERY_RESULT, one); else ARBTimerQuery.glGetQueryObjectu(ids[turn], GL15.GL_QUERY_RESULT, one);
            asked[turn] = false;
            if (counts[turn] && n[way[turn]] < MOST) chip[way[turn]][n[way[turn]]++] = one.get(0) / 1e6;
        }
        try {
            if (time > end) { field.setBoolean(null, before); finish(); return; }
            if (++block >= BLOCK) { block = 0; now = random.nextInt(2); field.setBoolean(null, now == 1); }
        } catch (IllegalAccessException wrong) { throw new IllegalStateException(wrong); }
        way[turn] = now;
        counts[turn] = block >= SETTLE;
        GL15.glBeginQuery(GL33.GL_TIME_ELAPSED, ids[turn]);
        open = true;
        began = System.nanoTime();
    }

    private static double middle(double[] of, int count) { double[] own = Arrays.copyOf(of, count); Arrays.sort(own); return own[count / 2]; }

    /** How far the difference of the middles could be off: 400 draws with repetition, the middle 95 %. */
    private static String line(double[][] of, int[] count) {
        double[] off = new double[400];
        double[][] part = {new double[count[0]], new double[count[1]]};
        for (int i = 0; i < off.length; i++) {
            for (int w = 0; w < 2; w++) for (int k = 0; k < count[w]; k++) part[w][k] = of[w][random.nextInt(count[w])];
            off[i] = middle(part[1], count[1]) - middle(part[0], count[0]);
        }
        Arrays.sort(off);
        double a = middle(of[0], count[0]), b = middle(of[1], count[1]);
        return String.format(Locale.ROOT, "off=%.3f on=%.3f difference=%.3f (%.3f to %.3f) %.1f%%", a, b, b - a, off[10], off[389], 100 * (b - a) / a);
    }

    private static void finish() {
        if (n[0] < 20 || n[1] < 20) Measure.say("ERROR " + name + ": too few frames");
        else Measure.say("FLIP " + name + " chip ms " + line(chip, n) + " | thread ms " + line(work, works) + " | frame ms " + line(wall, walls) + " | frames " + walls[0] + " and " + walls[1]);
        name = null;
    }
}
