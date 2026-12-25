package com.atw.rebrand.skin;

import com.atw.rebrand.skin.AtwMod.Kind;
import com.atw.rebrand.skin.AtwMod.Setting;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.lwjgl.input.Keyboard;

/** The options of one of our own mods, in the rows {@link OptionsPage} uses for Lunar's. */
final class AtwModPage {
    private static final float TITLE = 28;
    private static final Scroll SCROLL = new Scroll();
    private static final Set<Setting> UNFOLDED = new HashSet<>();
    private static AtwMod mod;
    private static ModAbout about;
    private static TextBox search, secret;
    /** The key row waiting for a key, or the secret being typed. */
    private static Setting editing;

    private AtwModPage() {}

    static boolean shown() { return mod != null; }

    static boolean typing() { return editing != null || search.focused(); }

    /** wanted is a setting to search for at once, or empty. A short page shows all of them anyway. */
    static void open(AtwMod chosen, ModAbout words, String wanted) {
        close();
        mod = chosen;
        about = words;
        search = new TextBox();
        if (mod.settings.size() > OptionsPage.FEW) search.set(wanted);
        secret = new TextBox();
        for (Setting setting : mod.settings) setting.forget();
        SCROLL.reset();
        ModSide.reset();
    }

    static void close() {
        if (mod != null) finish();
        mod = null;
    }

    static void wheel(int amount) { SCROLL.wheel(amount); }

    // ---- Keys and clicks ----

    /** The key Minecraft is handing out now. False leaves it to Lunar's page. */
    static boolean typed() {
        if (mod == null) return false;
        char typed = Keyboard.getEventCharacter();
        int code = Keyboard.getEventKey();
        if (editing != null && editing.kind == Kind.KEY) {
            Setting setting = editing;
            editing = null;
            if (code != Keyboard.KEY_ESCAPE) setting.set(code);
        } else if (editing != null) {
            if (code == Keyboard.KEY_RETURN || code == Keyboard.KEY_NUMPADENTER) finish();
            else secret.key(typed, code);
        } else if (search.focused()) {
            search.key(typed, code);
            SCROLL.reset();
        }
        return true;
    }

    /** Escape. True when something was being typed. */
    static boolean stop() {
        if (mod == null || !typing()) return false;
        finish();
        return true;
    }

    /** Leaving a field keeps what was typed in it. */
    private static void finish() {
        Setting setting = editing;
        editing = null;
        search.focus(false);
        if (setting == null || setting.kind != Kind.SECRET) return;
        String value = secret.text().trim();
        secret.clear();
        secret.focus(false);
        if (!value.isEmpty()) setting.set(value);
    }

    private static Page.Action then(Page.Action action) { return button -> { finish(); action.run(button); }; }

    // ---- Drawing ----

    static void draw() {
        Page.area(Room.left, Room.top, Room.width, Room.end - Room.top, then(button -> {}));
        String wanted = search.text().trim();
        List<Setting> rows = Search.rows(wanted, typed -> rows(mod, typed, UNFOLDED));
        float total = 4 - OptionsPage.GAP;
        for (Setting row : rows) total += OptionsPage.GAP + height(row);
        SCROLL.measure(total, Room.view);
        bar();
        Page.clip(Room.start, Room.list, Room.right - Room.start, Room.view);
        float y = Room.list - SCROLL.at();
        for (Setting row : rows) {
            float top = y;
            if (y < Room.end && y + height(row) > Room.list) Columns.also(also(row, wanted), () -> row(row, top));
            y += height(row) + OptionsPage.GAP;
        }
        Page.unclip();
        SCROLL.bar( Room.list, Room.view);
        ModSide.draw(mod.id, about);
        if (rows.isEmpty()) {
            String none = wanted.isEmpty() ? "Nothing to set up" : "No matching settings";
            Page.text(none, Room.across() - Page.width(none, Type.ROW) / 2, 421, Type.ROW, Surface.QUIET);
        }
    }

    /** The other word it was found by. */
    private static String also(Setting row, String wanted) {
        Search.Hit hit = row.heading() ? null : mod.fit(Search.of(wanted), row);
        return hit == null ? "" : hit.also();
    }

    private static float height(Setting row) { return row.heading() ? TITLE : OptionsPage.ROW; }

