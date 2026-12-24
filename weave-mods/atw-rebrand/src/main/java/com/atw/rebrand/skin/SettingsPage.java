package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * The Settings tab: the groups of {@link SettingsSide} on the left, the settings of {@link GameRows} on the right, and one search over
 * all of them. Lunar's options among them are drawn by {@link OptionsPage}.
 */
final class SettingsPage {
    private static final float BEGIN = 960, KNOB = 26;
    private static final long SURE_NANOS = 3_000_000_000L, AGAIN_NANOS = 400_000_000L;
    private static final Scroll SCROLL = new Scroll();
    /** Made once for each window: Lunar's options belong to it, and the fades of the controls need the same objects. */
    private static final Map<String, List<GameRow>> MADE = new HashMap<>();
    private static String group = SettingsSide.GENERAL;
    private static TextBox search;
    /** What the last search found, group by group. Looking through everything in every frame would be slow. */
    private static List<GameRow> found;
    private static int[] hits;
    private static String foundFor = "";
    private static long foundAt;
    /** The key row waiting for a key, the slider being held, and the button that asked whether it is meant. */
    private static GameRow waiting, held, asked;
    private static long askedAt;
    /** The part of the group the bar led to, until the list is moved. */
    private static String led;
    /** Where a new window begins, and whether the list is there yet. */
    private static String start, startHeading;
    private static boolean arrived = true;
    private static List<GameRow> shown = List.of();

    private SettingsPage() {}

    static void reset() {
        MADE.clear();
        search = null;
        found = null;
        waiting = held = asked = null;
        led = null;
        SCROLL.reset();
        shown = List.of();
        if (group.equals(SettingsSide.WORLD)) group = SettingsSide.GENERAL;
        if (start != null) group = start;
        led = startHeading;
        arrived = startHeading == null;
        start = startHeading = null;
    }

    /** Where the next window begins. */
    static void startAt(String wanted, String heading) {
        start = wanted;
        startHeading = heading;
    }

    /** Something changed that a list depends on, such as the language. */
    private static void again() {
        MADE.clear();
        found = null;
    }

    private static void choose(String wanted) {
        finish();
        if (search != null) search.clear();
        group = wanted;
        led = null;
        asked = null;
        SCROLL.reset();
    }

    static void wheel(int amount) {
        led = null;
        SCROLL.wheel(amount);
    }

    // ---- Lunar's pages that stay as they are ----

    static boolean staff() { return Lunar.<List<Object>>get(ModsWindow.window(), WINDOW_TABS).size() > 3; }

    static void lunarPage(String field, int tab) { ModsWindow.show(Lunar.get(ModsWindow.window(), field), tab); }

    // ---- Keys and clicks ----

    /** True while a key press means a letter or a new key, not a command. */
    static boolean typing() { return waiting != null || search != null && search.focused() || Lunar.<Boolean>call(ModsWindow.content(), "isEditing") || OptionsPage.typing(); }

    /** The key Minecraft is handing out now. False leaves it to Lunar's options. */
    static boolean typed() {
        char typed = Keyboard.getEventCharacter();
        int code = Keyboard.getEventKey();
        if (waiting != null) {
            GameRow row = waiting;
            waiting = null;
            // As in Minecraft: a letter that has no key of its own is kept by the letter.
            if (code != Keyboard.KEY_NONE) row.bind(code);
            else if (typed > 0) row.bind(typed + 256);
            return true;
        }
        if (search == null || !search.focused()) return false;
        search.key(typed, code);
        SCROLL.reset();
        led = null;
        return true;
    }

    /** Escape: ends what is going on here first. */
    static boolean back() {
        if (waiting != null) {
            waiting.bind(0);
            waiting = null;
            return true;
        }
        if (search == null || !search.focused() && search.text().isEmpty()) return false;
        search.clear();
        search.focus(false);
        SCROLL.reset();
        return true;
    }

    /** Any mouse button can be a key too. */
    static boolean grab(int button) {
        if (waiting == null) return false;
        waiting.bind(button - 100);
        waiting = null;
        return true;
    }

