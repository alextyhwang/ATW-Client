package com.atw.modern;

import com.atw.modern.game.Mc;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Every ATW mod with its settings on this version. What each does is written in res/mod-texts.json under its id. */
public final class ModList {
    public static final class Row {
        public final String name;
        /** A line below the name, or null. */
        public final Supplier<String> text;
        public final Supplier<Object> get;
        public final Consumer<Integer> press;
        public final boolean key;
        /** What can be chosen from, or null. get gives the chosen word, and press goes to the next one, or back with -1. */
        public final List<String> choices;

        Row(String name, Supplier<String> text, Supplier<Object> get, Consumer<Integer> press, boolean key) {
            this(name, text, get, press, key, null);
        }

        Row(String name, Supplier<String> text, Supplier<Object> get, Consumer<Integer> press, boolean key, List<String> choices) {
            this.choices = choices;
            this.name = name;
            this.text = text;
            this.get = get;
            this.press = press;
            this.key = key;
        }

        /** Set for a button. */
        public String label;

        /** How the menu page names it. */
        public String id() {
            return name.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
        }

        public boolean toggle() {
            return get.get() instanceof Boolean;
        }
    }

    public static final class Mod {
        public final String id, name;
        public final List<Row> rows = new ArrayList<>();
        private final List<Part> parts = new ArrayList<>();
        private final List<Row> was = new ArrayList<>();

        Mod(String id, String name) {
            this.id = id;
            this.name = name;
        }

        /** The card's own switch: on while any part is. */
        public boolean on() {
            return rows.stream().anyMatch(r -> r.toggle() && (Boolean) r.get.get());
        }

        /** Off turns every part off and remembers them; on brings those back. */
        public void flipAll() {
            if (on()) {
                was.clear();
                for (Row r : rows) if (r.toggle() && (Boolean) r.get.get()) was.add(r);
                for (Row r : was) r.press.accept(0);
            } else {
                if (was.isEmpty()) for (Row r : rows) if (r.toggle()) was.add(r);
                for (Row r : was) if (!(Boolean) r.get.get()) r.press.accept(0);
            }
        }

        Mod flip(String name, Supplier<Boolean> get, Consumer<Boolean> set) {
            rows.add(new Row(name, () -> null, get::get, ignored -> {
                set.accept(!get.get());
                Config.get().save();
            }, false));
            return this;
        }

        /** A switch for something that can switch itself off (Part). Turning it on tries it again. */
        Mod flip(String name, Part part, Supplier<Boolean> get, Consumer<Boolean> set) {
            parts.add(part);
            rows.add(new Row(name, () -> part.broken() ? "It stopped working and switched itself off. Turn it on to try again." : null, () -> get.get() && !part.broken(), ignored -> {
                boolean on = get.get() && !part.broken();
                if (!on) part.retry();
                set.accept(!on);
                Config.get().save();
            }, false));
            return this;
        }

        /** What stopped working, or null. */
        public String broken() {
            List<String> names = new ArrayList<>();
            for (Part part : parts) if (part.broken() && !names.contains(part.title)) names.add(part.title);
            return names.isEmpty() ? null : names.size() == 1 && !names.get(0).equals(name) ? names.get(0) + " is off" : names.size() == 1 ? "Stopped working" : names.size() + " parts are off";
        }

        /** One of a few words. get and set count from zero. */
        Mod choice(String name, String text, List<String> choices, Supplier<Integer> get, Consumer<Integer> set) {
            rows.add(new Row(name, () -> text, () -> choices.get(get.get()), way -> {
                set.accept(Math.floorMod(get.get() + (way < 0 ? -1 : 1), choices.size()));
                Config.get().save();
            }, false, choices));
            return this;
        }

        /** The corners in turn. A dragged map stands at none of them. */
        Mod place(String name, String text, Config c) {
            List<String> corners = com.atw.optimalzone.map.MapPlace.CORNERS;
            rows.add(new Row(name, () -> text, () -> c.place().name(), way -> {
                int now = c.place().corner;
                c.place().corner = now >= corners.size() ? (way < 0 ? corners.size() - 1 : 0) : Math.floorMod(now + (way < 0 ? -1 : 1), corners.size());
                c.placed();
            }, false, corners));
            return this;
        }

