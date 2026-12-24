package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import com.atw.rebrand.ATWRebrand;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;

/**
 * The design's Mods, Settings and Profiles window. Lunar still owns the pages, their options and
 * the saving; this draws them in one fixed frame and sends clicks back to them.
 */
public final class ModsWindow {
    static final float LEFT = 193, WIDTH = 1054, TOP = 170, END = 713,
            /** The dark bar at the top of a page, and the list below it. */
            BAR = 48, MIDDLE = TOP + BAR / 2, INSET = 20, LIST = TOP + BAR + 12, VIEW = END - LIST;
    private static final String[] TABS = {"Mods", "Settings", "Packs", "Shaders", "Skin", "Profiles"};
    private static Object window;
    private static final int MODS = 0, SETTINGS = 1, PACKS = 2, SHADERS = 3, SKIN = 4, PROFILES = 5;
    /** Our own page on top of Lunar's, or -1; and the tab a new window starts with. */
    private static int own = -1, first = MODS;
    private static boolean lunarUnits;
    /** Lunar looks at its keys once a tick, so in the game it still sees the press that just closed the window. */
    private static final long SAME_PRESS = 200_000_000L;
    private static long seen, closedByKey = System.nanoTime() - SAME_PRESS;
    /** The game's screen around the window, which other pages lead back to. */
    private static GuiScreen view;

    private ModsWindow() {}

    /** Real pixels in one unit of the coordinates handed to Lunar's own controls here. */
    static float cell() { return 2 * Paint.s; }

    /** Whether Lunar draws one of its options in one of our rows now. */
    static boolean lunarUnits() { return lunarUnits; }

    static Object window() { return window; }

    static Object content() { return Lunar.get(window, WINDOW_CONTENT); }

    /** True when the window was drawn here. */
    public static boolean draw(Object shown, Object matrix) {
        if (LunarButtons.failed()) return false;
        try {
            float unit = Paint.open();
            try {
                Page.begin(shown);
                seen = System.nanoTime();
                view = Minecraft.getMinecraft().currentScreen;
                if (shown != window) open(shown);
                boolean full = own == SHADERS && ShadersPage.full();
                Paint.roomy(!full);
                // Lunar only passes on clicks that fall inside these bounds, so they need the scale the window is drawn with.
                float s = Paint.s;
                Lunar.set(window, "x", full ? 0f : Paint.x(168) / unit);
                Lunar.set(window, "y", full ? 0f : Paint.y(73) / unit);
                Lunar.set(window, "width", full ? Paint.windowWidth() / unit : 1104 * s / unit);
                Lunar.set(window, "height", full ? Paint.windowHeight() / unit : 672 * s / unit);
                if (full) {
                    MenuText.useScale(cell());
                    ShadersPage.draw();
                    return true;
                }
                // Also covers the sample HUD Lunar shows behind its menus.
                Backdrop.window();
                MenuText.useScale(cell());
                frame();
                int tab = tab();
                if (tab == PACKS) PacksPage.draw();
                else if (tab == SHADERS) ShadersPage.draw();
                else if (tab == SKIN) LookPage.draw();
                else if (tab == PROFILES) ProfilesPage.draw(window, matrix);
                else if (Lunar.is(content(), MODS_PAGE)) ModsPage.draw(content());
                else if (Lunar.is(content(), SETTINGS_PAGE)) SettingsPage.draw(content(), matrix);
                else OptionsPage.draw(window, content(), matrix);
                Page.drawTip();
            } finally {
                Paint.roomy(false);
                Paint.close();
                MenuText.useScale(unit);
            }
            return true;
        } catch (RuntimeException | LinkageError error) {
            // This window already answers to the skin; Lunar's next one will be entirely its own.
            // Queued from another thread, or it would run in the middle of this frame.
            new Thread(() -> Minecraft.getMinecraft().addScheduledTask(() -> Minecraft.getMinecraft().displayGuiScreen(GameActions.inWorld() ? new net.minecraft.client.gui.GuiIngameMenu() : null)), "ATW menu").start();
            return LunarButtons.fail(error);
        }
    }

    private static void open(Object shown) {
        window = shown;
        own = -1;
        ModsPage.reset();
        OptionsPage.reset();
        SettingsPage.reset();
        ProfilesPage.reset();
        LookPage.reset();
        PacksPage.reset();
        ShadersPage.reset();
        // Sorts out Lunar's stored order and turns on key repeat for the search fields.
        Lunar.bounds(Lunar.get(window, WINDOW_MODS), 0, 0, 500, 300);
        Lunar.onClick(window, (x, y, button) -> guarded(() -> settings() && SettingsPage.grab(button) || clicked(button)));
        Lunar.onRelease(window, (x, y, button) -> guarded(() -> ModsPage.release() | OptionsPage.release(button)));
        if (first != MODS) choose(first);
        first = MODS;
    }