    /** After every click: Lunar's page gives keys only to the group of the option that was clicked. */
    static void clicked() {
        found = null;
        Object pressed = OptionsPage.pressed();
        if (pressed != null) for (GameRow row : shown) if (row.lunar != null && row.lunar.component() == pressed) Lunar.set(ModsWindow.content(), SETTINGS_GROUP, row.group);
    }

    private static void finish() {
        waiting = null;
        if (search != null) search.focus(false);
    }

    private static Page.Action then(Page.Action action) { return button -> { finish(); action.run(button); }; }

    // ---- Which rows ----

    private static List<GameRow> made(String of, Object page) {
        return MADE.computeIfAbsent(of, ignored -> GameRows.of(of, page));
    }

    /** The rows with Lunar's options in their present state: groups of them open and close, and some come and go. */
    private static List<GameRow> rows(List<GameRow> made, String wanted) {
        List<GameRow> rows = new ArrayList<>();
        GameRow heading = null;
        for (GameRow row : made) {
            if (row.kind == GameRow.Kind.HEADING) { heading = row; continue; }
            List<GameRow> here = new ArrayList<>();
            if (row.components != null) for (OptionsPage.Row option : OptionsPage.rows(row.components, wanted)) {
                GameRow lunar = new GameRow(GameRow.Kind.LUNAR, option.text());
                lunar.lunar = option;
                lunar.group = row.group;
                here.add(lunar);
            } else if (wanted.isEmpty() || row.matches(wanted)) here.add(row);
            if (here.isEmpty()) continue;
            // In a search the headings are the groups.
            if (heading != null && wanted.isEmpty()) rows.add(heading);
            heading = null;
            rows.addAll(here);
        }
        return rows;
    }

    private static void find(List<String> groups, Object page, String wanted) {
        long now = System.nanoTime();
        if (found != null && wanted.equals(foundFor) && hits.length == groups.size() && now - foundAt < AGAIN_NANOS) return;
        foundFor = wanted;
        foundAt = now;
        found = new ArrayList<>();
        hits = new int[groups.size()];
        for (int i = 0; i < groups.size(); i++) {
            List<GameRow> here = rows(made(groups.get(i), page), wanted);
            for (GameRow row : here) if (!row.heading()) hits[i]++;
            if (hits[i] == 0) continue;
            found.add(GameRow.heading(groups.get(i), null));
            found.addAll(here);
        }
    }

    // ---- Drawing ----

    /** matrix is what Lunar draws its options with. */
    static void draw(Object page, Object matrix) {
        if (search == null) search = new TextBox();
        List<String> groups = GameRows.groups();
        if (!groups.contains(group)) group = SettingsSide.GENERAL;
        Page.area(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.END - ModsWindow.TOP, then(button -> {}));
        if (!arrived) jump(led);
        arrived = true;
        String wanted = search.text().trim().toLowerCase(Locale.ROOT);
        boolean searching = !wanted.isEmpty();
        if (searching) find(groups, page, wanted);
        else found = null;
        List<GameRow> rows = shown = searching ? found : rows(made(group, page), "");
        List<OptionsPage.Row> lunar = new ArrayList<>();
        float total = 4 - OptionsPage.GAP;
        for (GameRow row : rows) {
            total += OptionsPage.GAP + row.height();
            if (row.lunar != null) lunar.add(row.lunar);
        }
        OptionsPage.use(lunar);
        SCROLL.measure(total, ModsWindow.VIEW);
        slide();

        Page.rect(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.BAR, 0xFF1B1B1E);
        float field = ModsWindow.LEFT + ModsWindow.INSET;
        ModsWindow.searchIcon(field);
        Page.area(field - 6, ModsWindow.TOP, 308, ModsWindow.BAR, then(button -> { if (button == 1) search.clear(); search.focus(true); }));
        if (search.text().isEmpty() && !search.focused()) Page.line("Search all settings...", field + 34, ModsWindow.MIDDLE, 21, 0xFFACACB7);
        else search.draw(field + 34, Page.top(ModsWindow.MIDDLE, 21), 270, 21, false);
        if (searching) SettingsSide.count(hits);
        else parts(rows);
        SettingsSide.draw(groups, groups.indexOf(group), searching ? hits : null, then(index -> choose(groups.get(index))));

        Page.clip(ModSide.START, ModsWindow.LIST, ModSide.END - ModSide.START, ModsWindow.VIEW);
        float y = ModsWindow.LIST - SCROLL.at();
        for (GameRow row : rows) {
            // Lunar asks each of its options where it is, also those out of view.
            boolean visible = y < ModsWindow.END && y + row.height() > ModsWindow.LIST;
            if (row.lunar != null) {
                String words = OptionsPage.row(row.lunar, y, visible, matrix);
                if (words != null && Page.over(ModSide.START, y, 420, row.height())) Page.tip(words);
            }
            else if (visible) row(row, y);
            y += row.height() + OptionsPage.GAP;
        }
        Page.unclip();
        SCROLL.bar(1256, ModsWindow.LIST, ModsWindow.VIEW);
        if (SCROLL.dragging()) led = null;
        if (rows.isEmpty()) {
            String none = searching ? "No matching settings" : "Nothing to set up";
            Page.text(none, ModSide.MIDDLE - Page.width(none, 20) / 2, 420, 20, Surface.QUIET);
        }
    }

