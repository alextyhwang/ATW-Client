package com.atw.rebrand.skin;

import com.atw.modern.ModList;
import com.atw.modern.game.KeyBinds;
import com.atw.modern.game.Keys;
import com.atw.modern.game.Languages;
import com.atw.modern.game.Mc;
import com.atw.modern.game.Setting;
import com.atw.modern.link.LunarMods;
import com.atw.modern.link.LunarMods.Choice;
import com.atw.modern.link.LunarMods.Option;
import com.atw.modern.old.Keyboard;
import com.atw.modern.old.Mouse;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.awt.Color;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The settings of one mod, or those of the Settings tab ({@link SettingsPage}), in the rows of the 1.8.9 client. */
final class OptionRows {
    static final float ROW = Columns.ROW, GAP = 8;

    private static float right() { return Columns.right(); }

    private static final float TITLE = 28, PICKER = 176;
    private static final Map<String, String> KEYS = Map.ofEntries(Map.entry("LSHIFT", "Left Shift"), Map.entry("RSHIFT", "R Shift"), Map.entry("LCONTROL", "Left Ctrl"), Map.entry("RCONTROL", "Right Ctrl"),
            Map.entry("LMENU", "Left Alt"), Map.entry("RMENU", "Right Alt"), Map.entry("BACK", "Backspace"), Map.entry("RETURN", "Enter"), Map.entry("GRAVE", "`"), Map.entry("NONE", "Not set"), Map.entry("NOT BOUND", "Not set"));

    enum Kind { HEADING, SWITCH, CHOICE, SLIDER, COLOR, KEY, TEXT, PICK, BUTTON, LUNAR, MOD }

    /** One line. Everything it can do is already bound to where it came from. */
    abstract static class Row {
        Kind kind;
        String name, text = "";
        int depth;
        /** One of the three says whose setting it is: Lunar's, ours, or Minecraft's and the speed mods'. */
        Option option;
        ModList.Row own;
        Setting setting;
        /** A mod or a setting inside one, among the results of the Settings tab. */
        FoundMods.Entry mod;
        /** The word in the bar that leads to this heading, or null. */
        String part;
        /** A button of ours: its words and what it does. */
        String label;
        Runnable press;
        /** Names it for {@link Search}, and what that said last. */
        String id = "";
        Search.Hit hit;

        boolean fits(Search search) { return (hit = search.fit(id, name, text)) != null; }

        /** For {@link Search#sorted}. */
        int level() { return kind == Kind.HEADING ? 0 : 1 + depth; }

        int rank() { return hit == null ? Integer.MAX_VALUE : hit.rank(); }

        boolean on() { return setting != null ? setting.on() : option != null ? option.on() : (Boolean) own.get.get(); }

        void flip() {
            if (setting != null) { setting.flip(); return; }
            if (own != null) { own.press.accept(0); return; }
            boolean next = !option.on();
            option.set(new JsonPrimitive(next), String.valueOf(next));
        }
    }

    private static final class Line extends Row {}

    private static final Scroll SCROLL = new Scroll();
    private static final int FEW = 5;
    private static final Set<String> UNFOLDED = new HashSet<>();
    private static TextBox search = new TextBox(), words = new TextBox();
    private static String title, key, icon, state;
    private static ModAbout about;
    /** The mod's own switch; turn is null when it has none. */
    private static java.util.function.BooleanSupplier on;
    private static java.util.function.Consumer<Boolean> turn;
    private static final Object TOGGLE = new Object();
    private static List<Row> fixed;
    private static LunarMods.Mod mod;
    /** The row waiting for a key or being typed in, the open color, and the slider in the hand. */
    private static Row editing, picking, sliding;
    /** Shift, Ctrl or Alt, pressed for a setting that can take it together with another key. */
    private static int holding;
    private static boolean chosen;
    private static int part;
    /** Where the pointer had the slider last, 0 to 1. */
    private static double reached;
    private static boolean embedded;
    /** Whether the list is at its end, and the part of it that was asked for last. */
    private static boolean ended;
    private static String gone;

    private OptionRows() {}

    static boolean shown() { return title != null; }

    private static String words(ModList.Row row) { return row.text.get() == null ? "" : row.text.get(); }

    static List<Row> own(ModList.Mod from) {
        List<Row> rows = new ArrayList<>();
        for (ModList.Row each : from.rows) {
            // The mod's own switch is in the bar.
            if (each.toggle() && each.name.equals(from.name)) continue;
            Row row = new Line();
            row.kind = each.key ? Kind.KEY : each.choices != null ? Kind.CHOICE : each.label != null ? Kind.BUTTON : Kind.SWITCH;
            row.label = each.label;
            if (each.label != null) row.press = () -> each.press.accept(0);
            row.name = each.name;
            row.text = words(each);
            row.own = each;
            row.id = from.id + "/" + each.name;
            rows.add(row);
        }
        return rows;
    }

    static Row of(Setting from) {
        Row row = new Line();
        row.kind = Kind.valueOf(from.kind.name());
        row.name = from.kind == Setting.Kind.PICK ? from.name : quiet(from.name);
        row.setting = from;
        row.id = from.id;
        return row;
    }

