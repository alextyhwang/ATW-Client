package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Lunar's settings, and one mod's options, as the design's rows. Every option Lunar offers is a row.
 * The common kinds are drawn here; rarer ones, such as the color picker, draw themselves inside one.
 */
public final class OptionsPage {
    static final float GAP = 8, ROW = 57, RIGHT = 1227;
    /** A page with no more settings than this shows them all at once and needs no search. */
    static final int FEW = 5;
    private static final Scroll SCROLL = new Scroll();
    private static final Map<Class<?>, Kind> KINDS = new HashMap<>();
    /** Lunar keeps one object per option and per part; the hover fades need their own. */
    private static final Map<Object, Object> KEYS = new WeakHashMap<>();
    private static final Map<String, String> KEY_NAMES = Map.ofEntries(Map.entry("RSHIFT", "Right Shift"), Map.entry("LSHIFT", "Left Shift"), Map.entry("LCONTROL", "Left Ctrl"), Map.entry("RCONTROL", "Right Ctrl"),
            Map.entry("LMENU", "Left Alt"), Map.entry("RMENU", "Right Alt"), Map.entry("CTRL", "Ctrl"), Map.entry("RETURN", "Enter"), Map.entry("BACK", "Backspace"), Map.entry("CAPITAL", "Caps Lock"),
            Map.entry("PRIOR", "Page Up"), Map.entry("NEXT", "Page Down"), Map.entry("GRAVE", "`"), Map.entry("EQUALS", "="), Map.entry("MINUS", "-"), Map.entry("BACKSLASH", "\\"), Map.entry("LMETA", "Left Win"), Map.entry("RMETA", "Right Win"));
    private static List<Row> rows = new ArrayList<>();
    private static Object pressed;
    /** A mod's page has {@link ModSide} on its left. */
    private static boolean split;

    private static float start() { return split ? ModSide.START : ModsWindow.LEFT; }

    private static ModAbout about;
    private static Object aboutFor;
    private static String aboutId, aboutName;

    private enum Kind { TITLE, FOLD, SWITCH, PART, PARENT, SLIDER, CHOICE, KEY, COLOR, OWN }

    private record Row(Object component, Kind kind, String text, int depth, float height) {}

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

    static void draw(Object window, Object page, Object matrix) {
        split = Lunar.is(page, MOD_PAGE);
        boolean mod = split, settings = Lunar.is(page, SETTINGS_PAGE);
        if (mod) ShaderPictures.frame();
        else settingsBar(window, page, settings);
        if (!mod && !settings) { lunarPage(page, matrix); return; }
        Object field = Lunar.get(page, mod ? MOD_PAGE_SEARCH : PAGE_SEARCH);
        String wanted = Lunar.<String>call(field, "getText").trim().toLowerCase(Locale.ROOT);
        rows = new ArrayList<>();
        if (mod) {
            // Lunar adds and removes options here as others change.
            Lunar.bounds(page, 0, 0, 500, 300);
            about(page);
            collect(Lunar.<List<Object>>get(page, PAGE_OPTIONS), 0, wanted);
        } else {
            Map<Object, List<Object>> groups = Lunar.get(page, SETTINGS_ROWS);
            List<Object> group = groups.getOrDefault(Lunar.<Object>get(page, SETTINGS_GROUP), new ArrayList<>());
            addCompactList(page, group);
            collect(group, 0, wanted);
        }
        float total = -GAP;
        for (Row row : rows) total += row.height + GAP;
        SCROLL.measure(total + 4, ModsWindow.VIEW);
        if (mod) modBar(page, !wanted.isEmpty() || rows.size() > FEW);
        Page.clip(start(), ModsWindow.LIST, ModSide.END - start(), ModsWindow.VIEW);
        float y = ModsWindow.LIST - SCROLL.at();
        for (Row row : rows) {
            // Rows out of view still need a place, because Lunar asks each option where it is.
            boolean visible = y < ModsWindow.END && y + row.height > ModsWindow.LIST;
            row(row, y, visible, matrix);
            y += row.height + GAP;
        }
        Page.unclip();
        SCROLL.bar(1256, ModsWindow.LIST, ModsWindow.VIEW);
        if (mod) ModSide.draw(aboutId, about);
        String none = wanted.isEmpty() ? "Nothing to set up" : "No matching settings";
        if (rows.isEmpty()) Page.text(none, (start() + ModSide.END - Page.width(none, 20)) / 2, 420, 20, Surface.QUIET);
    }