    /** The parts of a long group, at the right end of the bar. */
    private static void parts(List<GameRow> rows) {
        List<String> names = new ArrayList<>(), headings = new ArrayList<>();
        float y = 0, reached = SCROLL.at() + 60;
        int selected = 0;
        for (GameRow row : rows) {
            if (row.part != null) {
                if (row.name.equals(led) || led == null && y <= reached) selected = names.size();
                names.add(row.part);
                headings.add(row.name);
            }
            y += row.height() + OptionsPage.GAP;
        }
        if (names.size() < 2) return;
        Page.filters(names, selected, 1240, then(chosen -> {
            led = headings.get(chosen);
            jump(led);
        }));
    }

    private static void jump(String heading) {
        List<GameRow> rows = rows(made(group, ModsWindow.content()), "");
        float y = 0, total = 4 - OptionsPage.GAP, to = 0;
        for (GameRow row : rows) {
            if (row.kind == GameRow.Kind.HEADING && row.name.equals(heading)) to = total + OptionsPage.GAP - 4;
            total += OptionsPage.GAP + row.height();
        }
        SCROLL.to(to, total, ModsWindow.VIEW);
    }

    /** A held slider follows the mouse, and its setting takes effect for good when it is let go. */
    private static void slide() {
        if (held == null) return;
        GameRow row = held;
        boolean down = Mouse.isButtonDown(0);
        if (!down) held = null;
        float pointer = (Page.mouseX - Paint.x(BEGIN + KNOB / 2)) / Paint.s / (OptionsPage.RIGHT - BEGIN - KNOB);
        row.share(Math.max(0, Math.min(1, pointer)), !down);
    }

    private static void row(GameRow row, float y) {
        float left = ModSide.START;
        if (row.kind == GameRow.Kind.HEADING) { OptionsPage.heading(row.name, left, y); return; }
        Page.rect(left, y, ModSide.END - left, OptionsPage.ROW, 0xFF343435);
        if (Page.over(left, y, 420, OptionsPage.ROW)) Page.tip(row.text);
        float free = switch (row.kind) {
            case SWITCH -> toggle(row, y);
            case CHOICE -> choice(row, y);
            case SLIDER -> slider(row, y);
            case KEY -> key(row, y);
            case PICK -> pick(row, y);
            default -> button(row, y);
        };
        if (!row.plain() && row.enabled()) {
            free -= 43;
            Page.icon(Icon.RESET, free, y + 8, 38, 16, "Reset to default", then(button -> row.reset()));
        }
        String note = row.kind == GameRow.Kind.KEY && row.clash() && waiting != row ? "Also used elsewhere" : row.note();
        if (!note.isEmpty()) {
            free -= Page.width(note, 17) + 14;
            Page.line(note, free, y + OptionsPage.ROW / 2, 17, row.kind == GameRow.Kind.KEY ? 0xFFFFB45E : Surface.QUIET);
        }
        OptionsPage.title(row.name, left, y, free);
    }