    static Row of(FoundMods.Entry from) {
        Row row = new Line();
        row.kind = Kind.MOD;
        row.name = from.name;
        row.mod = from;
        row.hit = from.hit;
        return row;
    }

    /** Searches the open page for one of its settings. A short page shows all of them anyway. */
    static void look(String setting) { if (searches()) search.set(setting); }

    static Row press(String name, String label, Runnable press) {
        Row row = new Line();
        row.kind = Kind.BUTTON;
        row.name = name;
        row.label = label;
        row.press = press;
        return row;
    }

    /** The words of a mod with its settings below them. */
    static void open(java.util.function.BooleanSupplier on, java.util.function.Consumer<Boolean> turn, String name, String icon, String state, ModAbout about, List<Row> rows) {
        close();
        title = name;
        OptionRows.on = on;
        OptionRows.turn = turn;
        OptionRows.icon = icon;
        OptionRows.state = state;
        OptionRows.about = about;
        fixed = rows;
    }

    static void open(java.util.function.BooleanSupplier on, java.util.function.Consumer<Boolean> turn, LunarMods.Mod from, String icon, String state, ModAbout about) {
        open(on, turn, from.name, icon, state, about, null);
        mod = from;
        key = from.id;
    }

    /** The Settings tab, which has a bar and a list of groups of its own. */
    static void embed() {
        if (embedded) return;
        close();
        title = "";
        embedded = true;
    }

    /** What is searched for, or empty. */
    static String wanted() { return search.text().trim(); }

    /** One of Lunar's groups. Empty until Lunar has answered. */
    static List<Row> lunar(String group) {
        List<Row> rows = new ArrayList<>();
        List<Option> options = LunarMods.options(group);
        if (options != null) for (Option option : options) add(rows, option, 0, Search.of(""));
        return rows;
    }

    private static float top(List<Row> rows, Row wanted) {
        float y = 0;
        for (Row row : rows) {
            if (row == wanted) return y;
            y += height(row) + GAP;
        }
        return 0;
    }

    static void go(List<Row> rows, Row to) {
        SCROLL.by(top(rows, to) - SCROLL.at());
        gone = to.part;
    }

    /** Which of these headings the list has come to. */
    static int part(List<Row> rows, List<Row> headings) {
        int at = 0;
        for (int i = 0; i < headings.size(); i++) if (top(rows, headings.get(i)) <= SCROLL.at() + 60) at = i;
        // The last ones may be too short to reach the top.
        if (ended) for (int i = at; i < headings.size(); i++) if (headings.get(i).part.equals(gone)) return i;
        return ended ? headings.size() - 1 : at;
    }

    static void close() {
        finish();
        title = key = null;
        about = null;
        fixed = null;
        mod = null;
        letGo();
        picking = null;
        embedded = false;
        search = new TextBox();
        ModSide.reset();
        SCROLL.reset();
    }

    static void wheel(int amount) {
        SCROLL.wheel(amount);
        gone = null;
    }

    // ---- Keys ----

    static boolean typed() {
        int code = Keyboard.key;
        // The letter of a key that was just chosen follows on its own and is not meant for the search.
        boolean letter = Keyboard.letter != 0;
        if (chosen && letter) { chosen = false; return true; }
        chosen = false;
        if (editing != null && editing.kind == Kind.KEY && editing.setting != null) {
            if (letter) return true;
            Row row = editing;
            if (code != 256 && !KeyBinds.known(Keyboard.game)) return true;
            editing = null;
            chosen = true;
            if (code != 256) row.setting.bind(Keyboard.game);
            return true;
        }
        if (editing != null && editing.kind == Kind.KEY) {
            Row row = editing;
            if (code == 0) return true;
            // Shift, Ctrl and Alt wait for the key that comes with them. Let go alone, they are the key: see held().
            if (code != 256 && row.option != null && row.option.value.isJsonObject() && HELD.contains(code)) { holding = code; return true; }
            editing = null;
            if (code == 256) return true;
            chosen = code >= 32 && code < 97;
            if (row.own != null) row.own.press.accept(code);
            else bind(row.option, code);
            return true;
        }
        if (editing != null) {
            if (code == 257 || code == 256) finish();
            else words.key(Keyboard.letter, code);
            return true;
        }
        if (code == 256 && !search.focused()) {
            if (embedded) return false;
            close();
            return true;
        }
        if (!embedded && !searches() && search.text().isEmpty()) return true;
        if (Keyboard.letter != 0) search.focus(true);
        search.key(Keyboard.letter, code);
        SCROLL.reset();
        return true;
    }

    /** Whether the next key is meant for a setting. */
    static boolean waits() { return editing != null && editing.kind == Kind.KEY; }

    /** A mouse button can be a key too. True when it was taken for the one that is waited for. */
    static boolean mouse(int button) {
        if (editing == null || editing.kind != Kind.KEY || editing.setting == null) return false;
        Row row = editing;
        editing = null;
        Sounds.play("click");
        row.setting.bind(KeyBinds.mouse(button));
        return true;
    }