    private static boolean clicked(int button) {
        boolean used = Page.press(button) || OptionsPage.press(button);
        if (settings()) SettingsPage.clicked();
        return used;
    }

    /** True while the Settings tab itself is shown, not one of Lunar's pages in it. */
    private static boolean settings() { return own < 0 && Lunar.is(content(), SETTINGS_PAGE); }

    private interface Reaction { boolean happens(); }

    private static boolean guarded(Reaction reaction) {
        if (LunarButtons.failed()) return false;
        // Clicks are looked up at the scale the window was drawn with.
        Paint.roomy(!(own == SHADERS && ShadersPage.full()));
        try { return reaction.happens(); }
        catch (RuntimeException | LinkageError error) {
            // One misbehaving option should not take the whole style down with it.
            ATWRebrand.log("Mods window action failed: " + error);
            return false;
        } finally { Paint.roomy(false); }
    }

    private static int tab() {
        if (own >= 0) return own;
        Object content = content();
        return Lunar.is(content, MODS_PAGE) || Lunar.is(content, MOD_PAGE) ? MODS : SETTINGS;
    }

    static void show(Object page, int lunarTab) {
        own = -1;
        Lunar.call(window, WINDOW_OPEN, page);
        Lunar.call(window, WINDOW_SELECT, lunarTab);
    }

    static void showMods() {
        AtwModPage.close();
        show(Lunar.get(window, WINDOW_MODS), 0);
    }

    private static void frame() {
        float s = Paint.s, left = Paint.x(168), top = Paint.y(73), width = 1104 * s, height = 664 * s;
        Paint.begin();
        Paint.softShadow(left, top + 22 * s, width, height, 70 * s, 0x6606071E);
        Paint.rect(left, top + height, width, 8 * s, 0xFF151519);
        Paint.rect(left, top, width, height, 0xFF252526);
        Paint.end();
        // Level with the tabs beside it, raised edge included.
        float room = 240 * s;
        Wordmark.draw("ATW CLIENT", Paint.x(LEFT) + Wordmark.width("ATW CLIENT", room) / 2f, Paint.y(124.5f) - Wordmark.height("ATW CLIENT", room) / 2, room);
        int tab = tab();
        float letters = Type.together(Type.BAR, 90 * s, TABS);
        for (int i = 0; i < TABS.length; i++) {
            int chosen = i;
            Page.lettered(TABS[i], 447 + 123 * i, 98, 113, 50, Surface.Size.NORMAL, letters, i == tab, TABS[i], button -> choose(chosen));
        }
        boolean close = Page.area(1204, 101.5f, 43, 43, button -> close());
        Surface.iconButton(Icon.X, Paint.x(1204), Paint.y(101.5f), 43 * s, 43 * s, 20, Icon.X, close);
    }

    private static void choose(int tab) {
        if (tab != PACKS) PacksPage.leave();
        // A mod's page left open behind another tab would go on taking every key (ignoresKeys).
        AtwModPage.close();
        if (tab == MODS) showMods();
        else if (tab == SETTINGS) show(Lunar.get(window, WINDOW_SETTINGS), 1);
        else own = tab;
    }

    static void showSettings() { choose(SETTINGS); }

    static void showPacks() { choose(PACKS); }

    static void showShaders() { choose(SHADERS); }

    static void showSkin() { choose(SKIN); }

    private static GuiScreen before() { return Lunar.call(Lunar.get(window, WINDOW_PARENT), SCREEN_BEFORE); }

    /** One step back: to the menu the window was opened from, or to the game. */
    static void close() {
        // What was chosen on this page counts.
        PacksPage.leave();
        GuiScreen before = before();
        seen = 0;
        Minecraft.getMinecraft().displayGuiScreen(before);
    }

    /**
     * Lunar opens its HUD editor for the menu's key, in the game and in this window. In the game that is right. True when the key was
     * pressed in the window: then the window closes instead. editor is the screen Lunar just opened.
     */
    static boolean key(GuiScreen editor) {
        boolean again = System.nanoTime() - closedByKey < SAME_PRESS;
        if (!drawn() && !again) return false;
        // Lunar expects to hear that its editor is gone.
        editor.onGuiClosed();
        if (!drawn()) {
            Minecraft.getMinecraft().displayGuiScreen(null);
            return true;
        }
        // The key can also be a capital letter in a search, or the new key of an option.
        if (typing()) {
            Minecraft.getMinecraft().currentScreen = null;
            Minecraft.getMinecraft().displayGuiScreen(view);
        } else {
            Minecraft.getMinecraft().currentScreen = null;
            close();
        }
        return true;
    }