    /** Lunar has this switch only as a button on its mods page. It belongs beside the sorting order. */
    private static void addCompactList(Object page, List<Object> group) {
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

    private static void settingsBar(Object window, Object page, boolean search) {
        Object settings = Lunar.get(window, WINDOW_SETTINGS), staff = Lunar.get(window, WINDOW_STAFF);
        List<String> names = new ArrayList<>();
        List<Object> tabs = ModsWindow.list(Lunar.<List<Object>>get(settings, SETTINGS_FILTERS));
        int selected = -1;
        for (Object tab : tabs) {
            if (search && Lunar.<Boolean>get(tab, "active")) selected = names.size();
            names.add(Surface.sentenceCase(Lunar.<String>call(tab, "getText")));
        }
        int waypoints = names.size();
        names.add("Waypoints");
        if (Lunar.<List<Object>>get(window, WINDOW_TABS).size() > 3) names.add("Staff");
        if (selected < 0) selected = Lunar.is(page, WAYPOINTS_PAGE) ? waypoints : waypoints + 1;
        if (search) ModsWindow.searchBar(Lunar.get(page, PAGE_SEARCH), "Search settings...");
        else {
            Page.rect(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.BAR, 0xFF1B1B1E);
            Page.line(selected == waypoints ? "Waypoints on this server" : "Staff tools", ModsWindow.LEFT + ModsWindow.INSET, ModsWindow.MIDDLE, 21, Surface.TEXT);
        }
        Page.filters(names, selected, 1240, chosen -> {
            SCROLL.reset();
            if (chosen < waypoints) {
                ModsWindow.show(settings, 1);
                Lunar.call(tabs.get(chosen), PRESS, 0f, 0f, 0);
            } else if (chosen == waypoints) ModsWindow.show(Lunar.get(window, WINDOW_WAYPOINTS), 2);
            else ModsWindow.show(staff, 3);
        });
    }

    private static void modBar(Object page, boolean searches) {
        Object mod = Lunar.<Object>get(page, MOD_PAGE_MOD), toggle = Lunar.call(mod, MOD_SWITCH);
        boolean movable = Lunar.<Boolean>get(page, MOD_PAGE_HAS_POSITION), locked = !((java.util.Optional<?>) Lunar.call(mod, MOD_LOCKED)).isEmpty(), on = Lunar.<Boolean>call(toggle, "get");
        Object field = Lunar.get(page, MOD_PAGE_SEARCH);
        float end = movable ? 1065 : 1113;
        ModAbout.bar(aboutId, aboutName, locked ? "Locked by server" : "", end, button -> ModsWindow.showMods());
        ModAbout.toggle(on, toggle, button -> { if (!locked) Lunar.call(toggle, VALUE_SET, !on); });
        Page.icon(Icon.RESET, 1113, ModsWindow.MIDDLE - 21, 42, 20, "Reset to defaults", button -> Lunar.call(Lunar.<Object>get(page, MOD_PAGE_RESET), PRESS, 0f, 0f, 0));
        if (movable) Page.icon(Icon.MOVE, 1065, ModsWindow.MIDDLE - 21, 42, 20, "Reset position", button -> Lunar.call(Lunar.<Object>get(page, MOD_PAGE_RECENTER), PRESS, 0f, 0f, 0));
        if (searches) ModsWindow.search(field, "Search options...", ModAbout.SEARCH, ModAbout.ROOM);
    }

    /** Waypoints and staff tools keep Lunar's own arrangement inside the same frame. */
    private static void lunarPage(Object page, Object matrix) {
        float cell = ModsWindow.cell(), s = Paint.s;
        Lunar.bounds(page, Paint.x(200) / cell, Paint.y(ModsWindow.LIST + 2) / cell, 1040 * s / cell, (ModsWindow.VIEW - 6) * s / cell);
        float x = Page.mouseX / cell, y = Page.mouseY / cell;
        ModsWindow.inLunarUnits(() -> Lunar.call(page, DRAW, matrix, x, y, true));
        Page.area(ModsWindow.LEFT, ModsWindow.LIST - 6, ModsWindow.WIDTH + 12, ModsWindow.VIEW + 12, button -> Lunar.call(page, PRESS, x, y, button));
    }

    // ---- Which rows there are ----

    private static Kind kind(Object component) {
        return KINDS.computeIfAbsent(component.getClass(), ignored -> {
            if (Lunar.is(component, APPLY_ALL_SWITCH) || Lunar.is(component, APPLY_ALL_SLIDER)) return Kind.OWN;
            if (Lunar.is(component, SECTION) || Lunar.is(component, SECTION_GROUP)) return Kind.TITLE;
            if (Lunar.is(component, FOLD_OPTION)) return Kind.FOLD;
            if (Lunar.is(component, PART_OPTION)) return Kind.PART;
            if (Lunar.is(component, PARENT_OPTION)) return Kind.PARENT;
            if (Lunar.is(component, SWITCH_OPTION) || Lunar.is(component, CHECK_OPTION) || Lunar.is(component, SMALL_CHECK_OPTION)) return Kind.SWITCH;
            if (Lunar.is(component, SLIDER_OPTION)) return Kind.SLIDER;
            if (Lunar.is(component, CHOICE_OPTION) || Lunar.is(component, SHORT_CHOICE_OPTION) || Lunar.is(component, LIST_OPTION)) return Kind.CHOICE;
            if (component.getClass() == Lunar.type(component, COLOR_OPTION)) return Kind.COLOR;
            if (Lunar.is(component, KEY_OPTION) || Lunar.is(component, SHORTCUT_OPTION)) return Kind.KEY;
            return Kind.OWN;
        });
    }

    private static Object option(Object component) { return Lunar.call(component, "getOption"); }

    private static boolean on(Object component) { return Boolean.TRUE.equals(Lunar.call(option(component), "get")); }

    private static void collect(List<Object> components, int depth, String wanted) {
        for (Object component : ModsWindow.list(components)) {
            Object option = option(component);
            if (Boolean.TRUE.equals(Lunar.call(option, VALUE_HIDDEN))) continue;
            Kind kind = kind(component);
            String name = name(component, kind);
            boolean titled = kind == Kind.TITLE || kind == Kind.FOLD, group = titled || kind == Kind.PART || kind == Kind.PARENT;
            boolean found = wanted.isEmpty() || !titled && matches(component, kind, name, wanted);
            int before = rows.size();
            if (titled ? wanted.isEmpty() || Lunar.is(component, SECTION_GROUP) || kind == Kind.FOLD : found)
                rows.add(new Row(component, kind, name, depth, titled ? 26 : height(component, kind)));
            int own = rows.size();
            if (group && !Lunar.is(component, SECTION) && (open(component, kind) || !wanted.isEmpty()))
                collect(Lunar.<List<Object>>call(component, GROUP_CHILDREN), kind == Kind.TITLE ? depth : depth + 1, found ? "" : wanted);
            // A heading with nothing under it says nothing.
            if (titled && own > before && rows.size() == own && !wanted.isEmpty()) rows.remove(before);
        }
        while (!rows.isEmpty() && rows.get(rows.size() - 1).kind == Kind.TITLE) rows.remove(rows.size() - 1);
    }

    private static boolean open(Object component, Kind kind) {
        return kind == Kind.TITLE || kind == Kind.FOLD && on(component) || kind == Kind.PART && Lunar.<Boolean>get(component, PART_OPEN)
                || kind == Kind.PARENT && Lunar.<Boolean>get(component, PARENT_OPEN);
    }

    private static boolean matches(Object component, Kind kind, String name, String wanted) {
        return name.toLowerCase(Locale.ROOT).contains(wanted) || description(component, kind).toLowerCase(Locale.ROOT).contains(wanted);
    }

    private static String name(Object component, Kind kind) {
        if (kind == Kind.PART) return Lunar.call(Lunar.call(Lunar.<Object>get(component, PART_MOD), MOD_DETAILS), "getName");
        Object option = option(component);
        if (option == Lunar.call(ModsPage.menuSettings(), MENU_COMPACT)) return "Compact mod list";
        return Surface.quiet(Surface.sentenceCase(kind == Kind.TITLE ? Lunar.call(option, SECTION_TITLE) : Lunar.<String>call(option, "getName")));
    }

    /** Lunar returns the key itself when there is no text for it. */
    private static String description(Object component, Kind kind) {
        String key = "description", text;
        if (kind == Kind.PART) text = Lunar.call(Lunar.call(Lunar.<Object>get(component, PART_MOD), MOD_DETAILS), "getDescription");
        else {
            Object option = option(component);
            key = Lunar.<String>call(option, "getId") + "Description";
            text = Lunar.call(option, TRANSLATE, key, new Object[0]);
        }
        return text == null || text.equals(key) ? "" : text;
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

    private static void row(Row row, float y, boolean visible, Object matrix) {
        Object component = row.component;
        float inset = 24 * row.depth, left = start() + inset;
        if (row.kind == Kind.TITLE) {
            place(component, left, y, RIGHT - left);
            if (visible) heading(row.text, left, y);
            return;
        }
        if (row.kind == Kind.FOLD) {
            place(component, left, y, RIGHT - left);
            if (visible) fold(row.text, on(component), left, y, button -> press(component, 5, 5, button));
            return;
        }
        boolean hovered = visible && Page.over(left, y, ModSide.END - left, row.height);
        if (visible) Page.rect(left, y, ModSide.END - left, row.height, row.depth == 0 ? 0xFF343435 : 0xFF2E2E30);
        if (hovered && split) ModSide.option(row.text, about.option(row.text, description(component, row.kind)));
        else if (hovered && Page.mouseX < Paint.x(left + 420)) Page.tip(description(component, row.kind));
        switch (row.kind) {
            case SWITCH: toggle(row, left, y, visible); break;
            case PART: case PARENT: group(row, left, y, visible); break;
            case CHOICE: choice(row, left, y, visible); break;
            case SLIDER: slider(row, left, y, visible, matrix); break;
            case COLOR: color(row, left, y, visible, hovered, matrix); break;
            case KEY: key(row, left, y, visible, matrix); break;
            default: own(row, left, y, visible, hovered, matrix);
        }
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

    static void heading(String text, float left, float y) { Page.text(text, left + 2, y + 8, 17, Surface.QUIET); }

    static void fold(String text, boolean open, float left, float y, Page.Action action) {
        boolean hovered = Page.area(left, y, 400, 26, action);
        Page.text(text, left + 24, y + 8, 17, hovered ? Surface.LIT : Surface.QUIET);
        glyph(open ? Icon.DOWN : Icon.RIGHT, left + 2, y + 7, 14, hovered);
    }

    /** end is where the controls begin. */
    static void title(String text, float left, float y, float end) { Page.line(Page.fit(text, 20, end - left - 36), left + 20, y + ROW / 2, 20, Surface.TEXT); }

    static void glyph(Icon icon, float x, float y, float size, boolean bright) {
        Paint.begin();
        icon.draw(Paint.x(x), Paint.y(y), size * Paint.s, bright ? Surface.TEXT : Surface.QUIET, true);
        Paint.end();
    }

    private static void toggle(Row row, float left, float y, boolean visible) {
        Object component = row.component;
        place(component, left + 20, y + 14.5f, RIGHT - left - 20);
        if (!visible) return;
        boolean hovered = Page.area(left, y, ModsWindow.LEFT + ModsWindow.WIDTH - left, row.height, button -> {
            press(component, 5, 5, button);
            Object menu = ModsPage.menuSettings();
            if (option(component) == Lunar.call(menu, MENU_COMPACT)) Lunar.call(menu, SAVE);
        }), on = on(component);
        title(row.text, left, y, 1171);
        Surface.toggle(Paint.x(1171), Paint.y(y + 17), on, Surface.hover(key(component), on), hovered ? 1 : 0);
    }

    /** A switch with options of its own underneath. */
    private static void group(Row row, float left, float y, boolean visible) {
        Object component = row.component;
        place(component, left + 20, y + 14.5f, RIGHT - left - 20);
        if (!visible) return;
        boolean more = !Lunar.<List<Object>>call(component, GROUP_CHILDREN).isEmpty(), open = open(component, row.kind);
        boolean hovered = Page.area(left, y, 1155 - left, row.height, button -> press(component, more ? 60 : 5, 5, button));
        boolean overSwitch = Page.area(1155, y, 92, row.height, button -> press(component, 5, 5, button)), on = on(component);
        title(row.text, left, y, 1127);
        if (more) glyph(open ? Icon.DOWN : Icon.GEAR, 1127, y + 19.5f, 18, hovered);
        Surface.toggle(Paint.x(1171), Paint.y(y + 17), on, Surface.hover(key(component), on), overSwitch ? 1 : 0);
    }

    private static void choice(Row row, float left, float y, boolean visible) {
        Object component = row.component, back = Lunar.part(component, ARROW, 0), next = Lunar.part(component, ARROW, 1);
        place(component, left + 20, y + 14.5f, RIGHT - left - 20);
        if (!visible) return;
        title(row.text, left, y, 884);
        arrow(Icon.LEFT, 927, y, back, button -> { Lunar.call(back, PRESS, 0f, 0f, 0); });
        arrow(Icon.RIGHT, 1191, y, next, button -> { Lunar.call(next, PRESS, 0f, 0f, 0); });
        String value = String.valueOf(Lunar.<Object>call(option(component), "get"));
        chosen(Surface.sentenceCase(value), y);
        reset(row, 884, y);
    }

    /** The choice between the two arrows. */
    static void chosen(String value, float y) {
        value = Page.fit(value, 20, 216);
        Page.text(value, 1077 - (Type.canDraw(value) ? Page.width(value, 20) : 0) / 2, Page.top(y + ROW / 2, 20), 20, Surface.TEXT);
    }

    static void arrow(Icon icon, float x, float y, Object key, Page.Action action) {
        boolean hovered = Page.area(x, y + 11.5f, 36, 34, action);
        Surface.iconButton(icon, Paint.x(x), Paint.y(y + 11.5f), 36 * Paint.s, 34 * Paint.s, 16, key, hovered);
    }

    private static void reset(Row row, float x, float y) {
        Object component = row.component, reset = Lunar.part(component, RESET, 0);
        if (reset != null && !Lunar.<Boolean>call(option(component), "isDefault"))
            Page.icon(Icon.RESET, x, y + 8, 38, 16, "Reset to default", button -> { Lunar.call(reset, PRESS, 0f, 0f, 0); });
    }

    /** Lunar's slider moves while it draws, so it draws; {@link #track} and {@link #knob} give it the design's look. */
    private static void slider(Row row, float left, float y, boolean visible, Object matrix) {
        Object component = row.component, field = Lunar.get(component, SLIDER_FIELD);
        float cell = ModsWindow.cell(), x = Page.mouseX / cell, my = Page.mouseY / cell;
        // Lunar leaves room for its reset button at the end; here that sits in front of the value.
        float from = split ? 760 : 500;
        place(component, from, y + 14.5f, RIGHT + 32 - from);
        if (!visible) return;
        Object track = Lunar.get(component, SLIDER_TRACK);
        // Lunar makes its track shorter for a longer name; here all begin and end at the same place.
        // It takes 4 off each side itself, and a third of its height for its round handle.
        float begin = split ? 960 : 760, value = begin - 24, rim = Lunar.height(track) / 3 + 4;
        Lunar.bounds(track, Paint.x(begin) / cell - rim, Lunar.y(track), (RIGHT - begin) * Paint.s / cell + 2 * rim, Lunar.height(track));
        title(row.text, left, y, value - 114);
        boolean typing = Lunar.<Boolean>call(field, "isActive");
        Page.area(value - 84, y + 8, RIGHT - value + 92, row.height - 16, button -> { Lunar.call(component, PRESS, x, my, button); pressed = component; });
        if (!typing) {
            String words = Lunar.call(option(component), "getValueAsString");
            float width = Type.canDraw(words) ? Page.width(words, 20) : 40;
            Page.line(words, value - width, y + ROW / 2, 20, Surface.TEXT);
        }
        ModsWindow.inLunarUnits(() -> {
            if (typing) Lunar.call(field, DRAW, matrix, x, my, true);
            Lunar.call(track, DRAW, matrix, x, my, true);
        });
        reset(row, value - 114, y);
    }

    public static void track(Object matrix, float x, float y, float width, float height, int color) {
        float unit = Paint.open(), s = Paint.s, middle = (y + height / 2) * unit;
        Paint.begin();
        Paint.rect(x * unit, middle - 5 * s, width * unit, 11 * s, 0xFF222329);
        Paint.rect(x * unit, middle - 5 * s, width * unit, 3 * s, 0x52121317);
        Paint.end();
        Paint.close();
    }

    /** offset is where Lunar puts the middle of its round handle, from the start of the track. */
    public static void knob(Object slider, float offset) {
        float unit = Paint.open(), s = Paint.s, height = Lunar.height(slider);
        Surface.raised((Lunar.x(slider) + height / 3 + offset) * unit - 13 * s, (Lunar.y(slider) + height / 2) * unit - 12 * s, 26 * s, 22 * s, Surface.Size.SWITCH, Theme.accent(), 0, false, true);
        Paint.close();
    }

    /** Lunar's switch where Lunar places it itself, such as the resource pack screen. */
    public static boolean looseSwitch(Object component) {
        if (LunarButtons.failed()) return false;
        float unit = Paint.open(), s = Paint.s = unit * MenuText.GAME_SCALE, x = Lunar.x(component) * unit, middle = (Lunar.y(component) + 7) * unit, size = Type.size(19 * s);
        boolean on = on(component);
        String name = Surface.quiet(Lunar.<String>call(option(component), "getName"));
        Surface.toggle(x, middle - 11.5f * s, on, Surface.hover(key(component), on), 0);
        boolean plain = Type.canDraw(name);
        if (plain) Type.draw(name, size, x + 36 * unit, middle - size * 0.375f, Surface.TEXT, 3 * s, Surface.DROP);
        Paint.close();
        return plain;
    }

    public static boolean looseArrow(Object component, Object image) {
        if (LunarButtons.failed()) return false;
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
        place(component, left + 20, y + 14.5f, RIGHT - left - 20);
        float cell = ModsWindow.cell();
        // The option asks this part whether the pointer is on it.
        Lunar.bounds(key, Paint.x(1027) / cell, Paint.y(y + 10.5f) / cell, 200 * Paint.s / cell, 36 * Paint.s / cell);
        if (!visible) return;
        title(row.text, left, y, 980);
        boolean waiting = Lunar.<Boolean>call(component, "isEditing"), clashes = !Lunar.<Boolean>call(option, "isUnique");
        String label = Lunar.call(key, "getText");
        label = waiting ? "Press a key" : Page.fit(keys(label), 19, 180);
        boolean hovered = Page.over(1027, y + 10.5f, 200, 36);
        Page.button(label, 1027, y + 10.5f, 200, 36, Surface.Size.SMALL, 19, waiting, key, button -> press(component, Page.mouseX / cell - Lunar.x(component), Page.mouseY / cell - Lunar.y(component), button));
        if (clashes && !waiting) Page.text("Also used elsewhere", 1003 - Page.width("Also used elsewhere", 17), Page.top(y + ROW / 2, 17), 17, 0xFFFFB45E);
        reset(row, clashes && !waiting ? 800 : 980, y);
        if (hovered) Page.tip("Click, then press a key. Right-click to clear.");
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
        if (open || typing) {
            own(row, left, y, visible, hovered, matrix);
            if (!visible || typing) return;
            Page.rect(left, y, ModsWindow.LEFT + ModsWindow.WIDTH - left, 48, row.depth == 0 ? 0xFF343435 : 0xFF2E2E30);
        } else place(component, left + 20, y + 14.5f, RIGHT - left - 20);
        if (!visible) return;
        title(row.text, left, y, 960);
        float wide = Lunar.width(component);
        boolean lit = Page.area(left, y, ModsWindow.LEFT + ModsWindow.WIDTH - left, 60, button -> press(component, 5, 5, button));
        int value = Lunar.<Integer>call(option, "get");
        boolean saved = false;
        for (Object favorite : Lunar.<List<Object>>get(component, COLOR_FAVORITES)) saved |= Lunar.<Boolean>call(Lunar.<Object>get(favorite, FAVORITE_COLOR), SAME_COLOR, option);
        String code = String.format("#%08X", value);
        float text = 1123 - Page.width(code, 19);
        Page.rect(text - 40, y + 14.5f, 28, 28, 0xFF19191D);
        Page.rect(text - 37, y + 17.5f, 22, 22, 0xFF000000 | value);
        boolean overCode = Page.area(text - 8, y + 8, Page.width(code, 19) + 16, 41, button -> press(component, wide - 40, 5, button));
        Page.line(code, text, y + ROW / 2, 19, overCode ? Surface.LIT : Surface.TEXT);
        if (overCode) Page.tip("Type a color");
        glyph(open ? Icon.UP : Icon.DOWN, 1209, y + 21.5f, 16, lit);
        boolean overStar = Page.area(1135, y + 8, 34, 41, button -> press(component, wide - 15, 5, button));
        if (overStar) Page.tip(saved ? "Remove from saved colors" : "Save this color");
        Paint.begin();
        Icon.STAR.draw(Paint.x(1143), Paint.y(y + 20), 17 * Paint.s, saved ? 0xFFFFC94D : overStar ? Surface.LIT : Surface.OFF, true);
        Paint.end();
        if (!Lunar.<Boolean>call(option, "isDefault")) Page.icon(Icon.RESET, 1167, y + 8, 38, 16, "Reset to default", button -> press(component, wide - 5, 5, button));
    }

    private static void own(Row row, float left, float y, boolean visible, boolean hovered, Object matrix) {
        Object component = row.component;
        place(component, left + 20, y + 14.5f, RIGHT - left - 20);
        if (!visible) return;
        float cell = ModsWindow.cell(), x = Page.mouseX / cell, my = Page.mouseY / cell;
        Page.area(left, y, ModsWindow.LEFT + ModsWindow.WIDTH - left, row.height, button -> { Lunar.call(component, PRESS, x, my, button); pressed = component; });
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