    private static final List<Integer> HELD = List.of(340, 341, 342);

    private static void bind(Option option, int code) {
        List<String> held = new ArrayList<>();
        if (option.value.isJsonObject()) for (int each : HELD) if (each != code && Mc.down(each)) held.add(Keys.name(each));
        holding = 0;
        String name = Keys.name(code);
        if (name != null) option.bind(name, held);
    }

    /** Every frame while a key is awaited. */
    private static void held() {
        if (holding == 0 || Mc.down(holding)) return;
        Row row = editing;
        editing = null;
        bind(row.option, holding);
    }

    private static void finish() {
        Row row = editing;
        editing = null;
        search.focus(false);
        if (row == null) return;
        holding = 0;
        if (row.kind == Kind.KEY) return;
        String value = words.text();
        words = new TextBox();
        if (row.setting != null) row.setting.write(value);
        else if (row.kind == Kind.COLOR) {
            String digits = value.replace("#", "").trim();
            if (digits.matches("[0-9a-fA-F]{6}")) digits = "FF" + digits;
            if (digits.matches("[0-9a-fA-F]{8}")) paint(row.option, (int) Long.parseLong(digits, 16));
        } else if (row.kind == Kind.SLIDER) {
            try { slide(row.option, Double.parseDouble(value.replace(',', '.').trim())); }
            catch (NumberFormatException notANumber) { /* The old value stays. */ }
        } else row.option.set(new JsonPrimitive(value), value);
    }

    private static Page.Action then(Page.Action action) { return button -> { finish(); Sounds.play("click"); action.run(button); }; }

    // ---- Rows from Lunar's settings ----

    private static List<Row> rows(String wanted) {
        if (embedded) return SettingsPage.rows();
        return wanted.isEmpty() ? rows(Search.of("")) : Search.rows(wanted, typed -> Search.sorted(rows(typed), Row::level, Row::rank));
    }

    private static List<Row> rows(Search wanted) {
        if (fixed != null) {
            List<Row> rows = new ArrayList<>(fixed);
            rows.removeIf(row -> !row.fits(wanted));
            return rows;
        }
        List<Row> rows = new ArrayList<>();
        List<Option> options = LunarMods.options(key);
        if (options != null && oneMap(key)) return minimap(options, wanted);
        if (options != null) for (Option option : options) add(rows, option, 0, wanted);
        if (mod != null) for (LunarMods.Mod child : mod.children) {
            List<Option> more = LunarMods.options(child.id);
            if (more == null || more.isEmpty()) continue;
            List<Row> below = new ArrayList<>();
            // The name of a part finds all of it.
            Search in = !wanted.empty() && wanted.fit(Search.MOD + child.id.toLowerCase(Locale.ROOT), child.name, "") != null ? Search.of("") : wanted;
            for (Option option : more) add(below, option, 0, in);
            if (below.isEmpty()) continue;
            rows.add(heading(child.name, child.id));
            if (!wanted.empty() || UNFOLDED.contains(child.id)) rows.addAll(below);
        }
        return rows;
    }

    // ---- The minimap, which is Lunar's mod with our map

    static boolean oneMap(String id) { return com.atw.modern.link.LunarMap.ID.equalsIgnoreCase(id) && com.atw.modern.link.LunarMap.linked(); }

    /** The page in order: a heading, a setting of ours by its name, or one of Lunar's by its id with the words 1.8.9 has for it. */
    private static final String[][] MINIMAP = {{"Map"}, {"Map style"}, {"Caves and rooms"}, {"mapShape", "Shape", "The big map is always round."}, {"rotateWithPlayer", "Turn with me", "Up is always where you look. When off, north stays at the top."},
            {"Zoom"}, {"Big map zoom"}, {"scale", "Size", ""}, {"Move the map"},
            {"On the map"}, {"showDistantWaypoints", "Far waypoints", "Waypoints beyond the map stay at its edge and point the way."}, {"compass", "Compass", ""}, {"compassColor", "Compass color", ""},
            {"showCoordinates", "Coordinates", ""}, {"showBiome", "Biome", ""}, {"showClock", "Time", ""}, {"border", "Border", ""}, {"borderColor", "Border color", ""},
            {"Keys"}, {"Big map"}, {"Pointer on the big map"}, {"Zoom in"}, {"Zoom out"}, {"Reset zoom"}};

    static List<Row> minimap(List<Option> options) { return minimap(options, Search.of("")); }

    /** Every setting of a mod, also those below a switch that is off. */
    static List<Row> all(List<Option> options) {
        List<Row> rows = new ArrayList<>();
        for (Option option : options) {
            if (option.hidden) continue;
            List<Row> made = new ArrayList<>();
            if (!option.type.equals("category")) add(made, option, 0, Search.of(""));
            if (!made.isEmpty()) rows.add(made.get(0));
            rows.addAll(all(option.children));
        }
        return rows;
    }

