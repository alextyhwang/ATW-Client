package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** One of our own mods, as it describes itself. The format is in weave-mods/MODULE_SETTINGS.md. */
final class AtwMod {
    static final String LIST = "META-INF/atw-module";
    private static List<AtwMod> all;

    final String id, name, about;
    /** The id of one of Lunar's mods when this is the page behind its card, and a line about who had a hand in it. Else empty. */
    final String lunar, credit;
    final List<Setting> settings = new ArrayList<>();
    private final Map<?, ?> described;

    enum Kind { GROUP, FOLD, SWITCH, CHOICE, KEY, SECRET, BUTTON, ACCENT, COLOR }

    /** One row. Reading never throws; a mod that fails just shows nothing there. */
    static final class Setting {
        final Kind kind;
        final String name, text;
        private final Map<?, ?> described;
        private String reply = "";

        private Setting(Map<?, ?> described) {
            this.described = described;
            kind = Kind.valueOf(String.valueOf(described.get("type")).toUpperCase(Locale.ROOT));
            name = word(described, "name");
            text = word(described, "text");
        }

        boolean heading() { return kind == Kind.GROUP || kind == Kind.FOLD; }

        Object get() { return read(described.get("get")); }

        void set(Object value) { reply = attempt(() -> { AtwMod.<Consumer<Object>>as(described.get("set")).accept(value); return ""; }); }

        /** "hud" for a button that leads to the HUD editor. */
        String opens() { return word(described, "opens"); }

        void press() { reply = attempt(AtwMod.<Supplier<Object>>as(described.get("press"))); }

        boolean resettable() { return described.containsKey("default") && !described.get("default").equals(get()); }

        void reset() { set(described.get("default")); }

        List<String> choices() { return as(described.get("choices")); }

        /** ARGB. */
        List<Integer> colors() { return as(described.get("choices")); }

        String label() { return word(described, "label"); }

        /** What the last press or change answered, or the state the mod reports. */
        String note() {
            Object now = reply.isEmpty() ? read(described.get("note")) : reply;
            return now == null ? "" : now.toString();
        }

        void forget() { reply = ""; }
    }

    AtwMod(Map<?, ?> described) {
        this.described = described;
        id = word(described, "id");
        name = word(described, "name");
        about = word(described, "about");
        lunar = word(described, "lunar");
        credit = word(described, "credit");
        List<Map<?, ?>> rows = as(described.get("settings"));
        if (rows != null) for (Map<?, ?> row : rows) try { settings.add(new Setting(row)); }
        catch (RuntimeException unknown) { ATWRebrand.log("Skipped a setting of " + id + ": " + unknown.getMessage()); }
    }

    /** Something of a mod that can be dragged in the HUD editor. Lengths are interface pixels. */
    static final class Piece {
        private final Map<?, ?> described;
        final String name;

        private Piece(Map<?, ?> described) {
            this.described = described;
            name = word(described, "name");
        }

        /** Left, top, width and height, or null while it is not on the screen. */
        float[] area() { return read(described.get("area")) instanceof float[] area && area.length == 4 ? area : null; }

        void move(float left, float top) { attempt(() -> { AtwMod.<Consumer<Object>>as(described.get("move")).accept(new float[] {left, top}); return ""; }); }

        void draw() { run("draw"); }

        void done() { run("done"); }

        void reset() { run("reset"); }

        private void run(String what) { attempt(() -> { AtwMod.<Runnable>as(described.get(what)).run(); return ""; }); }
    }

    List<Piece> pieces() {
        List<Piece> pieces = new ArrayList<>();
        List<Map<?, ?>> parts = as(described.get("hud"));
        if (parts != null) for (Map<?, ?> part : parts) pieces.add(new Piece(part));
        return pieces;
    }

    /** A mod without a switch is one the client relies on. */
    boolean switchable() { return described.get("set") != null; }

    boolean on() { return !switchable() || !Boolean.FALSE.equals(read(described.get("get"))); }

    void turn(boolean on) { attempt(() -> { AtwMod.<Consumer<Object>>as(described.get("set")).accept(on); return ""; }); }

    Search.Hit fit(Search search, Setting setting) { return search.fit(id + "/" + setting.name, setting.name, setting.text); }

    /** The setting that fits a search best, for the mods page. */
    Setting find(Search search) {
        Setting best = null;
        int rank = Integer.MAX_VALUE;
        for (Setting setting : settings) {
            Search.Hit hit = setting.heading() ? null : fit(search, setting);
            if (hit == null || hit.rank() >= rank) continue;
            best = setting;
            rank = hit.rank();
        }
        return best;
    }

    static List<AtwMod> all() {
        if (all == null) all = find(AtwMod.class.getClassLoader());
        return all;
    }

    /** The ones that can be switched off come first. */
    static List<AtwMod> find(ClassLoader loader) {
        List<AtwMod> found = new ArrayList<>();
        try {
            for (URL place : Collections.list(loader.getResources(LIST))) {
                String type = "";
                try {
                    URLConnection connection = place.openConnection();
                    connection.setUseCaches(false);
                    try (InputStream in = connection.getInputStream()) { type = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim(); }
                    Object described = Class.forName(type, true, loader).getMethod("describe").invoke(null);
                    // One jar can hold several mods.
                    if (described != null) for (Object each : described instanceof List<?> several ? several : List.of(described)) found.add(new AtwMod((Map<?, ?>) each));
                } catch (Exception | LinkageError broken) { ATWRebrand.log("No settings from " + type + ": " + (broken.getCause() == null ? broken : broken.getCause())); }
            }
        } catch (java.io.IOException unreadable) { ATWRebrand.log("Could not look for mod settings: " + unreadable); }
        found.add(new AtwMod(RebrandSettings.describe()));
        found.sort(Comparator.comparing((AtwMod mod) -> !mod.switchable()).thenComparing(mod -> mod.name));
        return found;
    }

    private static String word(Map<?, ?> described, String key) { return described.get(key) instanceof String words ? words : ""; }

    @SuppressWarnings("unchecked")
    private static <T> T as(Object value) { return (T) value; }

    private static Object read(Object supplier) {
        try { return supplier == null ? null : ((Supplier<?>) supplier).get(); }
        catch (RuntimeException | LinkageError broken) { return null; }
    }

    private static String attempt(Supplier<?> action) {
        try {
            Object answer = action.get();
            return answer == null ? "" : answer.toString();
        } catch (IllegalArgumentException refused) { return String.valueOf(refused.getMessage()); }
        catch (RuntimeException | LinkageError broken) {
            // The class alone: a message could hold what was typed.
            ATWRebrand.log("A mod setting failed: " + broken.getClass().getName());
            return "That did not work";
        }
    }
}
