package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * One Lunar mod's options as the design's rows, and Lunar's own settings for {@link SettingsPage}. Every option Lunar offers is a row.
 * The common kinds are drawn here; rarer ones, such as the color picker, draw themselves inside one.
 */
public final class OptionsPage {
    static final float GAP = 8, ROW = Columns.ROW;

    private static float right() { return Columns.right(); }

    /** A page with no more settings than this shows them all at once and needs no search. */
    static final int FEW = 5;
    private static final Scroll SCROLL = new Scroll();
    private static final Map<Class<?>, Kind> KINDS = new HashMap<>();
    /** Lunar keeps one object per option and per part; the hover fades need their own. */
    private static final Map<Object, Object> KEYS = new WeakHashMap<>();
    private static final Map<String, String> KEY_NAMES = Map.ofEntries(Map.entry("RSHIFT", "Right Shift"), Map.entry("LSHIFT", "Left Shift"), Map.entry("LCONTROL", "Left Ctrl"), Map.entry("RCONTROL", "Right Ctrl"),
            Map.entry("LMENU", "Left Alt"), Map.entry("RMENU", "Right Alt"), Map.entry("CTRL", "Ctrl"), Map.entry("RETURN", "Enter"), Map.entry("BACK", "Backspace"), Map.entry("CAPITAL", "Caps Lock"),
            Map.entry("PRIOR", "Page Up"), Map.entry("NEXT", "Page Down"), Map.entry("GRAVE", "`"), Map.entry("EQUALS", "="), Map.entry("MINUS", "-"), Map.entry("BACKSLASH", "\\"), Map.entry("SLASH", "/"), Map.entry("PERIOD", "."), Map.entry("COMMA", ","), Map.entry("SEMICOLON", ";"), Map.entry("APOSTROPHE", "'"),
            Map.entry("LBRACKET", "["), Map.entry("RBRACKET", "]"), Map.entry("LMETA", "Left Win"), Map.entry("RMETA", "Right Win"));
    private static List<Row> rows = new ArrayList<>();
    private static Object pressed;
    private static ModAbout about;
    private static Object aboutFor;
    private static String aboutId, aboutName;

    enum Kind { TITLE, FOLD, SWITCH, PART, PARENT, SLIDER, CHOICE, KEY, COLOR, OWN }

    /** id is the mod's and the option's, hit what a search said about it, or null. */
    record Row(Object component, Kind kind, String id, String text, int depth, float height, Search.Hit hit) {
        boolean heading() { return kind == Kind.TITLE || kind == Kind.FOLD; }

        int rank() { return hit == null || heading() ? Integer.MAX_VALUE : hit.rank(); }
    }

    private OptionsPage() {}

    static void reset() {
        SCROLL.reset();
        ModSide.reset();
        rows = new ArrayList<>();
        pressed = null;
    }

    static boolean wheel(int amount) {
        SCROLL.wheel(amount);
        return true;
    }

    /** A mod's page. Waypoints and staff tools keep Lunar's own arrangement. */
    static void draw(Object window, Object page, Object matrix) {
        if (!Lunar.is(page, MOD_PAGE)) { lunarPage(page, matrix); return; }
        ShaderPictures.frame();
        Object field = Lunar.get(page, MOD_PAGE_SEARCH);
        String wanted = Lunar.<String>call(field, "getText").trim();
        // Lunar adds and removes options here as others change.
        Lunar.bounds(page, 0, 0, 500, 300);
        about(page);
        rows = Search.rows(wanted, search -> Search.sorted(rows(Lunar.<List<Object>>get(page, PAGE_OPTIONS), search, aboutId), row -> row.heading() ? 0 : 1 + row.depth, Row::rank));
        float total = -GAP;
        for (Row row : rows) total += row.height + GAP;
        SCROLL.measure(total + 4, Room.view);
        modBar(page, !wanted.isEmpty() || rows.size() > FEW);
        Page.clip(Room.start, Room.list, Room.right - Room.start, Room.view);
        float y = Room.list - SCROLL.at();
        for (Row row : rows) {
            // Rows out of view still need a place, because Lunar asks each option where it is.
            boolean visible = y < Room.end && y + row.height > Room.list;
            float top = y;
            String[] said = new String[1];
            Columns.also(row.hit == null ? "" : row.hit.also(), () -> said[0] = row(row, top, visible, matrix));
            String words = said[0];
            if (words != null) ModSide.option(row.text, about.option(row.text, words));
            y += row.height + GAP;
        }
        Page.unclip();
        SCROLL.bar( Room.list, Room.view);
        ModSide.draw(aboutId, about);
        String none = wanted.isEmpty() ? "Nothing to set up" : "No matching settings";
        if (rows.isEmpty()) Page.text(none, Room.across() - Page.width(none, Type.ROW) / 2, 421, Type.ROW, Surface.QUIET);
    }