    /** Settings of Lunar's that its own drawing needed are left out: nothing would happen. */
    private static List<Row> minimap(List<Option> options, Search wanted) {
        Map<String, Row> ours = new java.util.HashMap<>();
        for (Row row : own(ModList.MINIMAP)) ours.put(row.name, row);
        List<Row> rows = new ArrayList<>();
        Row heading = null;
        for (String[] each : MINIMAP) {
            Row row = ours.get(each[0]);
            Option option = each.length == 1 ? null : find(options, each[0]);
            if (row == null && option == null) {
                if (each.length == 1) heading = heading(each[0], "");
                continue;
            }
            if (option != null) {
                List<Row> made = new ArrayList<>();
                add(made, option, 0, Search.of(""));
                if (made.isEmpty()) continue;
                row = made.get(0);
                row.name = each[1];
                row.text = each[2];
            }
            if (!row.fits(wanted)) continue;
            if (heading != null) rows.add(heading);
            heading = null;
            rows.add(row);
        }
        return rows;
    }

    private static Option find(List<Option> options, String id) {
        for (Option option : options) {
            if (option.id.equals(id)) return option;
            Option below = find(option.children, id);
            if (below != null) return below;
        }
        return null;
    }

    static Row heading(String name, String fold) {
        Row row = new Line();
        row.kind = Kind.HEADING;
        row.name = quiet(Surface.sentenceCase(name));
        row.text = fold;
        return row;
    }

    private static void add(List<Row> rows, Option option, int depth, Search wanted) {
        if (option.hidden) return;
        if (option.type.equals("category")) {
            List<Row> below = new ArrayList<>();
            for (Option child : option.children) add(below, child, depth, wanted);
            if (below.isEmpty()) return;
            rows.add(heading(option.name, ""));
            rows.addAll(below);
            return;
        }
        Row row = new Line();
        row.option = option;
        row.id = option.key.toLowerCase(Locale.ROOT) + "/" + option.id;
        row.name = Surface.quiet(Surface.sentenceCase(option.name));
        row.text = option.text;
        row.depth = depth;
        row.kind = switch (option.type) {
            case "checkbox" -> Kind.SWITCH;
            case "radio", "dropdown" -> Kind.CHOICE;
            case "slider" -> Kind.SLIDER;
            case "color_picker" -> Kind.COLOR;
            case "keybind" -> Kind.KEY;
            case "text" -> Kind.TEXT;
            case "button" -> Kind.BUTTON;
            default -> Kind.LUNAR;
        };
        List<Row> below = new ArrayList<>();
        // What belongs to a switch shows while it is on.
        if (row.kind != Kind.SWITCH || option.on() || !wanted.empty()) for (Option child : option.children) add(below, child, depth + 1, wanted);
        if (!row.fits(wanted) && below.isEmpty()) return;
        rows.add(row);
        rows.addAll(below);
    }

    private static float height(Row row) { return row.kind == Kind.HEADING ? TITLE : ROW + (open(row) ? PICKER : 0); }

    private static boolean open(Row row) { return picking != null && row.option != null && picking.option.id.equals(row.option.id) && picking.option.key.equals(row.option.key); }

    /** A page with only a few settings shows them all at once. */
    private static boolean searches() { return rows("").size() > FEW; }

    // ---- Drawing ----

    static void draw() {
        Page.area(Room.left, Room.top, Room.width, Room.end - Room.top, button -> finish());
        String wanted = wanted();
        List<Row> rows = rows(wanted);
        float total = 4 - GAP;
        for (Row row : rows) total += GAP + height(row);
        SCROLL.measure(total, Room.view);
        ended = total > Room.view && SCROLL.at() >= total - Room.view - 1;
        if (!embedded) bar(!wanted.isEmpty() || rows.size() > FEW);
        Page.clip(Room.start, Room.list, Room.right - Room.start, Room.view);
        float y = Room.list - SCROLL.at();
        for (Row row : rows) {
            float top = y;
            if (y < Room.end && y + height(row) > Room.list) Columns.also(wanted.isEmpty() || row.hit == null ? "" : row.hit.also(), () -> row(row, top));
            y += height(row) + GAP;
        }
        Page.unclip();
        SCROLL.bar( Room.list, Room.view);
        if (!embedded && about != null) ModSide.draw(icon, about);
        if (rows.isEmpty()) {
            String none = !embedded && fixed == null && LunarMods.options(key) == null ? "Loading..." : !wanted.isEmpty() ? "No matching settings" : "Nothing to set up";
            Page.text(none, Room.across() - Page.width(none, Type.ROW) / 2, 421, Type.ROW, Surface.QUIET);
        }
        if (!Mouse.isButtonDown(0)) letGo();
    }

    /** The slider is let go: what waited for that happens now. */
    private static void letGo() {
        Row row = sliding;
        sliding = null;
        if (row != null && row.setting != null) row.setting.slide(reached, true);
    }

    private static void bar(boolean searches) {
        ModAbout.bar(title, state, turn == null ? right() + 16 : right() - 66, button -> { Sounds.play("click"); close(); });
        if (turn != null) {
            boolean now = on.getAsBoolean();
            ModAbout.toggle(now, TOGGLE, then(button -> { Sounds.play("click"); turn.accept(!now); }));
        }
        if (searches) searchField(ModAbout.search(), ModAbout.ROOM);
    }

