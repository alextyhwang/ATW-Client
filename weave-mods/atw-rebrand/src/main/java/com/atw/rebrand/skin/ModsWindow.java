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
    static final float LEFT = 193, WIDTH = 1054, TOP = 170, BOTTOM = 634,
            /** For a page that has no use for the line with the profile below it. */
            DEEP = 713;
    private static final String[] TABS = {"Mods", "Settings", "Packs", "Shaders", "Skin", "Profiles"};
    private static Object window;
    private static final int MODS = 0, SETTINGS = 1, PACKS = 2, SHADERS = 3, SKIN = 4, PROFILES = 5;
    /** Our own page on top of Lunar's, or -1; and the tab a new window starts with. */
    private static int own = -1, first = MODS;
    private static boolean lunarUnits;
    private static long seen;

    private ModsWindow() {}

    /** Real pixels in one unit of the coordinates handed to Lunar's own controls here. */
    static float cell() { return 2 * Paint.s; }

    static Object window() { return window; }

    private static Object content() { return Lunar.get(window, WINDOW_CONTENT); }

    /** True when the window was drawn here. */
    public static boolean draw(Object shown, Object matrix) {
        if (LunarButtons.failed()) return false;
        try {
            float unit = Paint.open();
            try {
                Page.begin(shown);
                seen = System.nanoTime();
                if (shown != window) open(shown);
                float s = Paint.s;
                // Lunar only passes on clicks that fall inside these bounds.
                boolean full = own == SHADERS && ShadersPage.full();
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
                else OptionsPage.draw(window, content(), matrix);
                if (tab != SKIN && tab != SHADERS) footer(matrix);
                Page.drawTip();
            } finally {
                Paint.close();
                MenuText.useScale(unit);
            }
            return true;
        } catch (RuntimeException | LinkageError error) {
            // This window already answers to the skin; Lunar's next one will be entirely its own.
            // Queued from another thread, or it would run in the middle of this frame.
            new Thread(() -> Minecraft.getMinecraft().addScheduledTask(() -> Minecraft.getMinecraft().displayGuiScreen(null)), "ATW menu").start();
            return LunarButtons.fail(error);
        }
    }

    private static void open(Object shown) {
        window = shown;
        own = -1;
        ModsPage.reset();
        OptionsPage.reset();
        ProfilesPage.reset();
        LookPage.reset();
        PacksPage.reset();
        ShadersPage.reset();
        // Sorts out Lunar's stored order and turns on key repeat for the search fields.
        Lunar.bounds(Lunar.get(window, WINDOW_MODS), 0, 0, 500, 300);
        Lunar.onClick(window, (x, y, button) -> guarded(() -> Page.press(button) || OptionsPage.press(button)));
        Lunar.onRelease(window, (x, y, button) -> guarded(() -> ModsPage.release() | OptionsPage.release(button)));
        if (first != MODS) choose(first);
        first = MODS;
    }

    private interface Reaction { boolean happens(); }

    private static boolean guarded(Reaction reaction) {
        if (LunarButtons.failed()) return false;
        try { return reaction.happens(); }
        catch (RuntimeException | LinkageError error) {
            // One misbehaving option should not take the whole style down with it.
            ATWRebrand.log("Mods window action failed: " + error);
            return false;
        }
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
        Wordmark.draw("ATW CLIENT", Paint.x(308), Paint.y(124.5f) - Wordmark.height("ATW CLIENT", 230 * s) / 2, 230 * s);
        int tab = tab();
        for (int i = 0; i < TABS.length; i++) {
            int chosen = i;
            Page.button(TABS[i], 447 + 123 * i, 98, 113, 50, Surface.Size.NORMAL, 21, i == tab, TABS[i], button -> choose(chosen));
        }
        boolean close = Page.area(1204, 101.5f, 43, 43, button -> close());
        Surface.iconButton(Icon.X, Paint.x(1204), Paint.y(101.5f), 43 * s, 43 * s, 20, Icon.X, close);
    }

    private static void choose(int tab) {
        if (tab != PACKS) PacksPage.leave();
        if (tab == MODS) showMods();
        else if (tab == SETTINGS) show(Lunar.get(window, WINDOW_SETTINGS), 1);
        else own = tab;
    }

    private static GuiScreen before() { return Lunar.call(Lunar.get(window, WINDOW_PARENT), SCREEN_BEFORE); }

    /** One step back, to the HUD editor. */
    private static void close() {
        PacksPage.leave();
        GuiScreen before = before();
        seen = 0;
        Minecraft.getMinecraft().displayGuiScreen(before);
    }

    /** The editor to return to when Lunar replaces this window with a new one. Null while the window is not open. */
    static GuiScreen editorBehind() {
        if (window == null || System.nanoTime() - seen > 1_000_000_000L) return null;
        seen = 0;
        return before();
    }

    /** True when shown is the game screen around this window, which Escape then closes. */
    static boolean escape(Object shown) {
        Object inner = Lunar.get(shown, GAME_SCREEN);
        if (Lunar.is(inner, WRAPPED_MENU)) inner = Lunar.get(inner, WRAPPED_SCREEN);
        if (window == null || inner != Lunar.get(window, WINDOW_PARENT)) return false;
        if (own == SHADERS && ShadersPage.back()) return true;
        close();
        return true;
    }

    private static void footer(Object matrix) {
        Object active = null;
        int index = 0, at = 0;
        Map<Object, Object> all = Lunar.get(window, WINDOW_PROFILES);
        for (Object profile : all.keySet()) {
            if (Lunar.<Boolean>call(profile, "isActive")) { active = profile; index = at; }
            at++;
        }
        if (active != null) ProfilesPage.icon(active, index, LEFT, 669, 30, matrix);
        String text = (active == null ? "" : Page.fit(Lunar.call(active, "getDisplayName"), 19, 420) + "   /   ") + ModsPage.enabled(window) + " enabled";
        Page.text(text, 235, 673.6f, 19, Surface.QUIET);
    }

    // ---- Shared by the pages ----

    /** The dark bar with a search field on its left. */
    static void searchBar(Object field, String hint) {
        Page.rect(LEFT, TOP, WIDTH, 70, 0xFF1B1B1E);
        search(field, hint, 207, 270);
    }

    static void search(Object field, String hint, float x, float room) {
        float s = Paint.s, start = Paint.x(x + 34);
        String text = Lunar.call(field, "getText");
        boolean focused = Lunar.call(field, FIELD_FOCUSED);
        searchIcon(x);
        // Lunar finds the clicked letter from these bounds; its text starts 16 units in.
        Lunar.bounds(field, start / cell() - 16, Paint.y(184) / cell(), room * s / cell() + 16, 42 * s / cell());
        Page.area(x - 6, 180, room + 38, 50, button -> Lunar.call(field, PRESS, Page.mouseX / cell(), Page.mouseY / cell(), button));
        if (text.isEmpty() && !focused) { Page.text(hint, x + 34, 194, 21, 0xFFACACB7); return; }
        typed(text, Math.min(text.length(), Lunar.<Integer>call(field, FIELD_CARET)), Math.min(text.length(), Lunar.<Integer>call(field, FIELD_SELECT)), focused, x + 34, 194, room, 21);
    }

    static void searchIcon(float x) {
        Paint.begin();
        Icon.SEARCH.draw(Paint.x(x), Paint.y(195), 20 * Paint.s, 1);
        Paint.end();
    }

    /** Text being edited, with its caret and selection. */
    static void typed(String text, int caret, int other, boolean focused, float x, float y, float room, float type) {
        float s = Paint.s, size = Type.size(type * s), start = Paint.x(x), top = Paint.y(y);
        // Keep the caret in view when the text is wider than the field.
        int from = 0;
        while (from < caret && Type.canDraw(text.substring(from, caret)) && Type.width(text.substring(from, caret), size) > (room - 14) * s) from++;
        int to = text.length();
        while (to > caret && Type.canDraw(text.substring(from, to)) && Type.width(text.substring(from, to), size) > room * s) to--;
        String visible = text.substring(from, to);
        if (caret != other) {
            float a = start + part(visible, Math.max(0, Math.min(caret, other) - from), size), b = start + part(visible, Math.min(visible.length(), Math.max(caret, other) - from), size);
            Paint.begin();
            Paint.rect(a, top - 4 * s, b - a, 25 * s, 0xB0000000 | Theme.accent().middle);
            Paint.end();
        }
        if (!visible.isEmpty()) Page.text(visible, x, y, type, Surface.TEXT);
        if (focused && System.currentTimeMillis() / 500 % 2 == 0) {
            Paint.begin();
            Paint.rect(start + part(visible, caret - from, size) + s, top - 3 * s, Math.max(1, 2 * s), 22 * s, Surface.TEXT);
            Paint.end();
        }
    }

    private static float part(String text, int end, float size) {
        String before = text.substring(0, end);
        return before.isEmpty() || !Type.canDraw(before) ? 0 : Type.width(before, size);
    }

    /** Runs Lunar's own drawing in a grid that follows the design's scale instead of the GUI's. */
    static void inLunarUnits(Runnable drawing) {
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
            else return OptionsPage.wheel(amount);
            return true;
        });
    }

    /** Typing would otherwise reach the page hidden behind Profiles or one of our own mods. */
    public static boolean ignoresKeys() { return !LunarButtons.failed() && (own == PACKS ? guarded(PacksPage::typed) || true : own == SHADERS ? guarded(() -> ShadersPage.key(org.lwjgl.input.Keyboard.getEventKey())) || true : own >= 0 || guarded(AtwModPage::typed)); }

    static Object client(Object neighbor) { return Lunar.call(Lunar.type(neighbor, CLIENT), CLIENT_GET); }

    /** Lunar's window builds the editor for its own Edit HUD button; the main and game menus borrow it. */
    static void openEditor() {
        Object screen = Lunar.create(Lunar.type(Minecraft.getMinecraft(), WINDOW_SCREEN), new Object[]{null});
        Lunar.call(Lunar.get(Lunar.get(screen, SCREEN_WINDOW), WINDOW_EDIT), PRESS, 0f, 0f, 0);
    }

    /** Likewise, Lunar's HUD editor knows how to open the window over the screen showing now. */
    static void openMods(boolean settings) {
        openAt(settings ? SETTINGS : MODS);
    }

    static boolean openPacks() { return openAt(PACKS); }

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