    private static boolean typing() {
        if (LunarButtons.failed()) return false;
        try {
            Object content = content();
            if (own == PACKS) return PacksPage.typing();
            if (own >= 0) return false;
            if (Lunar.is(content, MODS_PAGE)) return AtwModPage.shown() ? AtwModPage.typing() : Lunar.<Boolean>call(Lunar.<Object>get(content, PAGE_SEARCH), FIELD_FOCUSED);
            if (Lunar.is(content, MOD_PAGE)) return Lunar.<Boolean>call(content, "isEditing") || OptionsPage.typing() || Lunar.<Boolean>call(Lunar.<Object>get(content, MOD_PAGE_SEARCH), FIELD_FOCUSED);
            return settings() && SettingsPage.typing();
        } catch (RuntimeException | LinkageError error) {
            ATWRebrand.log("Nobody knows whether something is typed: " + error);
            return false;
        }
    }

    /** True when shown is the game screen around this window, which Escape then closes. */
    static boolean escape(Object shown) {
        Object inner = Lunar.get(shown, GAME_SCREEN);
        if (Lunar.is(inner, WRAPPED_MENU)) inner = Lunar.get(inner, WRAPPED_SCREEN);
        if (window == null || inner != Lunar.get(window, WINDOW_PARENT)) return false;
        if (own == SHADERS && ShadersPage.back() || settings() && SettingsPage.back()) return true;
        if (own < 0 && tab() == SETTINGS && !settings()) showSettings();
        else close();
        return true;
    }

    // ---- Shared by the pages ----

    /** The dark bar with a search field on its left. */
    static void searchBar(Object field, String hint) {
        Page.rect(LEFT, TOP, WIDTH, BAR, 0xFF1B1B1E);
        search(field, hint, LEFT + INSET, 270);
    }

    static void search(Object field, String hint, float x, float room) {
        float s = Paint.s, start = Paint.x(x + 34);
        String text = Lunar.call(field, "getText");
        boolean focused = Lunar.call(field, FIELD_FOCUSED);
        searchIcon(x);
        // Lunar finds the clicked letter from these bounds; its text starts 16 units in.
        Lunar.bounds(field, start / cell() - 16, Paint.y(TOP + 3) / cell(), room * s / cell() + 16, 42 * s / cell());
        Page.area(x - 6, TOP, room + 38, BAR, button -> Lunar.call(field, PRESS, Page.mouseX / cell(), Page.mouseY / cell(), button));
        if (text.isEmpty() && !focused) { Page.line(hint, x + 34, MIDDLE, 21, 0xFFACACB7); return; }
        typed(text, Math.min(text.length(), Lunar.<Integer>call(field, FIELD_CARET)), Math.min(text.length(), Lunar.<Integer>call(field, FIELD_SELECT)), focused, x + 34, Page.top(MIDDLE, 21), room, 21);
    }

    static void searchIcon(float x) {
        Paint.begin();
        Icon.SEARCH.draw(Paint.x(x), Paint.y(MIDDLE - 10), 20 * Paint.s, 1);
        Paint.end();
    }

    /** Text being edited, with its caret and selection. */
    static void typed(String text, int caret, int other, boolean focused, float x, float y, float room, float type) {
        float s = Paint.s, size = Type.of(type), start = Paint.x(x);
        // Keep the caret in view when the text is wider than the field.
        int from = 0;
        while (from < caret && Type.canDraw(text.substring(from, caret)) && Type.width(text.substring(from, caret), size) > (room - 14) * s) from++;
        int to = text.length();
        while (to > caret && Type.canDraw(text.substring(from, to)) && Type.width(text.substring(from, to), size) > room * s) to--;
        String visible = text.substring(from, to);
        if (caret != other) {
            float a = start + part(visible, Math.max(0, Math.min(caret, other) - from), size), b = start + part(visible, Math.min(visible.length(), Math.max(caret, other) - from), size);
            // Every letter ends with a gap of an eighth of its size; the same gap goes in front.
            Page.mark(a - size / 8, b - a + size / 8, y, type, 5, 0xB0000000 | Theme.accent().middle);
        }
        if (!visible.isEmpty()) Page.text(visible, x, y, type, Surface.TEXT);
        if (focused && System.currentTimeMillis() / 500 % 2 == 0) Page.mark(Math.round(start + part(visible, caret - from, size)), Math.max(1, Math.round(2 * s)), y, type, 3, Surface.TEXT);
    }

    private static float part(String text, int end, float size) {
        String before = text.substring(0, end);
        return before.isEmpty() || !Type.canDraw(before) ? 0 : Type.width(before, size);
    }