    static void searchField(float x, float room) {
        ModsWindow.searchIcon(x);
        Page.area(x - 6, Room.top, room + 38, Room.BAR, then(button -> search.focus(true)));
        if (search.text().isEmpty() && !search.focused()) Page.line(embedded ? "Search all settings..." : "Search options...", x + 34, Room.middle, Type.BAR, 0xFFACACB7);
        else search.draw(x + 34, Page.top(Room.middle, Type.BAR), room, Type.BAR, false);
    }

    /** left is where the words begin: at a card's edge above cards, at the names above settings. */
    static void heading(String text, float left, float y) { Columns.heading(text, left, y); }

    static void row(Row row, float y) {
        if (row.mod != null) { FoundMods.draw(row.mod, y, OptionRows::then); return; }
        float inset = 24 * row.depth, left = Room.start + inset;
        if (row.kind == Kind.HEADING) {
            if (row.text.isEmpty()) { heading(row.name, left + Columns.LEFT, y); return; }
            boolean unfolded = UNFOLDED.contains(row.text), hovered = Page.area(left, y, Math.min(400, Room.right - left), 28, then(button -> { if (!UNFOLDED.remove(row.text)) UNFOLDED.add(row.text); }));
            Page.text(row.name, left + Columns.LEFT + 28, y + 8, Type.NOTE, hovered ? Surface.LIT : Surface.QUIET);
            glyph(unfolded ? Icon.DOWN : Icon.RIGHT, left + Columns.LEFT - 2, y + 2, hovered);
            return;
        }
        Page.rect(left, y, Room.right - left, height(row), row.depth == 0 ? 0xFF343435 : 0xFF2E2E30);
        if (row.own != null) row.text = words(row.own);
        if (embedded || about == null) { if (Page.over(left, y, 420, ROW)) Page.tip(row.setting != null ? row.setting.text() : row.text); }
        else if (Page.over(left, y, Room.right - left, ROW)) ModSide.option(row.name, about.option(row.name, row.text));
        float free = switch (row.kind) {
            case SWITCH -> toggle(row, left, y);
            case CHOICE -> choice(row, y);
            case SLIDER -> slider(row, y);
            case COLOR -> color(row, left, y);
            case KEY -> key(row, y);
            case TEXT -> text(row, y);
            case PICK -> pick(row, left, y);
            case BUTTON -> row.setting != null ? button(row, y, row.setting.value(), row.setting::press) : row.press != null ? button(row, y, row.label, row.press) : button(row, y, "Do it", () -> row.option.press());
            // A kind of setting Lunar has added since: its name, until this page knows how to change it.
            default -> right();
        };
        if (row.option != null && row.kind != Kind.SWITCH && row.kind != Kind.BUTTON && row.kind != Kind.LUNAR && !row.option.plain)
            free = Columns.reset(free, y, then(button -> { row.option.reset(); picking = null; }));
        if (row.kind == Kind.KEY && row.option != null && row.option.clash && !same(editing, row)) free = Columns.note("Also used elsewhere", "In use", row.name, left, free, y, 0xFFFFB45E);
        if (row.setting != null) free = more(row, left, free, y);
        Columns.name(row.name, left, y, free);
        if (row.setting == null || row.setting.usable()) return;
        // It stays readable, and the click ends here.
        Page.rect(left, y, Room.right - left, ROW, 0x99343435);
        Page.area(left, y, Room.right - left, ROW, button -> finish());
    }

    /** Between the name of a setting and its control: what else there is to know, and the way back to how it was. */
    private static float more(Row row, float left, float free, float y) {
        Setting setting = row.setting;
        if (!setting.plain() && row.kind != Kind.SWITCH) free = Columns.reset(free, y, then(button -> setting.reset()));
        String note = setting.note(), clash = row.kind == Kind.KEY && !same(editing, row) ? setting.clash() : "";
        if (!clash.isEmpty()) note = "Also used elsewhere";
        if (note.isEmpty()) return free;
        float at = Columns.note(note, clash.isEmpty() ? note : "In use", row.name, left, free, y, clash.isEmpty() ? Surface.QUIET : 0xFFFFB45E);
        if (!clash.isEmpty() && Page.over(at, y, free - at, ROW)) Page.tip("Also used for " + clash + ".");
        return at;
    }

    /** "OFF" as "Off"; "AFK" and the like stay. */
    private static String value(Setting setting) {
        String value = setting.value();
        return value.equals("ON") || value.equals("OFF") ? Surface.sentenceCase(value) : quiet(value);
    }

    /** Minecraft's words come in the player's language, and other languages need their capitals. */
    private static String quiet(String words) { return Languages.english() ? Surface.quiet(words) : words; }

    private static void glyph(Icon icon, float x, float y, boolean bright) {
        Paint.begin();
        icon.draw(Paint.x(x), Paint.y(y), Icon.BOX * Paint.s, bright ? Surface.TEXT : Surface.QUIET, true);
        Paint.end();
    }

