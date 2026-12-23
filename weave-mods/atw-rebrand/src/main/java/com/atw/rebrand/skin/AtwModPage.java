package com.atw.rebrand.skin;

import com.atw.rebrand.skin.AtwMod.Kind;
import com.atw.rebrand.skin.AtwMod.Setting;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.lwjgl.input.Keyboard;

/** The options of one of our own mods, in the rows {@link OptionsPage} uses for Lunar's. */
final class AtwModPage {
    private static final float TITLE = 26;
    private static final Scroll SCROLL = new Scroll();
    private static final Set<Setting> UNFOLDED = new HashSet<>();
    private static AtwMod mod;
    private static ModAbout about;
    /** Goes straight to the settings once the page knows where they are. */
    private static boolean toSettings;
    private static TextBox search, secret;
    /** The key row waiting for a key, or the secret being typed. */
    private static Setting editing;

    private AtwModPage() {}

    static boolean shown() { return mod != null; }

    static void open(AtwMod chosen, ModAbout words, boolean settings) {
        close();
        mod = chosen;
        about = words;
        toSettings = settings;
        search = new TextBox();
        secret = new TextBox();
        for (Setting setting : mod.settings) setting.forget();
        SCROLL.reset();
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
        Page.area(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.BOTTOM - ModsWindow.TOP, then(button -> {}));
        String wanted = search.text().trim().toLowerCase(Locale.ROOT);
        List<Setting> rows = rows(mod, wanted, UNFOLDED);
        // Whoever searches wants the settings.
        float words = wanted.isEmpty() ? about.height() : -OptionsPage.GAP, total = words + 4;
        for (Setting row : rows) total += OptionsPage.GAP + height(row);
        if (toSettings) SCROLL.jump(words + OptionsPage.GAP);
        toSettings = false;
        SCROLL.measure(total, 378);
        bar(wanted.isEmpty() ? words + OptionsPage.GAP : 0);
        Page.clip(ModsWindow.LEFT, 256, ModsWindow.WIDTH, 378);
        float y = 256 - SCROLL.at();
        if (wanted.isEmpty()) about.draw(mod.id, mod.switchable() ? "" : "Always on, because the client relies on it", y);
        y += words + OptionsPage.GAP;
        for (Setting row : rows) {
            if (y < 634 && y + height(row) > 256) row(row, y);
            y += height(row) + OptionsPage.GAP;
        }
        Page.unclip();
        SCROLL.bar(1256, 256, 378);
        if (rows.isEmpty() && !wanted.isEmpty()) {
            String none = "No matching settings";
            Page.text(none, 720 - Page.width(none, 24) / 2, 420, 24, Surface.TEXT);
        }
    }

    private static float height(Setting row) { return row.heading() ? TITLE : OptionsPage.ROW; }

    /** Everything under an open heading; while searching, only what fits and the headings above it. */
    static List<Setting> rows(AtwMod mod, String wanted, Set<Setting> unfolded) {
        List<Setting> rows = new ArrayList<>();
        Setting heading = null;
        for (Setting setting : mod.settings) {
            if (setting.heading()) {
                heading = setting;
                if (wanted.isEmpty()) rows.add(setting);
            } else if (wanted.isEmpty()) {
                if (heading == null || heading.kind == Kind.GROUP || unfolded.contains(heading)) rows.add(setting);
            } else if (setting.matches(wanted)) {
                if (heading != null && !rows.contains(heading)) rows.add(heading);
                rows.add(setting);
            }
        }
        return rows;
    }

    /** settings is where they start on the page, or 0 when they are all there is. */
    private static void bar(float settings) {
        Page.rect(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, 70, 0xFF1B1B1E);
        Page.icon(Icon.LEFT, 200, 184, 42, 20, "All mods", button -> close());
        Page.text(mod.name, 252, 194.5f, 21, Surface.TEXT);
        if (mod.settings.isEmpty()) return;
        Page.icon(Icon.RESET, 1191, 184, 42, 20, "Reset to defaults", then(button -> { for (Setting setting : mod.settings) if (setting.resettable()) setting.reset(); }));
        if (settings > 0) ModAbout.jump(SCROLL, settings, 872);
        ModsWindow.searchIcon(900);
        Page.area(894, 180, 278, 50, then(button -> search.focus(true)));
        if (search.text().isEmpty() && !search.focused()) Page.text("Search options...", 934, 194, 21, 0xFFACACB7);
        else search.draw(934, 194, 240, 21, false);
    }

