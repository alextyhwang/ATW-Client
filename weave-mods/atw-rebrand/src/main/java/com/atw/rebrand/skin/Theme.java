package com.atw.rebrand.skin;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;

/** The accent shared with the launcher through config/theme.json. */
public final class Theme {
    /** Same presets as src/gui/style/accent.cpp; ThemeTest compares the two. */
    public enum Accent {
        BLUE(0x76A5FF, 0x4779D8, 0x2F4876, 0x202F4A), CYAN(0x5FCBDD, 0x1D8AA3, 0x23545F, 0x17363D),
        GREEN(0x6FD488, 0x2C914B, 0x28563A, 0x193625), GOLD(0xEBC255, 0xA87710, 0x63491A, 0x3E2E11),
        ORANGE(0xFFA468, 0xC8601F, 0x703F20, 0x472814), RED(0xFF7676, 0xD84747, 0x762F2F, 0x4A2020),
        PINK(0xFF90C8, 0xCC4A8B, 0x712F52, 0x481E34), PURPLE(0xB690FF, 0x8256D4, 0x493078, 0x2E1F4C);

        public final int top, middle, bottom, edge;

        Accent(int top, int middle, int bottom, int edge) {
            this.top = top; this.middle = middle; this.bottom = bottom; this.edge = edge;
        }

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

        public String label() { return name().charAt(0) + id().substring(1); }

        static Accent of(String id) {
            for (Accent accent : values()) if (accent.id().equals(id)) return accent;
            return BLUE;
        }
    }

    private static final long CHECK_NANOS = 500_000_000L;
    private static Path file = defaultFile();
    private static Accent accent = Accent.BLUE;
    private static boolean sounds = true, marks = true, metal;
    private static long nextCheck;
    private static long stamp = Long.MIN_VALUE;

    private Theme() {}

    /** user.home is the package's data/home, so config sits two levels up. */
    private static Path defaultFile() {
        String explicit = System.getProperty("atw.theme.file");
        return explicit != null ? Paths.get(explicit)
                : Paths.get(System.getProperty("user.home"), "..", "..", "config", "theme.json").normalize();
    }

    static Path folder() { return file.getParent(); }

    static void useFile(Path path) { file = path; accent = Accent.BLUE; sounds = marks = true; metal = false; stamp = Long.MIN_VALUE; nextCheck = 0; }

    /** Called only while a menu is drawn; looks at the file at most twice a second. */
    public static Accent accent() {
        check();
        return accent;
    }

    /** The launcher's Interface Sounds switch. */
    public static boolean sounds() {
        check();
        return sounds;
    }

    /** Whether names show which client a player uses: one switch for all versions. */
    public static boolean marks() {
        check();
        return marks;
    }

    /** 1.8.9 on a Mac draws with our own Metal from the next start on. The launcher reads it. */
    public static boolean metal() {
        check();
        return metal;
    }

    private static void check() {
        long now = System.nanoTime();
        if (nextCheck == 0 || now - nextCheck >= 0) {
            nextCheck = now + CHECK_NANOS;
            reload();
        }
    }

    private static void reload() {
        try {
            long modified = Files.getLastModifiedTime(file).toMillis();
            if (modified == stamp) return;
            JsonObject theme = read();
            sounds = !theme.has("sounds") || theme.get("sounds").getAsBoolean();
            marks = !theme.has("marks") || theme.get("marks").getAsBoolean();
            metal = theme.has("metal") && theme.get("metal").getAsBoolean();
            if (theme.has("accent")) accent = Accent.of(theme.get("accent").getAsString());
            stamp = modified;
        } catch (NoSuchFileException missing) {
            accent = Accent.BLUE;
        } catch (IOException | RuntimeException unreadable) {
            // Half-written or damaged: keep the current color and look again later.
        }
    }

    private static JsonObject read() throws IOException {
        return new JsonParser().parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    public static boolean choose(Accent choice) {
        if (!save("accent", new JsonPrimitive(choice.id()))) return false;
        accent = choice;
        return true;
    }

    public static boolean sounds(boolean on) {
        if (!save("sounds", new JsonPrimitive(on))) return false;
        sounds = on;
        return true;
    }

    public static boolean marks(boolean on) {
        if (!save("marks", new JsonPrimitive(on))) return false;
        marks = on;
        return true;
    }

    public static boolean metal(boolean on) {
        if (!save("metal", new JsonPrimitive(on))) return false;
        metal = on;
        return true;
    }

    /** Replaces the file in one step so the launcher never reads half of it. */
    private static boolean save(String key, JsonPrimitive value) {
        JsonObject theme;
        try { theme = read(); } catch (IOException | RuntimeException absent) { theme = new JsonObject(); }
        theme.addProperty("version", 1);
        theme.add(key, value);
        Path temporary = null;
        try {
            Files.createDirectories(file.getParent());
            temporary = Files.createTempFile(file.getParent(), "theme", ".tmp");
            Files.write(temporary, theme.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            stamp = Files.getLastModifiedTime(file).toMillis();
            return true;
        } catch (IOException failed) {
            if (temporary != null) try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
            return false;
        }
    }

    public static List<Accent> all() { return List.of(Accent.values()); }
}