    /** One object per control for its hover fade; the rows themselves are built anew each frame. */
    private static String name(Row row, String what) { return ((row.setting != null ? row.setting.id : row.option == null ? row.name : row.option.key + row.option.id) + what).intern(); }

    // Each draws one control at the right end and returns where the free part of the row ends.

    private static float toggle(Row row, float left, float y) {
        boolean on = row.on(), hovered = Page.area(left, y, Room.left + Room.width - left, ROW, then(button -> row.flip()));
        Columns.toggle(right(), y, on, Surface.flip(name(row, "on"), on), hovered);
        return right() - Columns.SWITCH;
    }

    /** One of many: a click anywhere in the row takes it. */
    private static float pick(Row row, float left, float y) {
        Page.area(left, y, Room.right - left, ROW, then(button -> row.setting.press()));
        if (row.on()) {
            Paint.begin();
            Paint.outline(Paint.x(left), Paint.y(y), (Room.right - left) * Paint.s, ROW * Paint.s, Math.max(1, Math.round(2 * Paint.s)), 0xFF000000 | Theme.accent().middle);
            Paint.end();
            glyph(Icon.CHECK, right() - 24, y + 16, true);
        }
        String value = Page.fit(row.setting.value(), Type.ROW, 280);
        float x = right() - 44 - Page.wide(value, Type.ROW);
        Page.line(value, x, y + ROW / 2, Type.ROW, Surface.QUIET);
        return x;
    }

    private static float choice(Row row, float y) {
        if (row.setting != null) {
            arrow(Icon.LEFT, Columns.back(), y, name(row, "back"), then(button -> row.setting.step(-1)));
            arrow(Icon.RIGHT, Columns.next(), y, name(row, "next"), then(button -> row.setting.step(1)));
            return chosen(value(row.setting), y);
        }
        if (row.own != null) {
            arrow(Icon.LEFT, Columns.back(), y, name(row, "back"), then(button -> row.own.press.accept(-1)));
            arrow(Icon.RIGHT, Columns.next(), y, name(row, "next"), then(button -> row.own.press.accept(1)));
            return chosen(String.valueOf(row.own.get.get()), y);
        }
        List<Choice> choices = row.option.choices;
        int found = -1;
        for (int i = 0; i < choices.size(); i++) if (choices.get(i).id.equals(row.option.word())) found = i;
        int at = found, count = Math.max(1, choices.size());
        arrow(Icon.LEFT, Columns.back(), y, name(row, "back"), then(button -> pick(row, choices, (Math.max(at, 0) + count - 1) % count)));
        arrow(Icon.RIGHT, Columns.next(), y, name(row, "next"), then(button -> pick(row, choices, (at + 1) % count)));
        return chosen(at < 0 ? row.option.word() : Surface.sentenceCase(choices.get(at).name), y);
    }

    /** The choice between the two arrows. */
    private static float chosen(String value, float y) {
        String shown = Page.fit(value, Type.ROW, 212);
        Page.line(shown, Columns.chosen() - Page.wide(shown, Type.ROW) / 2, y + ROW / 2, Type.ROW, Surface.TEXT);
        if (!shown.equals(value) && Page.over(Columns.back() + 36, y, 228, ROW)) Page.tip(value);
        return Columns.back();
    }

    private static void pick(Row row, List<Choice> choices, int index) {
        if (choices.isEmpty()) return;
        String id = choices.get(index).id;
        row.option.set(new JsonPrimitive(id), id);
    }

    private static void arrow(Icon icon, float x, float y, Object key, Page.Action action) {
        boolean hovered = Page.area(x, y + Columns.ABOVE, 36, Columns.BUTTON_HIGH, action);
        Surface.iconButton(icon, Paint.x(x), Paint.y(y + Columns.ABOVE), 36 * Paint.s, Columns.BUTTON_HIGH * Paint.s, key, hovered);
    }

    // ---- Sliders ----

    private static boolean whole(Option option) { return !option.kind.equals("Float") && !option.kind.equals("Double"); }

    private static void slide(Option option, double value) {
        value = Math.max(option.min, Math.min(option.max, value));
        value = whole(option) ? Math.round(value) : Math.round(value * 100) / 100.0;
        if (value == option.number()) return;
        String text = whole(option) ? String.valueOf((long) value) : String.valueOf(value);
        option.set(whole(option) ? new JsonPrimitive((long) value) : new JsonPrimitive(value), text);
    }

    /** The handle stays inside the groove, so that it ends where the switches do. */
    private static final float HALF = Columns.KNOB / 2;
    /** Where the track of the slider in the hand begins. It stays there, or the handle would run away from the pointer. */
    private static float heldFrom;

    private static float from(Row row, String value) { return same(sliding, row) ? heldFrom : Columns.slider(name(row, "track"), row.name, Room.start + 24 * row.depth, value, right()); }