    /** Everything under an open heading; while searching, only what fits and the headings above it, the best first. */
    static List<Setting> rows(AtwMod mod, Search wanted, Set<Setting> unfolded) {
        List<Setting> rows = new ArrayList<>();
        Setting heading = null;
        for (Setting setting : mod.settings) {
            if (setting.heading()) {
                heading = setting;
                if (wanted.empty()) rows.add(setting);
            } else if (wanted.empty()) {
                if (heading == null || heading.kind == Kind.GROUP || unfolded.contains(heading)) rows.add(setting);
            } else if (mod.fit(wanted, setting) != null) {
                if (heading != null && !rows.contains(heading)) rows.add(heading);
                rows.add(setting);
            }
        }
        return wanted.empty() ? rows : Search.sorted(rows, row -> row.heading() ? 0 : 1, row -> row.heading() ? Integer.MAX_VALUE : mod.fit(wanted, row).rank());
    }

    private static void bar() {
        boolean searches = mod.settings.size() > OptionsPage.FEW, resets = mod.settings.stream().anyMatch(Setting::resettable);
        float end = mod.switchable() ? Columns.right() - 66 : Columns.right() + 16;
        ModAbout.bar(mod.name, "", end, button -> close());
        if (mod.switchable()) ModAbout.toggle(mod.on(), mod, then(button -> mod.turn(!mod.on())));
        if (resets) Page.icon(Icon.RESET, end - 48, Room.middle - 22, 44, "Reset to defaults", then(button -> { for (Setting setting : mod.settings) if (setting.resettable()) setting.reset(); }));
        if (!searches) return;
        ModsWindow.searchIcon(ModAbout.search());
        Page.area(ModAbout.search() - 6, Room.top, ModAbout.ROOM + 38, Room.BAR, then(button -> search.focus(true)));
        if (search.text().isEmpty() && !search.focused()) Page.line("Search options...", ModAbout.search() + 34, Room.middle, Type.BAR, 0xFFACACB7);
        else search.draw(ModAbout.search() + 34, Page.top(Room.middle, Type.BAR), ModAbout.ROOM, Type.BAR, false);
    }

    static void row(Setting row, float y) {
        float left = Room.start;
        if (row.kind == Kind.GROUP) { OptionsPage.heading(row.name, left + Columns.LEFT, y); return; }
        if (row.kind == Kind.FOLD) {
            OptionsPage.fold(row.name, UNFOLDED.contains(row), left, y, then(button -> { if (!UNFOLDED.remove(row)) UNFOLDED.add(row); }));
            return;
        }
        Page.rect(left, y, Room.right - left, OptionsPage.ROW, 0xFF343435);
        if (Page.over(left, y, Room.right - left, OptionsPage.ROW)) ModSide.option(row.name, about.option(row.name, row.text));
        float free = switch (row.kind) {
            case SWITCH -> toggle(row, y);
            case CHOICE -> choice(row, y);
            case KEY -> key(row, y);
            case SECRET -> secret(row, y);
            case BUTTON -> button(row, y);
            case COLOR -> color(row, y);
            default -> accent(row, y);
        };
        if (row.kind != Kind.SWITCH && row.resettable()) free = Columns.reset(free, y, then(button -> row.reset()));
        free = Columns.note(row.note(), row.note(), row.name, left, free, y, Surface.QUIET);
        OptionsPage.title(row.name, left, y, free);
    }

    // Each draws one control at the right end and returns where the free part of the row ends.

    private static float toggle(Setting row, float y) {
        boolean on = Boolean.TRUE.equals(row.get()), hovered = Page.area(Room.start, y, Room.right - Room.start, OptionsPage.ROW, then(button -> row.set(!on)));
        Columns.toggle(Columns.right(), y, on, Surface.flip(row, on), hovered);
        return Columns.right() - Columns.SWITCH;
    }

    private static float choice(Setting row, float y) {
        List<String> choices = row.choices();
        int at = choices.indexOf(row.get()), count = choices.size();
        OptionsPage.arrow(Icon.LEFT, Columns.back(), y, row, then(button -> row.set(choices.get((Math.max(at, 0) + count - 1) % count))));
        OptionsPage.arrow(Icon.RIGHT, Columns.next(), y, choices, then(button -> row.set(choices.get((at + 1) % count))));
        OptionsPage.chosen(at < 0 ? String.valueOf(row.get()) : choices.get(at), y);
        return Columns.back();
    }