    private static void row(Setting row, float y) {
        float left = ModsWindow.LEFT;
        if (row.kind == Kind.GROUP) { OptionsPage.heading(row.name, left, y); return; }
        if (row.kind == Kind.FOLD) {
            OptionsPage.fold(row.name, UNFOLDED.contains(row), left, y, then(button -> { if (!UNFOLDED.remove(row)) UNFOLDED.add(row); }));
            return;
        }
        Page.rect(left, y, ModsWindow.WIDTH, OptionsPage.ROW, 0xFF343435);
        if (Page.over(left, y, 420, OptionsPage.ROW)) Page.tip(row.text);
        float free = switch (row.kind) {
            case SWITCH -> toggle(row, y);
            case CHOICE -> choice(row, y);
            case KEY -> key(row, y);
            case SECRET -> secret(row, y);
            case BUTTON -> button(row, y);
            default -> accent(row, y);
        };
        if (row.kind != Kind.SWITCH && row.resettable()) {
            free -= 43;
            Page.icon(Icon.RESET, free, y + 14, 38, 16, "Reset to default", then(button -> row.reset()));
        }
        OptionsPage.title(row.name, left, y, 440);
        String note = Page.fit(row.note(), 17, free - 24 - 660);
        if (!note.isEmpty()) Page.text(note, free - 24 - Page.width(note, 17), y + 27, 17, Surface.QUIET);
    }

    // Each draws one control at the right end and returns where the free part of the row ends.

    private static float toggle(Setting row, float y) {
        boolean on = Boolean.TRUE.equals(row.get()), hovered = Page.area(ModsWindow.LEFT, y, ModsWindow.WIDTH, OptionsPage.ROW, then(button -> row.set(!on)));
        Surface.toggle(Paint.x(1171), Paint.y(y + 23), on, Surface.hover(row, on), hovered ? 1 : 0);
        return 1171;
    }

    private static float choice(Setting row, float y) {
        List<String> choices = row.choices();
        int at = choices.indexOf(row.get()), count = choices.size();
        OptionsPage.arrow(Icon.LEFT, 927, y, row, then(button -> row.set(choices.get((Math.max(at, 0) + count - 1) % count))));
        OptionsPage.arrow(Icon.RIGHT, 1191, y, choices, then(button -> row.set(choices.get((at + 1) % count))));
        OptionsPage.chosen(at < 0 ? "" : choices.get(at), y);
        return 927;
    }

    private static float key(Setting row, float y) {
        boolean waiting = editing == row;
        int code = row.get() instanceof Integer number ? number : 0;
        String label = waiting ? "Press a key" : Page.fit(OptionsPage.keys(Keyboard.getKeyName(code)), 19, 180);
        Page.button(label, 1027, y + 13, 200, 36, Surface.Size.SMALL, 19, waiting, row, then(button -> {
            if (button == 1) row.set(0);
            else editing = waiting ? null : row;
        }));
        if (Page.over(1027, y + 13, 200, 36)) Page.tip("Click, then press a key. Right-click to clear.");
        return 1027;
    }

    /** Never shows the value: the mod hands over masked text, and typing shows stars. */
    private static float secret(Setting row, float y) {
        boolean typing = editing == row;
        String saved = String.valueOf(row.get());
        Page.rect(887, y + 14, 340, 41, 0xFF222329);
        Page.rect(887, y + 14, 340, 3, 0x52121317);
        Page.area(887, y + 14, 340, 41, button -> {
            if (typing) return;
            finish();
            editing = row;
            row.forget();
            secret.focus(true);
        });
        if (typing) secret.draw(901, y + 26, 300, 19, true);
        else Page.text(saved.isEmpty() ? "Paste here" : saved, 901, y + 26, 19, saved.isEmpty() ? Surface.OFF : Surface.TEXT);
        if (Page.over(887, y + 14, 340, 41)) Page.tip("Click, paste with Ctrl + V, then press Enter.");
        if (saved.isEmpty()) return 887;
        Page.icon(Icon.X, 844, y + 14, 38, 14, "Forget it", then(button -> row.set("")));
        return 844;
    }

    private static float button(Setting row, float y) {
        Page.button(row.label(), 1027, y + 13, 200, 36, Surface.Size.SMALL, 19, false, row, then(button -> row.press()));
        return 1027;
    }

    private static float accent(Setting row, float y) {
        List<Theme.Accent> colors = Theme.all();
        float x = OptionsPage.RIGHT - 46 * colors.size() + 8, s = Paint.s;
        for (int i = 0; i < colors.size(); i++) {
            Theme.Accent color = colors.get(i);
            float at = x + 46 * i;
            boolean hovered = Page.area(at, y + 16, 38, 32, then(button -> row.set(color)));
            if (color == row.get()) {
                Paint.begin();
                Paint.outline(Paint.x(at - 4), Paint.y(y + 12), 46 * s, 44 * s, Math.max(1, Math.round(2 * s)), Surface.TEXT);
                Paint.end();
            }
            Surface.raised(Paint.x(at), Paint.y(y + 16), 38 * s, 32 * s, Surface.Size.SMALL, color, Surface.hover(color, hovered), Surface.pressed(hovered), true);
            if (hovered) Page.tip(color.label());
        }
        return x - 4;
    }
}