    private static float slider(Row row, Setting setting, float y) {
        String value = value(setting);
        float from = from(row, value), width = right() - from, inner = width - 2 * HALF;
        if (same(sliding, row) && Mouse.isButtonDown(0)) setting.slide(reached = share(from + HALF, inner), false);
        Page.area(from - 14, y + 8, width + 28, ROW - 16, then(button -> {
            sliding = row;
            heldFrom = from;
            reached = share(from + HALF, inner);
        }));
        Columns.track(from, right(), y, setting.share(), same(sliding, row));
        return Columns.value(name(row, "track"), value(setting), from, y, Surface.TEXT);
    }

    private static float slider(Row row, float y) {
        if (row.setting != null) return slider(row, row.setting, y);
        Option option = row.option;
        boolean typing = same(editing, row);
        String value = whole(option) ? String.valueOf(Math.round(option.number())) : String.format(Locale.ROOT, "%.2f", option.number()).replaceFirst("\\.?0+$", "");
        float from = from(row, value), width = right() - from, inner = width - 2 * HALF;
        if (same(sliding, row)) slide(option, option.min + (option.max - option.min) * share(from + HALF, inner));
        Page.area(from - 14, y + 8, width + 28, ROW - 16, then(button -> { sliding = row; heldFrom = from; }));
        Columns.track(from, right(), y, (option.number() - option.min) / Math.max(1e-9, option.max - option.min), same(sliding, row));
        boolean over = Page.area(from - 100, y + 8, 82, 41, typing ? button -> words.focus(true) : then(button -> { editing = row; words = new TextBox(); words.focus(true); }));
        if (over && !typing) Page.tip("Type a number");
        if (!typing) return Columns.value(name(row, "track"), value, from, y, over ? Surface.LIT : Surface.TEXT);
        words.draw(from - 94, Page.top(y + ROW / 2, Type.ROW), 80, Type.ROW, false);
        return from - 100;
    }

    private static double share(float from, float width) {
        return Math.max(0, Math.min(1, (Paint.design(Page.mouseX, true) - from) / width));
    }

    /** colors run along the track from left to right, or null for a plain one. */
    private static void track(float x, float middle, float width, double at, int[] colors) {
        float s = Paint.s;
        Paint.begin();
        Paint.rect(Paint.x(x), Paint.y(middle) - 6 * s, width * s, 12 * s, 0xFF222329);
        if (colors == null) Paint.rect(Paint.x(x), Paint.y(middle) - 6 * s, width * s, 2 * s, 0x52121317);
        else for (int i = 0; i < colors.length; i++) Paint.rect(Paint.loose(x + width * i / colors.length), Paint.y(middle) - 6 * s, width * s / colors.length + 1, 12 * s, colors[i]);
        Paint.end();
        Surface.raised(Paint.x(x) + (float) Math.max(0, Math.min(1, at)) * width * s - 14 * s, Paint.y(middle) - 12 * s, 28 * s, 22 * s, Surface.Size.SWITCH, Theme.accent(), 0, false, true);
    }

    // ---- Colors ----

    /** The page writes colors as #aarrggbb. */
    private static int argb(Option option) {
        String word = option.word().replace("#", "");
        try { return (int) Long.parseLong(word, word.length() > 6 || !word.startsWith("-") ? 16 : 10); }
        catch (NumberFormatException unusual) { return -1; }
    }

    private static void paint(Option option, int argb) {
        String code = String.format("#%08x", argb);
        option.set(new JsonPrimitive(code), code);
    }

    private static float color(Row row, float left, float y) {
        Option option = row.option;
        int value = argb(option);
        boolean open = open(row), typing = same(editing, row);
        boolean lit = Page.area(left, y, Room.left + Room.width - left, ROW, then(button -> picking = open ? null : row));
        String code = String.format("#%08X", value);
        float text = right() - 64 - Page.width("#DDDDDDDD", Type.ROW);
        Page.rect(text - 40, y + 14, 28, 28, 0xFF19191D);
        Page.rect(text - 36, y + 18, 20, 20, 0xFF000000 | value);
        boolean over = Page.area(text - 8, y + 8, 150, 41, typing ? button -> words.focus(true) : then(button -> { editing = row; words = new TextBox(); words.focus(true); }));
        if (typing) words.draw(text, Page.top(y + ROW / 2, Type.ROW), right() - 26 - text, Type.ROW, false);
        else Page.line(code, text, y + ROW / 2, Type.ROW, over ? Surface.LIT : Surface.TEXT);
        if (over && !typing) Page.tip("Type a color");
        glyph(open ? Icon.UP : Icon.DOWN, right() - 24, y + 16, lit);
        if (open) picker(row, left, y + ROW, value);
        return text - 44;
    }

    private static final String[] PARTS = {"Color", "Strength", "Brightness", "Opacity"};
    private static float hue;

