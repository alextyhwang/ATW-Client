package com.atw.safewalk;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.lwjgl.input.Keyboard;

/**
 * Safe Walk's page in the ATW menu, which finds it at runtime; the format is in
 * weave-mods/MODULE_SETTINGS.md. Only the key is saved. Safe Walk itself starts off each time.
 */
public final class SafeWalkSettings {
    static int key = Keyboard.KEY_K;

    private SafeWalkSettings() {}

    public static Map<String, Object> describe() {
        return Map.of("id", "atw-safe-walk", "name", "Safe Walk",
                "about", "Stops you at the edge of a block, as if you were sneaking, at full walking speed. Jump to cross an edge. It starts off each time you open the game.",
                "get", (Supplier<Object>) SafeWalk::enabled, "set", (Consumer<Object>) on -> SafeWalk.turn((Boolean) on),
                "settings", List.of(
                        Map.of("type", "key", "name", "On and off key", "text", "Switches Safe Walk while you play.",
                                "get", (Supplier<Object>) () -> key, "set", (Consumer<Object>) SafeWalkSettings::choose, "default", Keyboard.KEY_K),
                        Map.of("type", "fold", "name", "Advanced"),
                        Map.of("type", "button", "name", "Server corrections", "text", "How often the server moved you since Safe Walk last changed.",
                                "label", "Count", "press", (Supplier<Object>) () -> SafeWalk.updates() + " so far")));
    }

    static void choose(Object code) {
        key = (Integer) code;
        JsonObject saved = new JsonObject();
        saved.addProperty("key", key);
        try {
            Files.createDirectories(file().getParent());
            Files.write(file(), saved.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception failed) {
            throw new IllegalArgumentException("Couldn't save the key");
        }
    }

    static void load() {
        key = Keyboard.KEY_K;
        if (!Files.exists(file())) return;
        try {
            int code = new JsonParser().parse(new String(Files.readAllBytes(file()), StandardCharsets.UTF_8)).getAsJsonObject().get("key").getAsInt();
            if (code >= 0 && code < Keyboard.KEYBOARD_SIZE) key = code;
        } catch (Exception damaged) {
            System.out.println("[Safe Walk] Could not read the saved key: " + damaged.getClass().getSimpleName());
        }
    }

    private static Path file() { return new File(new File(System.getProperty("user.home"), ".weave"), "atw-safe-walk.json").toPath(); }
}
