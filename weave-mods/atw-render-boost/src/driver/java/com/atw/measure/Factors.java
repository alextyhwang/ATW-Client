package com.atw.measure;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Random;

/**
 * Many switches at once, each thrown at random for every tick, and how long the frame of that tick and the twelve after it took. From the list lobby_factors.py works out what each switch
 * costs, without the others in the way. factors NAME SECONDS CLASS.FIELD CLASS.FIELD ...
 */
public final class Factors {
    private static final Random RANDOM = new Random(189);
    private static String name;
    private static Field[] fields;
    private static boolean[] before;
    private static StringBuilder out;
    private static long end, last;
    private static int bits, since;
    private static boolean ticked;

    private Factors() {}

    static boolean busy() { return name != null; }

    static void begin(String as, double seconds, String[] words, int from) throws Exception {
        Same.install();
        fields = new Field[words.length - from];
        before = new boolean[fields.length];
        out = new StringBuilder("#");
        for (int i = 0; i < fields.length; i++) {
            String word = words[from + i];
            int dot = word.lastIndexOf('.');
            fields[i] = Class.forName(word.substring(0, dot)).getDeclaredField(word.substring(dot + 1));
            fields[i].setAccessible(true);
            before[i] = fields[i].getBoolean(null);
            out.append(' ').append(word);
        }
        out.append('\n');
        last = 0;
        since = 100;
        end = System.nanoTime() + (long) (seconds * 1e9);
        name = as;
    }

    public static void tick() { ticked = true; }

    /** A frame is done. */
    static void swap() {
        if (name == null) return;
        long now = System.nanoTime();
        since = ticked ? 0 : since + 1;
        ticked = false;
        // Place after the tick, how long, which switches were on, part of the lobby.
        if (last != 0 && since <= 12) out.append(since).append(' ').append(now - last).append(' ').append(bits).append(' ').append(Lobby.part()).append('\n');
        try {
            if (now > end) {
                for (int i = 0; i < fields.length; i++) fields[i].setBoolean(null, before[i]);
                Files.write(Paths.get(Measure.plan() + ".factors-" + name), out.toString().getBytes(StandardCharsets.US_ASCII));
                Measure.say("FACTORS " + name + " written");
                name = null;
                return;
            }
            // Pick the next setting immediately after a tick frame. The old frame
            // has already been recorded with the setting that ran its tick, and
            // the new setting now stays in force until the next tick. Waiting for
            // thirteen non-tick frames missed on the 260 FPS cap, where a tick is
            // only about twelve frames away.
            if (since == 0) { bits = RANDOM.nextInt(1 << fields.length); for (int i = 0; i < fields.length; i++) fields[i].setBoolean(null, (bits >> i & 1) == 1); }
        } catch (Exception wrong) { name = null; Measure.say("ERROR factors " + wrong); }
        last = System.nanoTime();
    }
}
