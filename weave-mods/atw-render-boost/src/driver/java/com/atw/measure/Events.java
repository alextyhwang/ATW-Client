package com.atw.measure;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

/**
 * What happened in each frame, and how long it took: a tick, Lunar's HUD drawn anew, the chat's picture, the map's picture. lobby_events.py says what each costs and which of them the slowest
 * frames hold. events NAME SECONDS; for the HUD it needs -Datw.measure.skip=true.
 */
public final class Events {
    private static String name;
    private static StringBuilder out;
    private static long end, last;
    private static int bits, chats, maps;
    private static Field chat, map;

    private Events() {}

    static boolean busy() { return name != null; }

    static void begin(String as, double seconds) {
        chat = field("com.atw.renderboost.hud.ChatPicture");
        map = field("com.atw.optimalzone.render.MapPicture");
        out = new StringBuilder("# tick hud chat map\n");
        last = bits = 0;
        end = System.nanoTime() + (long) (seconds * 1e9);
        name = as;
    }

    /** Null in mods from before there was one: then this event is never seen. */
    private static Field field(String type) {
        try {
            Field made = Class.forName(type).getDeclaredField("made");
            made.setAccessible(true);
            return made;
        } catch (ReflectiveOperationException | LinkageError none) {
            Measure.say("events: nobody counts " + type);
            return null;
        }
    }

    public static void tick() { bits |= 1; }

    public static void hud() { bits |= 2; }

    static void swap() {
        if (name == null) { bits = 0; return; }
        long now = System.nanoTime();
        try {
            if (chat != null && chats != (chats = chat.getInt(null))) bits |= 4;
            if (map != null && maps != (maps = map.getInt(null))) bits |= 8;
            if (last != 0) out.append(now - last).append(' ').append(bits).append(' ').append(Lobby.part()).append('\n');
            if (now > end) {
                Files.write(Paths.get(Measure.plan() + ".events-" + name), out.toString().getBytes(StandardCharsets.US_ASCII));
                Measure.say("EVENTS " + name + " written");
                name = null;
            }
        } catch (Exception wrong) { name = null; Measure.say("ERROR events " + wrong); }
        bits = 0;
        last = System.nanoTime();
    }
}