    // ---- For the Settings tab ----

    /** The rows of some of Lunar's options as they are now: those that open have theirs below them. */
    static List<Row> rows(List<Object> components, Search wanted) { return rows(components, wanted, "general"); }

    /** of is the id of the mod they belong to. */
    static List<Row> rows(List<Object> components, Search wanted, String of) {
        List<Row> before = rows;
        rows = new ArrayList<>();
        try {
            collect(components, 0, wanted, of);
            return rows;
        } finally { rows = before; }
    }

    /** Every setting of a mod with its option, also in groups that are closed; for the search. */
    static void inside(List<Object> components, String of, java.util.function.BiConsumer<Row, Object> each) {
        for (Row row : rows(components, Search.of(""), of)) {
            boolean part = row.kind == Kind.PART;
            if (!row.heading() && !part) each.accept(row, option(row.component));
            if (part || (row.kind == Kind.PARENT || row.kind == Kind.FOLD) && !open(row.component, row.kind))
                inside(Lunar.<List<Object>>call(row.component, GROUP_CHILDREN), part ? row.id : of, each);
        }
    }

    /** The rows on screen, which clicks beside them have to reach too. */
    static void use(List<Row> shown) { rows = shown; }

    /** The option that got the last click, until the button is let go. */
    static Object pressed() { return pressed; }

    /** True while the number of a slider is being typed. */
    static boolean typing() {
        for (Row row : rows) if (row.kind == Kind.SLIDER && Lunar.<Boolean>call(Lunar.<Object>get(row.component, SLIDER_FIELD), "isActive")) return true;
        return false;
    }

    static String title(Object section) { return name(section, Kind.TITLE); }

    static String name(Object component) { return name(component, kind(component)); }

    /** Lunar has this switch only as a button on its mods page. It belongs beside the sorting order. */
    static void addCompactList(Object page, List<Object> group) {
        Object menu = ModsPage.menuSettings(), compact = Lunar.call(menu, MENU_COMPACT), sort = Lunar.call(menu, MENU_SORT);
        int after = -1;
        for (int i = 0; i < group.size(); i++) {
            Object option = option(group.get(i));
            if (option == compact) return;
            if (option == sort) after = i;
        }
        if (after >= 0) group.add(after + 1, Lunar.call(compact, OPTION_COMPONENT, page));
    }

    // ---- The bar above the list ----

    private static void modBar(Object page, boolean searches) {
        Object mod = Lunar.<Object>get(page, MOD_PAGE_MOD), toggle = Lunar.call(mod, MOD_SWITCH);
        boolean movable = Lunar.<Boolean>get(page, MOD_PAGE_HAS_POSITION), locked = !((java.util.Optional<?>) Lunar.call(mod, MOD_LOCKED)).isEmpty(), on = Lunar.<Boolean>call(toggle, "get");
        Object field = Lunar.get(page, MOD_PAGE_SEARCH);
        float end = movable ? right() - 162 : right() - 114;
        ModAbout.bar(aboutName, locked ? "Locked by server" : "", end, button -> ModsWindow.showMods());
        ModAbout.toggle(on, toggle, button -> { if (!locked) Lunar.call(toggle, VALUE_SET, !on); });
        Page.icon(Icon.RESET, right() - 114, Room.middle - 22, 44, "Reset to defaults", button -> Lunar.call(Lunar.<Object>get(page, MOD_PAGE_RESET), PRESS, 0f, 0f, 0));
        if (movable) Page.icon(Icon.MOVE, right() - 162, Room.middle - 22, 44, "Reset position", button -> Lunar.call(Lunar.<Object>get(page, MOD_PAGE_RECENTER), PRESS, 0f, 0f, 0));
        if (searches) ModsWindow.search(field, "Search options...", ModAbout.search(), ModAbout.ROOM);
    }