        Mod press(String name, String label, String text, Runnable press) {
            Row row = new Row(name, () -> text, () -> "", ignored -> press.run(), false);
            row.label = label;
            rows.add(row);
            return this;
        }

        Mod key(String name, Supplier<Integer> get, Consumer<Integer> set) {
            rows.add(new Row(name, () -> null, () -> Mc.keyName(get.get()), value -> {
                set.accept(value);
                Config.get().save();
            }, true));
            return this;
        }
    }

    public static final List<Mod> ALL = new ArrayList<>();

    static {
        Config c = Config.get();
        ALL.add(new Mod("atw-overlay", "Overlay")
                .flip("Minimap", Part.MINIMAP, () -> c.minimap, v -> c.minimap = v)
                .choice("Map style", "3D shows buildings from an angle. Flat looks straight down.", List.of("3D", "Flat"), () -> c.map3d ? 0 : 1, v -> c.map3d = v == 0)
                .choice("Caves and rooms", "Shows the cave or building you are in instead of what is above it.", List.of("Automatic", "Off"), () -> c.mapRooms ? 0 : 1, v -> c.mapRooms = v == 0)
                .choice("Map zoom", "Automatic moves closer when players are near. Starts on automatic each time.", List.of("Automatic", "Closest", "Close", "Normal", "Far"),
                        () -> Atw.minimap.zoomLevel(false), v -> Atw.minimap.zoomLevel(false, v))
                .choice("Big map zoom", "How far the big map reaches. Starts on farthest each time.", List.of("Closest", "Close", "Normal", "Far", "Farthest"),
                        () -> Atw.minimap.zoomLevel(true), v -> Atw.minimap.zoomLevel(true, v))
                .flip("Round map", () -> c.mapRound, v -> c.mapRound = v)
                .place("Map position", "A corner of the screen, or the place you dragged it to.", c)
                .press("Move the map", "Move it", "Drag the map to any place on your screen.", com.atw.modern.link.Bridge::openLunar)
                .flip("Map turns with you", () -> c.mapTurns, v -> c.mapTurns = v)
                .flip("Outlines through walls", Part.OUTLINES, () -> c.chams, v -> c.chams = v)
                .flip("Outline invisible players", Part.OUTLINES, () -> c.invis, v -> c.invis = v)
                .flip("Projectile paths", Part.PATHS, () -> c.projectiles, v -> c.projectiles = v)
                .flip("Optimal zone", Part.ZONE, () -> c.optimalZone, v -> c.optimalZone = v)
                .flip("Base alerts", Part.ALERTS, () -> c.baseAlert, v -> c.baseAlert = v)
                .key("Big map", () -> c.keyBigMap, v -> c.keyBigMap = v)
                .key("Zoom in", () -> c.keyZoomIn, v -> c.keyZoomIn = v)
                .key("Zoom out", () -> c.keyZoomOut, v -> c.keyZoomOut = v)
                .key("Reset zoom", () -> c.keyZoomReset, v -> c.keyZoomReset = v));
        ALL.add(new Mod("atw-levelhead", "Level Head")
                .flip("Show above players", Part.LEVEL_HEAD, () -> Atw.tags.enabled(), v -> Atw.tags.enabled(v)));
        ALL.add(new Mod("atw-safe-walk", "Safe Walk")
                .flip("Safe Walk", Part.SAFE_WALK, () -> c.safeWalk, v -> c.safeWalk = v)
                .key("Key", () -> c.keySafeWalk, v -> c.keySafeWalk = v));
        ALL.add(new Mod("nohitdelay", "No Hit Delay")
                .flip("No Hit Delay", () -> c.noHitDelay, v -> c.noHitDelay = v));
        // Raw Input, Render Boost and Audio Follow are for 1.8.9: the game does it itself since, or has no such part.
    }

    private ModList() {}
}
