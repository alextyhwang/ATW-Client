package com.atw.measure;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/**
 * Which OpenGL calls a frame makes, and who makes them. On the Mac each one is translated, so there the number counts, not only the time.
 * A line for each origin: how many calls in how many of the frames, how many of them set what was so already, the call, and the way to it from the outside in.
 */
public final class Calls {
    private static final class One { int calls, again, frames, last = -1; }

    private static final Map<String, One> ALL = new HashMap<String, One>();
    private static final Map<Object, Long> STATE = new HashMap<Object, Long>();
    private static Thread game;
    private static boolean wanted, on;
    private static int frame, left, total, most;
    private static String name;
    private static Path file;

    private Calls() {}

    /** The next frames, on the game's thread. */
    static void start(String as, int frames, Path to) {
        ALL.clear();
        name = as;
        left = frames;
        file = to;
        game = Thread.currentThread();
        frame = total = most = 0;
        wanted = true;
    }

    static void swap() {
        if (on) {
            frame++;
            if (--left > 0) return;
            on = false;
            List<String> out = new ArrayList<String>();
            out.add("# " + name + " frames=" + frame + " calls=" + total);
            for (Map.Entry<String, One> one : ALL.entrySet()) out.add(one.getValue().calls + " " + one.getValue().frames + " " + one.getValue().again + " " + one.getKey());
            try { Files.write(Paths.get(file + ".calls-" + name), out, StandardCharsets.UTF_8); } catch (IOException held) { Measure.say("ERROR " + held); }
            Measure.say("CALLS " + name + " " + total / Math.max(1, frame) + " a frame");
        } else if (wanted) {
            wanted = false;
            STATE.clear();
            on = true;
        }
    }

    public static void call(String gl) {
        if (!on || Thread.currentThread() != game) return;
        // These change what is set without saying what.
        if (gl.startsWith("glPop") || gl.startsWith("glCallList") || gl.equals("glEndList")) STATE.clear();
        note(gl, false);
    }

    public static void state(String gl, int a, int b, int c, int d) {
        if (!on || Thread.currentThread() != game) return;
        Object of;
        long value;
        if (gl.startsWith("glEnable") || gl.startsWith("glDisable")) {
            of = (gl.endsWith("ClientState") ? "client" : "able") + a + "/" + (gl.endsWith("ClientState") ? STATE.get("glClientActiveTexture0") : STATE.get("glActiveTexture0"));
            value = gl.startsWith("glEnable") ? 1 : 0;
        } else {
            boolean one = gl.startsWith("glTexParameter") || gl.startsWith("glTexEnv") || gl.startsWith("glFog") || gl.startsWith("glBindBuffer") || gl.startsWith("glBindTexture") || gl.startsWith("glMultiTexCoord");
            boolean unit = gl.startsWith("glBindTexture") || gl.startsWith("glTexEnv");
            of = gl.replace("ARB", "") + (one ? a + (gl.startsWith("glTex") ? "." + b : "") : "0") + (unit ? "/" + STATE.get("glActiveTexture0") : "") + (gl.startsWith("glTexParameter") ? "/" + STATE.get("glBindTexture" + a + "/" + STATE.get("glActiveTexture0")) : "");
            value = ((a * 31L + b) * 1_000_003L + c) * 1_000_003L + d;
        }
        Long before = STATE.put(of, value);
        note(gl, before != null && before == value);
    }

    private static void note(String gl, boolean again) {
        total++;
        StackTraceElement[] stack = new Throwable().getStackTrace();
        StringBuilder who = new StringBuilder(gl);
        int shown = 0;
        for (int i = 3; i < stack.length && shown < 34; i++) {
            String in = stack[i].getClassName();
            if (in.startsWith("java.") || in.startsWith("jdk.") || in.startsWith("org.lwjgl.")) continue;
            who.append(';').append(in.startsWith("com.moonsworth.lunar.") ? "lunar" + in.substring(in.lastIndexOf('.')) : in.substring(in.lastIndexOf('.', in.lastIndexOf('.') - 1) + 1)).append('.').append(stack[i].getMethodName());
            shown++;
            if (stack[i].getMethodName().equals("runGameLoop")) break;
        }
        String key = who.toString();
        One one = ALL.get(key);
        if (one == null) ALL.put(key, one = new One());
        one.calls++;
        if (again) one.again++;
        if (one.last != frame) { one.last = frame; one.frames++; }
    }
}