    /** Waypoints and staff tools, inside the same frame. */
    private static void lunarPage(Object page, Object matrix) {
        Page.rect(Room.left, Room.top, Room.width, Room.BAR, 0xFF1B1B1E);
        Page.icon(Icon.LEFT, Room.left + Room.INSET - 16, Room.middle - 22, 44, "All settings", button -> ModsWindow.showSettings());
        Page.line(Lunar.is(page, WAYPOINTS_PAGE) ? "Waypoints on this server" : "Staff tools", Room.left + Room.INSET + 34, Room.middle, Type.ROW, Surface.TEXT);
        float cell = ModsWindow.cell(), s = Paint.s;
        Lunar.bounds(page, Paint.x(Room.left + 8) / cell, Paint.y(Room.list + 2) / cell, (Room.width - 16) * s / cell, (Room.view - 6) * s / cell);
        float x = Page.mouseX / cell, y = Page.mouseY / cell;
        ModsWindow.inLunarUnits(() -> Lunar.call(page, DRAW, matrix, x, y, true));
        Page.area(Room.left, Room.list - 6, Room.width + 12, Room.view + 12, button -> Lunar.call(page, PRESS, x, y, button));
    }

    // ---- Which rows there are ----

    private static Kind kind(Object component) {
        return KINDS.computeIfAbsent(component.getClass(), ignored -> {
            if (Lunar.is(component, SECTION) || Lunar.is(component, SECTION_GROUP)) return Kind.TITLE;
            if (Lunar.is(component, FOLD_OPTION)) return Kind.FOLD;
            if (Lunar.is(component, PART_OPTION)) return Kind.PART;
            if (Lunar.is(component, PARENT_OPTION)) return Kind.PARENT;
            if (Lunar.is(component, SWITCH_OPTION) || Lunar.is(component, CHECK_OPTION) || Lunar.is(component, SMALL_CHECK_OPTION)) return Kind.SWITCH;
            if (Lunar.is(component, SLIDER_OPTION)) return Kind.SLIDER;
            if (Lunar.is(component, CHOICE_OPTION) || Lunar.is(component, SHORT_CHOICE_OPTION) || Lunar.is(component, LIST_OPTION)) return Kind.CHOICE;
            if (component.getClass() == Lunar.type(component, COLOR_OPTION) || Lunar.is(component, APPLY_ALL_COLOR)) return Kind.COLOR;
            if (Lunar.is(component, KEY_OPTION) || Lunar.is(component, SHORTCUT_OPTION)) return Kind.KEY;
            return Kind.OWN;
        });
    }

    static Object option(Object component) { return Lunar.call(component, "getOption"); }

    private static boolean on(Object component) { return Boolean.TRUE.equals(Lunar.call(option(component), "get")); }

    private static void collect(List<Object> components, int depth, Search wanted, String of) {
        for (Object component : ModsWindow.list(components)) {
            Object option = option(component);
            if (Boolean.TRUE.equals(Lunar.call(option, VALUE_HIDDEN))) continue;
            Kind kind = kind(component);
            String name = name(component, kind);
            boolean titled = kind == Kind.TITLE || kind == Kind.FOLD, group = titled || kind == Kind.PART || kind == Kind.PARENT;
            String id = kind == Kind.PART ? ModsPage.id(Lunar.call(Lunar.<Object>get(component, PART_MOD), MOD_DETAILS)) : of + "/" + Lunar.<String>call(option, "getId");
            if (Offered.out(id)) continue;
            Search.Hit hit = wanted.empty() || titled ? null : wanted.fit(kind == Kind.PART ? Search.MOD + id : id, name, description(component, kind));
            boolean found = wanted.empty() || hit != null;
            int before = rows.size();
            if (titled ? wanted.empty() || Lunar.is(component, SECTION_GROUP) || kind == Kind.FOLD : found)
                rows.add(new Row(component, kind, id, name, depth, titled ? 28 : height(component, kind), hit));
            int own = rows.size();
            if (group && !Lunar.is(component, SECTION) && (open(component, kind) || !wanted.empty()))
                collect(Lunar.<List<Object>>call(component, GROUP_CHILDREN), kind == Kind.TITLE ? depth : depth + 1, found ? Search.of("") : wanted, kind == Kind.PART ? id : of);
            // A heading with nothing under it says nothing.
            if (titled && own > before && rows.size() == own && !wanted.empty()) rows.remove(before);
        }
        while (!rows.isEmpty() && rows.get(rows.size() - 1).kind == Kind.TITLE) rows.remove(rows.size() - 1);
    }

    private static boolean open(Object component, Kind kind) {
        return kind == Kind.TITLE || kind == Kind.FOLD && on(component) || kind == Kind.PART && Lunar.<Boolean>get(component, PART_OPEN)
                || kind == Kind.PARENT && Lunar.<Boolean>get(component, PARENT_OPEN);
    }