    private static void picker(Row row, float left, float y, int value) {
        // Takes the clicks between the sliders.
        Page.area(left, y, Room.left + Room.width - left, PICKER, button -> finish());
        float[] hsb = Color.RGBtoHSB(value >> 16 & 255, value >> 8 & 255, value & 255, null);
        // Grey has no hue of its own; the last one chosen stays under the pointer.
        if (hsb[1] < 0.004f || hsb[2] < 0.004f) hsb[0] = hue;
        else if (sliding == null || part != 0) hue = hsb[0];
        float[] at = {hsb[0], hsb[1], hsb[2], (value >>> 24) / 255f};
        float from = left + 170, width = right() - from;
        for (int i = 0; i < 4; i++) {
            int index = i;
            float line = y + 14 + 38 * i;
            Page.line(PARTS[i], left + 20, line + 8, Type.ROW, Surface.QUIET);
            Page.area(from - 14, line - 8, width + 28, 34, then(button -> { sliding = row; part = index; }));
            if (same(sliding, row) && part == i) {
                at[i] = (float) share(from, width);
                if (i == 0) hue = at[0];
                int next = Color.HSBtoRGB(at[0], at[1], at[2]) & 0xFFFFFF | Math.round(at[3] * 255) << 24;
                if (next != value) paint(row.option, next);
            }
            int[] colors = new int[48];
            for (int c = 0; c < colors.length; c++) {
                float t = c / 47f;
                colors[c] = i == 0 ? Color.HSBtoRGB(t, 1, 1) : i == 1 ? Color.HSBtoRGB(at[0], t, at[2]) : i == 2 ? Color.HSBtoRGB(at[0], at[1], t) : Paint.mix(0xFF222329, 0xFF000000 | value, t);
            }
            track(from, line + 8, width, at[i], colors);
        }
    }

    // ---- Keys, words and buttons ----

    static String keys(String label) {
        StringBuilder out = new StringBuilder();
        for (String key : label.replace("KEY_", "").split(" \\+ ")) {
            String name = KEYS.get(key.toUpperCase(Locale.ROOT));
            if (name == null) name = key.length() < 3 || key.matches("(?i)f\\d+") ? key.toUpperCase(Locale.ROOT) : Character.toUpperCase(key.charAt(0)) + key.substring(1).toLowerCase(Locale.ROOT).replace('_', ' ');
            out.append(out.length() == 0 ? "" : " + ").append(name);
        }
        return out.toString();
    }

    /** Lunar's key for its menu, which opens ours. */
    static String menuKey() {
        Option option = LunarMods.menuKey();
        return option == null ? "R Shift" : keys(shown(option));
    }

    private static String shown(Option option) {
        if (!option.value.isJsonObject()) return option.word();
        JsonObject key = option.value.getAsJsonObject();
        StringBuilder out = new StringBuilder();
        for (String held : new String[]{"control", "shift", "alt"}) if (key.has(held) && key.get(held).getAsBoolean()) out.append(held.equals("control") ? "Ctrl" : held).append(" + ");
        return out + (key.has("value") ? key.get("value").getAsString() : "NONE");
    }

    /** Whether both are the same setting. The rows and options are read anew whenever Lunar answers, also in the middle of a drag. */
    private static boolean same(Row a, Row b) { return a != null && a.name.equals(b.name) && a.own == b.own && a.setting == b.setting && (a.option == null ? b.option == null : b.option != null && a.option.id.equals(b.option.id) && a.option.key.equals(b.option.key)); }

    private static float key(Row row, float y) {
        if (same(editing, row)) held();
        boolean waiting = same(editing, row);
        String label = waiting ? "Press a key" : row.setting != null ? row.setting.value() : keys(row.own != null ? String.valueOf(row.own.get.get()) : shown(row.option));
        Columns.button(label, y, waiting, name(row, "key"), button -> {
            boolean was = waiting;
            finish();
            Sounds.play("click");
            if (was) return;
            if (button == 1) {
                if (row.setting != null) row.setting.bind(null);
                else if (row.own != null) row.own.press.accept(0);
                else row.option.bind("NONE", List.of());
                return;
            }
            editing = row;
        });
        if (Columns.overButton(y)) Page.tip(waiting ? "Esc cancels" : "Right-click to clear");
        return right() - Columns.BUTTON;
    }

    private static float text(Row row, float y) {
        boolean typing = same(editing, row);
        String now = row.setting != null ? row.setting.value() : row.option.word(), hint = row.setting != null ? row.setting.hint() : "Type here";
        Page.rect(right() - 340, y + 8, 340, 40, 0xFF222329);
        Page.rect(right() - 340, y + 8, 340, 2, 0x52121317);
        Page.area(right() - 340, y + 8, 340, 41, button -> {
            if (typing) { words.focus(true); return; }
            finish();
            editing = row;
            words = new TextBox();
            words.set(now);
            words.focus(true);
        });
        if (typing) words.draw(right() - 326, Page.top(y + ROW / 2, Type.ROW), 300, Type.ROW, false);
        else Page.line(Page.fit(now.isEmpty() ? hint : now, Type.ROW, 310), right() - 326, y + ROW / 2, Type.ROW, now.isEmpty() ? Surface.OFF : Surface.TEXT);
        return right() - 340;
    }

    private static float button(Row row, float y, String label, Runnable press) {
        Columns.button(label, y, false, name(row, "press"), then(button -> press.run()));
        return right() - Columns.BUTTON;
    }
}