    private static float key(Setting row, float y) {
        boolean waiting = editing == row;
        int code = row.get() instanceof Integer number ? number : 0;
        String label = waiting ? "Press a key" : OptionsPage.keys(Keyboard.getKeyName(code));
        Columns.button(label, y, waiting, row, then(button -> {
            if (button == 1) row.set(0);
            else editing = waiting ? null : row;
        }));
        if (Columns.overButton(y)) Page.tip("Right-click to clear");
        return Columns.right() - Columns.BUTTON;
    }

    /** Never shows the value: the mod hands over masked text, and typing shows stars. */
    private static float secret(Setting row, float y) {
        boolean typing = editing == row;
        String saved = String.valueOf(row.get());
        Page.rect(Columns.right() - 340, y + 8, 340, 40, 0xFF222329);
        Page.rect(Columns.right() - 340, y + 8, 340, 2, 0x52121317);
        Page.area(Columns.right() - 340, y + 8, 340, 41, button -> {
            if (typing) { secret.focus(true); return; }
            finish();
            editing = row;
            row.forget();
            secret.focus(true);
        });
        if (typing) secret.draw(Columns.right() - 326, Page.top(y + OptionsPage.ROW / 2, Type.ROW), 300, Type.ROW, true);
        else Page.line(saved.isEmpty() ? "Paste here" : Page.fit(saved, Type.ROW, 312), Columns.right() - 326, y + OptionsPage.ROW / 2, Type.ROW, saved.isEmpty() ? Surface.OFF : Surface.TEXT);
        if (saved.isEmpty()) return Columns.right() - 340;
        Page.icon(Icon.X, Columns.right() - 384, y + 10, 36, "Forget it", then(button -> row.set("")));
        return Columns.right() - 384;
    }

    private static float button(Setting row, float y) {
        Columns.button(row.label(), y, false, row, then(button -> { row.press(); if (row.opens().equals("hud")) HudEditor.open(); }));
        return Columns.right() - Columns.BUTTON;
    }

    /** A few colors to pick from. One that was chosen elsewhere has no frame here and stays until another is picked. */
    private static float color(Setting row, float y) {
        List<Integer> colors = row.colors();
        float side = 24, step = 34, x = Columns.right() - step * colors.size() + step - side, top = y + (OptionsPage.ROW - side) / 2, s = Paint.s;
        for (int i = 0; i < colors.size(); i++) {
            int color = colors.get(i);
            float at = x + step * i;
            boolean hovered = Page.area(at - 5, y, step, OptionsPage.ROW, then(button -> row.set(color)));
            if (Integer.valueOf(color).equals(row.get()) || hovered) {
                Paint.begin();
                Paint.outline(Paint.x(at - 4), Paint.y(top - 4), (side + 8) * s, (side + 8) * s, Math.max(1, Math.round(2 * s)), Integer.valueOf(color).equals(row.get()) ? Surface.TEXT : Surface.OFF);
                Paint.end();
            }
            Page.rect(at, top, side, side, color);
        }
        return x - 5;
    }

    private static float accent(Setting row, float y) {
        List<Theme.Accent> colors = Theme.all();
        float x = Columns.right() - 46 * colors.size() + 8, s = Paint.s;
        for (int i = 0; i < colors.size(); i++) {
            Theme.Accent color = colors.get(i);
            float at = x + 46 * i;
            boolean hovered = Page.area(at, y + 10, 38, 32, then(button -> row.set(color)));
            if (color == row.get()) {
                Paint.begin();
                Paint.outline(Paint.x(at - 4), Paint.y(y + 6), 46 * s, 44 * s, Math.max(1, Math.round(2 * s)), Surface.TEXT);
                Paint.end();
            }
            Surface.raised(Paint.x(at), Paint.y(y + 10), 38 * s, 32 * s, Surface.Size.SMALL, color, Surface.hover(color, hovered), Surface.pressed(hovered), true);
            if (hovered) Page.tip(color.label());
        }
        return x - 4;
    }
}