    // Each draws one control at the right end and returns where the free part of the row ends.

    private static float toggle(GameRow row, float y) {
        boolean on = row.on(), live = row.enabled();
        boolean hovered = live && Page.area(ModSide.START, y, ModSide.END - ModSide.START, OptionsPage.ROW, then(button -> row.flip()));
        Surface.toggle(Paint.x(1171), Paint.y(y + 17), on, Surface.hover(row, on), hovered ? 1 : 0);
        return 1171;
    }

    private static float choice(GameRow row, float y) {
        if (row.enabled()) {
            OptionsPage.arrow(Icon.LEFT, 927, y, row, then(button -> row.step(-1)));
            OptionsPage.arrow(Icon.RIGHT, 1191, y, row.name, then(button -> row.step(1)));
        }
        OptionsPage.chosen(row.value(), y);
        return 927;
    }

    private static float slider(GameRow row, float y) {
        float s = Paint.s, middle = y + OptionsPage.ROW / 2, from = BEGIN - 24, wide = OptionsPage.RIGHT - BEGIN;
        String value = Page.fit(row.value(), 20, 130);
        boolean hovered = Page.area(BEGIN - 10, y + 8, wide + 20, OptionsPage.ROW - 16, then(button -> { if (button == 0) held = row; }));
        Paint.begin();
        Paint.rect(Paint.x(BEGIN), Paint.y(middle - 5), wide * s, 11 * s, 0xFF222329);
        Paint.rect(Paint.x(BEGIN), Paint.y(middle - 5), wide * s, 3 * s, 0x52121317);
        Paint.end();
        float knob = BEGIN + (wide - KNOB) * (float) Math.max(0, Math.min(1, row.share()));
        Surface.raised(Paint.x(knob), Paint.y(middle - 12), KNOB * s, 22 * s, Surface.Size.SWITCH, Theme.accent(), hovered || held == row ? 1 : 0, false, true);
        Page.text(value, from - Page.wide(value, 20), Page.top(middle, 20), 20, Surface.TEXT);
        // The way back to the default is where Lunar's sliders have it, unless the value is long.
        return from - Math.max(71, Page.wide(value, 20) + 10);
    }

    private static float key(GameRow row, float y) {
        boolean mine = waiting == row;
        String label = mine ? "Press a key" : Page.fit(row.value(), 19, 180);
        Page.button(label, 1027, y + 10.5f, 200, 36, Surface.Size.SMALL, 19, mine, row, then(button -> {
            if (button == 1) row.bind(0);
            else waiting = row;
        }));
        if (Page.over(1027, y + 10.5f, 200, 36)) Page.tip(mine ? "Press a key or a mouse button. Escape clears it." : "Click, then press a key or a mouse button. Right-click to clear.");
        return 1027;
    }

    /** One of a long list, such as the languages. The one in use has a check. */
    private static float pick(GameRow row, float y) {
        boolean on = row.on();
        boolean hovered = Page.area(ModSide.START, y, ModSide.END - ModSide.START, OptionsPage.ROW, then(button -> {
            if (on) return;
            row.press();
            again();
        }));
        if (hovered && !on) Page.rect(ModSide.START, y, ModSide.END - ModSide.START, OptionsPage.ROW, 0xFF3C3C41);
        if (on) OptionsPage.glyph(Icon.CHECK, 1201, y + 17.5f, 22, true);
        float end = 1181 - Page.wide(row.value(), 20);
        Page.text(row.value(), end, Page.top(y + OptionsPage.ROW / 2, 20), 20, Surface.QUIET);
        return end;
    }

    private static float button(GameRow row, float y) {
        if (!row.enabled()) return OptionsPage.RIGHT;
        boolean sure = asked == row && System.nanoTime() - askedAt < SURE_NANOS;
        Page.button(sure ? "Sure?" : row.label, 1027, y + 10.5f, 200, 36, Surface.Size.SMALL, 19, sure, row, then(button -> {
            if (row.asks && !sure) {
                asked = row;
                askedAt = System.nanoTime();
                return;
            }
            asked = null;
            row.press();
        }));
        return 1027;
    }}