    private static String name(Object component, Kind kind) {
        if (kind == Kind.PART) return Lunar.call(Lunar.call(Lunar.<Object>get(component, PART_MOD), MOD_DETAILS), "getName");
        Object option = option(component);
        if (option == Lunar.call(ModsPage.menuSettings(), MENU_COMPACT)) return "Compact mod list";
        String name = Surface.quiet(Surface.sentenceCase(kind == Kind.TITLE ? Lunar.call(option, SECTION_TITLE) : Lunar.<String>call(option, "getName")));
        name = kind == Kind.TITLE ? Offered.plain(name) : Offered.name(Lunar.call(option, "getId"), name);
        return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /** Lunar returns the key itself when there is no text for it. */
    static String description(Object component, Kind kind) {
        String key = "description", text;
        if (kind == Kind.PART) text = Lunar.call(Lunar.call(Lunar.<Object>get(component, PART_MOD), MOD_DETAILS), "getDescription");
        else {
            Object option = option(component);
            key = Lunar.<String>call(option, "getId") + "Description";
            text = Lunar.call(option, TRANSLATE, key, new Object[0]);
        }
        text = text == null || text.equals(key) ? "" : text;
        return kind == Kind.PART ? Offered.plain(text) : Offered.text(Lunar.call(option(component), "getId"), text);
    }

    private static float height(Object component, Kind kind) {
        return kind != Kind.OWN && kind != Kind.COLOR ? ROW : Math.max(ROW, Lunar.<Float>call(component, "getHeight") * 2 + 29);
    }

    /** What the mod is and who made it, above its options. */
    private static void about(Object page) {
        Object mod = Lunar.<Object>get(page, MOD_PAGE_MOD);
        if (mod == aboutFor) return;
        Object details = Lunar.call(mod, MOD_DETAILS);
        aboutId = ModsPage.id(details);
        aboutName = Lunar.call(details, "getName");
        about = ModsPage.lunar(aboutId, aboutName, details);
        aboutFor = mod;
    }

    // ---- Drawing a row ----

    private static Object key(Object component) { return KEYS.computeIfAbsent(component, ignored -> new Object()); }

    /** Returns what the option says it does while the pointer is on its row, else null. */
    static String row(Row row, float y, boolean visible, Object matrix) {
        Object component = row.component;
        float inset = 24 * row.depth, left = Room.start + inset;
        if (row.kind == Kind.TITLE) {
            place(component, left, y, right() - left);
            if (visible) heading(row.text, left + Columns.LEFT, y);
            return null;
        }
        if (row.kind == Kind.FOLD) {
            place(component, left, y, right() - left);
            if (visible) fold(row.text, on(component), left, y, button -> press(component, 5, 5, button));
            return null;
        }
        boolean hovered = visible && Page.over(left, y, Room.right - left, row.height);
        if (visible) Page.rect(left, y, Room.right - left, row.height, row.depth == 0 ? 0xFF343435 : 0xFF2E2E30);
        switch (row.kind) {
            case SWITCH: toggle(row, left, y, visible); break;
            case PART: case PARENT: group(row, left, y, visible); break;
            case CHOICE: choice(row, left, y, visible); break;
            case SLIDER: slider(row, left, y, visible, matrix); break;
            case COLOR: color(row, left, y, visible, hovered, matrix); break;
            case KEY: key(row, left, y, visible, matrix); break;
            default: own(row, left, y, visible, hovered, matrix);
        }
        return hovered ? description(component, row.kind) : null;
    }

    /** Lunar's option sits in the middle of its row, in the units its own controls use. */
    private static void place(Object component, float x, float y, float width) {
        float cell = ModsWindow.cell();
        Lunar.call(component, OPTION_BOUNDS, Paint.x(x) / cell, Paint.y(y) / cell, width * Paint.s / cell);
    }

    /** offsets are Lunar units inside the option, chosen to hit the part that does the job. */
    private static void press(Object component, float across, float down, int button) {
        Lunar.call(component, PRESS, Lunar.x(component) + across, Lunar.y(component) + down, button);
        pressed = component;
    }

    // The pieces of a row; AtwModPage builds its own rows from the same ones.

    /** left is where the words begin: at a card's edge above cards, at the names above settings. */
    static void heading(String text, float left, float y) { Columns.heading(text, left, y); }

    static void fold(String text, boolean open, float left, float y, Page.Action action) {
        boolean hovered = Page.area(left, y, Math.min(400, Room.right - left), 28, action);
        Page.text(text, left + Columns.LEFT + 28, y + 8, Type.NOTE, hovered ? Surface.LIT : Surface.QUIET);
        glyph(open ? Icon.DOWN : Icon.RIGHT, left + Columns.LEFT - 2, y + 2, hovered);
    }

    /** end is where the controls begin. */
    static void title(String text, float left, float y, float end) { Columns.name(text, left, y, end); }

    static void glyph(Icon icon, float x, float y, boolean bright) {
        Paint.begin();
        icon.draw(Paint.x(x), Paint.y(y), Icon.BOX * Paint.s, bright ? Surface.TEXT : Surface.QUIET, true);
        Paint.end();
    }

    private static void toggle(Row row, float left, float y, boolean visible) {
        Object component = row.component;
        place(component, left + 20, y + 14, right() - left - 20);
        if (!visible) return;
        boolean hovered = Page.area(left, y, Room.left + Room.width - left, row.height, button -> {
            press(component, 5, 5, button);
            Object menu = ModsPage.menuSettings();
            if (option(component) == Lunar.call(menu, MENU_COMPACT)) Lunar.call(menu, SAVE);
        }), on = on(component);
        float end = end(component);
        if (applies(component)) apply(component, y);
        title(row.text, left, y, end - Columns.SWITCH);
        Columns.toggle(end, y, on, Surface.flip(key(component), on), hovered);
    }

    /** Lunar has a few settings whose value goes to all mods at the press of a button, which is a part of the row. */
    private static boolean applies(Object component) { return Lunar.is(component, APPLY_ALL_SWITCH) || Lunar.is(component, APPLY_ALL_SLIDER) || Lunar.is(component, APPLY_ALL_COLOR); }

    private static float end(Object component) { return applies(component) ? Columns.beforeApply() : right(); }

    private static Object applied;
    private static long appliedAt;

    private static void apply(Object component, float y) {
        Object set = Lunar.get(component, Lunar.is(component, APPLY_ALL_SWITCH) ? APPLY_SWITCH_ACTION : Lunar.is(component, APPLY_ALL_SLIDER) ? APPLY_SLIDER_ACTION : APPLY_COLOR_ACTION);
        boolean done = applied == component && System.nanoTime() - appliedAt < 1_500_000_000L;
        Columns.apply(done ? "Done" : "Apply", y, set, button -> {
            Lunar.call(set, "accept", 0f, 0f, button);
            applied = component;
            appliedAt = System.nanoTime();
        });
    }

    /** A switch with options of its own underneath. */
    private static void group(Row row, float left, float y, boolean visible) {
        Object component = row.component;
        place(component, left + 20, y + 14, right() - left - 20);
        if (!visible) return;
        boolean more = !Lunar.<List<Object>>call(component, GROUP_CHILDREN).isEmpty(), open = open(component, row.kind);
        boolean hovered = Page.area(left, y, Columns.right() - 72 - left, row.height, button -> press(component, more ? 60 : 5, 5, button));
        boolean overSwitch = Page.area(Columns.right() - 72, y, 92, row.height, button -> press(component, 5, 5, button)), on = on(component);
        title(row.text, left, y, right() - 100);
        if (more) glyph(open ? Icon.DOWN : Icon.GEAR, right() - 100, y + 16, hovered);
        Columns.toggle(right(), y, on, Surface.flip(key(component), on), overSwitch);
    }

    private static void choice(Row row, float left, float y, boolean visible) {
        Object component = row.component, back = Lunar.part(component, ARROW, 0), next = Lunar.part(component, ARROW, 1);
        place(component, left + 20, y + 14, right() - left - 20);
        if (!visible) return;
        title(row.text, left, y, Columns.back() - Columns.RESET - 4);
        arrow(Icon.LEFT, Columns.back(), y, back, button -> { Lunar.call(back, PRESS, 0f, 0f, 0); });
        arrow(Icon.RIGHT, Columns.next(), y, next, button -> { Lunar.call(next, PRESS, 0f, 0f, 0); });
        String value = String.valueOf(Lunar.<Object>call(option(component), "get"));
        chosen(Offered.plain(Surface.sentenceCase(value)), y);
        reset(row, Columns.back(), y);
    }

    /** The choice between the two arrows. */
    static void chosen(String value, float y) {
        String shown = Page.fit(value, Type.ROW, 212);
        Page.line(shown, Columns.chosen() - Page.wide(shown, Type.ROW) / 2, y + ROW / 2, Type.ROW, Surface.TEXT);
        if (!shown.equals(value) && Page.over(Columns.back() + 36, y, 228, ROW)) Page.tip(value);
    }

    static void arrow(Icon icon, float x, float y, Object key, Page.Action action) {
        boolean hovered = Page.area(x, y + Columns.ABOVE, 36, Columns.BUTTON_HIGH, action);
        Surface.iconButton(icon, Paint.x(x), Paint.y(y + Columns.ABOVE), 36 * Paint.s, Columns.BUTTON_HIGH * Paint.s, key, hovered);
    }

    /** In front of the part that begins at free. Its place stays empty when there is nothing to reset. */
    private static void reset(Row row, float free, float y) {
        Object component = row.component, reset = Lunar.part(component, RESET, 0);
        if (reset != null && !Lunar.<Boolean>call(option(component), "isDefault")) Columns.reset(free, y, button -> { Lunar.call(reset, PRESS, 0f, 0f, 0); });
    }

    /** Lunar's slider moves while it draws, so it draws; {@link #track} and {@link #knob} give it the design's look. */
    private static void slider(Row row, float left, float y, boolean visible, Object matrix) {
        Object component = row.component, field = Lunar.get(component, SLIDER_FIELD);
        float cell = ModsWindow.cell(), x = Page.mouseX / cell, my = Page.mouseY / cell;
        boolean applies = applies(component), typing = Lunar.<Boolean>call(field, "isActive");
        String words = Lunar.call(option(component), "getValueAsString");
        float end = end(component), before = begun(component), begin = pressed == component && before > 0 ? before : Columns.slider(key(component), row.text, left, words, end), value = begin - 24;
        BEGINS.put(component, begin);
        // Lunar leaves room for its reset button at the end; here that sits in front of the value. Beside its own button it moves the rest by 24 of its units and makes it 104 shorter.
        float from = value - 176, width = end + 32 - from;
        place(component, applies ? from - 48 : from, y + 14, applies ? width + 208 : width);
        if (!visible) return;
        Object track = Lunar.get(component, SLIDER_TRACK);
        // Lunar makes its track shorter for a longer name; here all begin and end at the same place.
        // It takes 4 off each side itself, and a third of its height for its round handle.
        float rim = Lunar.height(track) / 3 + 4, high = Lunar.height(field), wide = Lunar.width(field);
        Lunar.bounds(track, Paint.x(begin + KNOB) / cell - rim, Paint.y(y + ROW / 2) / cell - Lunar.height(track) / 2, (end - begin - 2 * KNOB) * Paint.s / cell + 2 * rim, Lunar.height(track));
        // A click on the number begins to type one.
        Lunar.bounds(field, Paint.x(value) / cell - wide, Paint.y(y + ROW / 2) / cell - high / 2, wide, high);
        Paint.mark("slider", "", Paint.x(begin), Paint.y(y + ROW / 2 - 12), (end - begin) * Paint.s, 24 * Paint.s);
        Page.area(value - 60, y + 8, end - value + 68, row.height - 16, button -> { Lunar.call(component, PRESS, x, my, button); pressed = component; });
        if (applies) apply(component, y);
        float free = typing ? value - 90 : Columns.value(key(component), words, begin, y, Surface.TEXT);
        title(row.text, left, y, free - Columns.RESET - 4);
        ModsWindow.inLunarUnits(() -> {
            if (typing) Lunar.call(field, DRAW, matrix, x, my, true);
            Lunar.call(track, DRAW, matrix, x, my, true);
        });
        reset(row, free, y);
    }

    /** Half of a slider's handle, which stays inside the track. */
    private static final float KNOB = Columns.KNOB / 2;

    /** Where the tracks begin; one that is held keeps its place, or the handle would run away from the pointer. */
    private static final Map<Object, Float> BEGINS = new WeakHashMap<>();

    private static float begun(Object component) { return BEGINS.getOrDefault(component, 0f); }

    public static void track(Object matrix, float x, float y, float width, float height, int color) {
        float unit = Paint.open(), s = Paint.s, middle = (y + height / 2) * unit, more = ModsWindow.lunarUnits() ? KNOB * s : 0;
        Paint.begin();
        Paint.rect(x * unit - more, middle - 6 * s, width * unit + 2 * more, 12 * s, 0xFF222329);
        Paint.rect(x * unit - more, middle - 6 * s, width * unit + 2 * more, 2 * s, 0x52121317);
        Paint.end();
        Paint.close();
    }

    /** offset is where Lunar puts the middle of its round handle, from the start of the track. */
    public static void knob(Object slider, float offset) {
        float unit = Paint.open(), s = Paint.s, height = Lunar.height(slider);
        Surface.raised((Lunar.x(slider) + height / 3 + offset) * unit - KNOB * s, (Lunar.y(slider) + height / 2) * unit - 12 * s, 2 * KNOB * s, 22 * s, Surface.Size.SWITCH, Theme.accent(), 0, false, true);
        Paint.close();
    }

    /** Lunar's switch where Lunar places it itself, such as the resource pack screen. */
    public static boolean looseSwitch(Object component) {
        float unit = Paint.open(), s = ModsWindow.lunarUnits() ? Paint.s : (Paint.s = unit * MenuText.GAME_SCALE), x = Lunar.x(component) * unit, middle = (Lunar.y(component) + 7) * unit, size = ModsWindow.lunarUnits() ? Type.of(Type.ROW) : Type.small(19 * s);
        boolean on = on(component);
        String name = Surface.quiet(Lunar.<String>call(option(component), "getName"));
        Surface.toggle(x, middle - 12 * s, on, Surface.flip(key(component), on), 0);
        boolean plain = Type.canDraw(name);
        if (plain) Type.draw(name, size, x + 36 * unit, middle - Type.capitals(size) / 2, Surface.TEXT, 2 * s, Surface.DROP);
        Paint.close();
        return plain;
    }

    public static boolean looseArrow(Object component, Object image) {
        float unit = Paint.open(), size = 15 * unit * MenuText.GAME_SCALE;
        boolean blocked = Lunar.<Boolean>get(component, IS_BLOCKED);
        Paint.begin();
        (String.valueOf(image).contains("left") ? Icon.LEFT : Icon.RIGHT).draw((Lunar.x(component) + Lunar.width(component) / 2) * unit - size / 2,
                (Lunar.y(component) + Lunar.height(component) / 2) * unit - size / 2, size, blocked ? 0xFF6A6B73 : Surface.TEXT, true);
        Paint.end();
        Paint.close();
        return true;
    }

    private static void key(Row row, float left, float y, boolean visible, Object matrix) {
        Object component = row.component, option = option(component), key = Lunar.get(component, KEY_BUTTON);
        place(component, left + 20, y + 14, right() - left - 20);
        float cell = ModsWindow.cell();
        // The option asks this part whether the pointer is on it.
        Lunar.bounds(key, Paint.x(right() - Columns.BUTTON) / cell, Paint.y(y + Columns.ABOVE) / cell, Columns.BUTTON * Paint.s / cell, Columns.BUTTON_HIGH * Paint.s / cell);
        if (!visible) return;
        boolean waiting = Lunar.<Boolean>call(component, "isEditing"), clashes = !Lunar.<Boolean>call(option, "isUnique");
        String label = Lunar.call(key, "getText");
        label = waiting ? "Press a key" : keys(label);
        boolean hovered = Columns.overButton(y);
        Columns.button(label, y, waiting, key, button -> press(component, Page.mouseX / cell - Lunar.x(component), Page.mouseY / cell - Lunar.y(component), button));
        float free = right() - Columns.BUTTON - Columns.RESET - 4;
        reset(row, right() - Columns.BUTTON, y);
        if (clashes && !waiting) free = Columns.note("Also used elsewhere", "In use", row.text, left, free, y, 0xFFFFB45E);
        title(row.text, left, y, free);
        if (hovered) Page.tip("Right-click to clear");
    }

    /** "SHIFT + LCONTROL" as "Shift + Left Ctrl". */
    static String keys(String label) {
        if (label.equalsIgnoreCase("none")) return "Not set";
        StringBuilder out = new StringBuilder();
        for (String key : label.split(" \\+ ")) {
            String name = KEY_NAMES.get(key.toUpperCase(Locale.ROOT));
            if (name == null) name = key.length() < 3 || key.matches("(?i)f\\d+") ? key.toUpperCase(Locale.ROOT) : key.charAt(0) + key.substring(1).toLowerCase(Locale.ROOT);
            out.append(out.length() == 0 ? "" : " + ").append(name);
        }
        return out.toString();
    }

    /** The one-line part is drawn like the other rows; Lunar's picker opens below it. */
    private static void color(Row row, float left, float y, boolean visible, boolean hovered, Object matrix) {
        Object component = row.component, option = option(component), field = Lunar.part(component, VALUE_FIELD, 0);
        boolean typing = Lunar.<Boolean>call(field, "isActive"), open = Lunar.<Boolean>call(component, "isExtended");
        boolean applies = applies(component);
        float end = end(component);
        int back = row.depth == 0 ? 0xFF343435 : 0xFF2E2E30;
        if (open || typing) {
            own(row, left, y, visible, hovered, matrix);
            if (!visible) return;
            if (applies) {
                // Over Lunar's own button.
                Page.rect(end + 4, y, Room.left + Room.width - end - 4, 48, back);
                apply(component, y);
            }
            if (typing) return;
            Page.rect(left, y, (applies ? end : Room.left + Room.width) - left, 48, back);
        } else placeColor(component, left, y);
        if (!visible) return;
        float wide = Lunar.width(component);
        boolean lit = Page.area(left, y, (applies ? end : Room.left + Room.width) - left, 60, button -> press(component, 5, 5, button));
        int value = Lunar.<Integer>call(option, "get");
        boolean saved = false;
        for (Object favorite : Lunar.<List<Object>>get(component, COLOR_FAVORITES)) saved |= Lunar.<Boolean>call(Lunar.<Object>get(favorite, FAVORITE_COLOR), SAME_COLOR, option);
        String code = String.format("#%08X", value);
        float text = end - 104 - Page.width(code, Type.ROW);
        title(row.text, left, y, text - 40);
        Page.rect(text - 40, y + 14, 28, 28, 0xFF19191D);
        Page.rect(text - 36, y + 18, 20, 20, 0xFF000000 | value);
        boolean overCode = Page.area(text - 8, y + 8, Page.width(code, Type.ROW) + 16, 41, button -> press(component, wide - 40, 5, button));
        Page.line(code, text, y + ROW / 2, Type.ROW, overCode ? Surface.LIT : Surface.TEXT);
        if (overCode) Page.tip("Type a color");
        glyph(open ? Icon.UP : Icon.DOWN, end - 24, y + 16, lit);
        boolean overStar = Page.area(end - 92, y + 8, 34, 41, button -> press(component, wide - 15, 5, button));
        if (overStar) Page.tip(saved ? "Remove from saved colors" : "Save this color");
        Paint.begin();
        Icon.STAR.draw(Paint.x(end - 92), Paint.y(y + 16), Icon.BOX * Paint.s, saved ? 0xFFFFC94D : overStar ? Surface.LIT : Surface.OFF, true);
        Paint.end();
        if (applies && !open) apply(component, y);
        if (!Lunar.<Boolean>call(option, "isDefault")) Page.icon(Icon.RESET, end - 64, y + 10, 36, "Reset to default", button -> press(component, wide - 5, 5, button));
    }

    /** Beside its own button Lunar makes the rest 80 of its units shorter. */
    private static void placeColor(Object component, float left, float y) { place(component, left + 20, y + 14, end(component) - left - 20 + (applies(component) ? 160 : 0)); }

    private static void own(Row row, float left, float y, boolean visible, boolean hovered, Object matrix) {
        Object component = row.component;
        placeColor(component, left, y);
        if (!visible) return;
        float cell = ModsWindow.cell(), x = Page.mouseX / cell, my = Page.mouseY / cell;
        Page.area(left, y, Room.left + Room.width - left, row.height, button -> { Lunar.call(component, PRESS, x, my, button); pressed = component; });
        MenuText.title(row.text);
        ModsWindow.inLunarUnits(() -> Lunar.call(component, DRAW, matrix, x, my, hovered));
        MenuText.title(null);
    }

    // ---- Clicks that do not belong to one control ----

    /** A click away from a text field ends typing in it. */
    static boolean press(int button) {
        float cell = ModsWindow.cell(), x = Page.mouseX / cell, y = Page.mouseY / cell;
        boolean used = false;
        for (Row row : rows) if (row.kind == Kind.SLIDER || row.kind == Kind.OWN) used |= Lunar.<Boolean>call(row.component, PRESS_ELSEWHERE, x, y, button);
        return used;
    }

    static boolean release(int button) {
        Object component = pressed;
        pressed = null;
        return component != null && Lunar.<Boolean>call(component, RELEASE, Page.mouseX / ModsWindow.cell(), Page.mouseY / ModsWindow.cell(), button);
    }
}