    /** Runs Lunar's own drawing in a grid that follows the design's scale instead of the GUI's. */
    static void inLunarUnits(Runnable drawing) {
        if (Paint.dry()) return;
        GlStateManager.pushMatrix();
        GlStateManager.scale(cell(), cell(), 1);
        GlStateManager.enableAlpha();
        lunarUnits = true;
        try { drawing.run(); }
        finally {
            lunarUnits = false;
            GlStateManager.popMatrix();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.disableAlpha();
            GlStateManager.color(1, 1, 1, 1);
        }
    }

    /** Lunar clips in its own GUI scale, which would miss a control drawn in {@link #inLunarUnits}. */
    public static boolean clip(int left, int top, int right, int bottom) {
        if (lunarUnits) Page.clipLunar(left * cell(), top * cell(), right * cell(), bottom * cell());
        return lunarUnits;
    }

    static List<Object> list(Collection<?> source) { return new ArrayList<>(source); }

    // ---- Called from Lunar's window ----

    /** The wheel goes to the list on screen. */
    public static boolean wheel(int amount) {
        if (LunarButtons.failed() || amount == 0) return false;
        return guarded(() -> {
            if (tab() == PACKS) PacksPage.wheel(amount);
            else if (tab() == SHADERS) ShadersPage.wheel(amount);
            else if (tab() == SKIN) LookPage.wheel(amount);
            else if (tab() == PROFILES) ProfilesPage.wheel(amount);
            else if (Lunar.is(content(), MODS_PAGE)) ModsPage.wheel(amount);
            else if (settings()) SettingsPage.wheel(amount);
            else return OptionsPage.wheel(amount);
            return true;
        });
    }

    /** Typing would otherwise reach the page hidden behind Profiles or one of our own mods. key is Lunar's name for it. */
    public static boolean ignoresKeys(Object key) { return !LunarButtons.failed() && (!drawn() || guarded(() -> closing(key)) || own == PACKS ? guarded(PacksPage::typed) || true : own == SHADERS ? guarded(() -> ShadersPage.key(org.lwjgl.input.Keyboard.getEventKey())) || true : own >= 0 || guarded(settings() ? SettingsPage::typed : AtwModPage::typed) || guarded(ModsWindow::noLetter)); }

    static void closedByKey() { closedByKey = System.nanoTime(); }

    /** The menu's key closes the window too, unless it is a capital letter in a search or the new key of an option. */
    private static boolean closing(Object key) {
        if (key == null || org.lwjgl.input.Keyboard.isRepeatEvent() || !key.toString().equals(menuKey()) || typing()) return false;
        close();
        closedByKey = System.nanoTime();
        return true;
    }

    /** False until the first frame of a window: the key Minecraft hands out then is the one that opened it. */
    private static boolean drawn() { return window != null && System.nanoTime() - seen < 1_000_000_000L; }

    /** Lunar's Mods page starts a search with any key, even the one that opened it. Only letters should. */
    private static boolean noLetter() {
        return Lunar.is(content(), MODS_PAGE) && org.lwjgl.input.Keyboard.getEventCharacter() < ' ' && !Lunar.<Boolean>call(Lunar.<Object>get(content(), PAGE_SEARCH), FIELD_FOCUSED);
    }

    static Object client(Object neighbor) { return Lunar.call(Lunar.type(neighbor, CLIENT), CLIENT_GET); }

    /** Lunar's window builds the editor for its own Edit HUD button; this one borrows it. */
    static void openEditor() {
        Object screen = Lunar.create(Lunar.type(Minecraft.getMinecraft(), WINDOW_SCREEN), new Object[]{null});
        Lunar.call(Lunar.get(Lunar.get(screen, SCREEN_WINDOW), WINDOW_EDIT), PRESS, 0f, 0f, 0);
    }

    /** Likewise, Lunar's HUD editor knows how to open the window over the screen showing now. Closing the window leads back to that screen, or to the game if there was none. */
    static boolean openMods(boolean settings) { return openAt(settings ? SETTINGS : MODS); }

    static boolean openPacks() { return openAt(PACKS); }

    /** The Settings tab at one of the groups in {@link SettingsSide}, and there at a heading, or at the top without one. */
    static boolean openSettings(String group, String heading) {
        SettingsPage.startAt(group, heading);
        return openAt(SETTINGS);
    }

    private static boolean openAt(int tab) {
        first = tab;
        return guarded(() -> {
            Object editor = Lunar.create(Lunar.type(Minecraft.getMinecraft(), HUD_SCREEN));
            return Lunar.call(Lunar.get(editor, HUD_MODS), PRESS, 0f, 0f, 0);
        });
    }

    /** The key set as "Mod menu" in Lunar's controls, such as KEY_RSHIFT. */
    static String menuKey() {
        return Lunar.call(Lunar.call(Lunar.call(Lunar.call(client(Minecraft.getMinecraft()), CLIENT_SETTINGS), KEY_SETTINGS), MENU_KEY), "get");
    }
}
