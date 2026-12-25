package com.atw.measure;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.lwjgl.opengl.*;

/**
 * What the graphics chip does in a frame. In every 32nd frame each draw, clear and copy looks who asked for it, and where that changes the chip notes its clock. Many stamps
 * cost the chip a little themselves, so a frame with only two of them, 16 frames later, tells what the whole really takes.
 */
public final class Chip {
    private static final int MOST = 3000;
    private static final int[] IDS = new int[MOST];
    private static final String[] WHO = new String[MOST];
    private static final int[] DRAWS = new int[MOST];
    private static final long[] CORNERS = new long[MOST];
    private static boolean on, few, asked;
    private static volatile boolean noting;
    private static int used, frame, full;
    private static long noted;
    private static String section = "";
    /** Who drew, by number, and then a line for each frame: a program beside the game steals moments, so the middle over the frames counts and not the sum. */
    private static final Map<String, Integer> ALL = new LinkedHashMap<String, Integer>();
    private static final List<String> FRAMES = new ArrayList<String>();

    private Chip() {}

    static void start() { ALL.clear(); FRAMES.clear(); full = 0; on = true; }

    static void stop(Path file) {
        if (!on) return;
        on = noting = false;
        List<String> out = new ArrayList<String>();
        out.add("# full=" + full);
        for (Map.Entry<String, Integer> one : ALL.entrySet()) out.add("who " + one.getValue() + " " + one.getKey());
        out.addAll(FRAMES);
        try { Files.write(file, out, StandardCharsets.UTF_8); } catch (IOException held) { Measure.say("ERROR " + held); }
    }

    static void section(String name) { if (noting) section = name; }

    /** Before each call that gives the chip work. Called by DrawHook. */
    public static void draw(String call, int corners) {
        if (!noting) return;
        if (few) { if (used == 0) stamp("few"); return; }
        StackTraceElement[] stack = new Throwable().getStackTrace();
        StringBuilder who = new StringBuilder(call).append(" in ").append(section);
        int shown = 0;
        for (int i = 1; i < stack.length && shown < 9; i++) {
            String name = stack[i].getClassName();
            if (name.startsWith("org.lwjgl") || name.startsWith("java.")) continue;
            who.append(" < ").append(name.substring(name.lastIndexOf('.', name.lastIndexOf('.') - 1) + 1)).append('.').append(stack[i].getMethodName()).append(':').append(stack[i].getLineNumber());
            shown++;
        }
        String key = who.toString();
        if (used == 0 || !key.equals(WHO[used - 1])) {
            if (used >= MOST - 1) { full++; return; }
            stamp(key);
        }
        DRAWS[used - 1]++;
        CORNERS[used - 1] += corners;
    }

    private static void stamp(String key) {
        WHO[used] = key;
        DRAWS[used] = 0;
        CORNERS[used] = 0;
        GL33.glQueryCounter(IDS[used++], GL33.GL_TIMESTAMP);
    }

    /** At the end of each frame. */
    static void swap() {
        if (!on) return;
        if (IDS[0] == 0) for (int i = 0; i < MOST; i++) IDS[i] = GL15.glGenQueries();
        frame++;
        if (noting && used > 0) { stamp("end"); noting = false; asked = true; noted = System.nanoTime(); return; }
        if (asked) {
            if (GL15.glGetQueryObjecti(IDS[used - 1], GL15.GL_QUERY_RESULT_AVAILABLE) == 0) return;
            asked = false;
            long first = GL33.glGetQueryObjectui64(IDS[0], GL15.GL_QUERY_RESULT), last = first;
            StringBuilder line = new StringBuilder(few ? "whole " : "frame ").append(noted);
            for (int i = 1; i < used; i++) {
                long now = GL33.glGetQueryObjectui64(IDS[i], GL15.GL_QUERY_RESULT);
                if (!few) {
                    Integer who = ALL.get(WHO[i - 1]);
                    if (who == null) ALL.put(WHO[i - 1], who = ALL.size());
                    line.append(' ').append(who).append(':').append(now - last).append(':').append(DRAWS[i - 1]).append(':').append(CORNERS[i - 1]);
                }
                last = now;
            }
            if (few) line.append(' ').append(last - first);
            FRAMES.add(line.toString());
            return;
        }
        if (frame % 16 == 0) { used = 0; few = !few; section = ""; noting = true; }
    }
}
