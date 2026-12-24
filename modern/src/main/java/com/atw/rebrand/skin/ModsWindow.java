package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;
import com.atw.modern.link.Bridge;
import com.atw.modern.link.LunarMods;
import com.atw.modern.menu.AtwScreen;
import com.atw.modern.old.Keyboard;
import com.atw.modern.old.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * The design's window with its six tabs, for everything there is to set up. Packs, Shaders and Skin are the
 * very pages of 1.8.9; Mods and Settings show Lunar's and Minecraft's next to ours. Profiles and the places of
 * things on screen are left to Lunar's own editor. It opens from the main menu, the game menu
 * ({@link PauseMenu}) or the game, and closing it leads back there.
 */
public final class ModsWindow extends AtwScreen {
    static final float LEFT = 193, WIDTH = 1054, TOP = 170, END = 713,
            /** The dark bar at the top of a page, and the list below it. */
            BAR = 48, MIDDLE = TOP + BAR / 2, INSET = 20, LIST = TOP + BAR + 12, VIEW = END - LIST;
    private static final String[] TABS = {"Mods", "Settings", "Packs", "Shaders", "Skin", "Profiles"};
    static final int MODS = 0, SETTINGS = 1, PACKS = 2, SHADERS = 3, SKIN = 4, PROFILES = 5;
    private int tab;

    private ModsWindow(Screen parent, int tab) {
        super("ATW Options", parent);
        this.tab = tab;
    }

    /** Typing searches right away here, without a click on the field, so letters are wanted as long as the window is open. */
    @Override protected void init() { Mc.typing(this, true); }

    /** Closing the window leads back to parent, or into the game when that is null. */
    static void open(Screen parent, int tab) {
        Minecraft.getMinecraft().refreshSettings();
        ModsPage.reset();
        SettingsPage.reset();
        PacksPage.reset();
        ShadersPage.reset();
        LookPage.reset();
        LunarMods.forget();
        TextBox.leave();
        Mc.open(new ModsWindow(parent, tab));
    }

    /** The settings of the open world, with hosting it first. */
    static void openWorld(Screen parent) {
        open(parent, SETTINGS);
        SettingsPage.choose(SettingsSide.WORLD);
    }

    public static void openMods(Screen parent) { open(parent, MODS); }

    public static void openPacks(Screen parent) { open(parent, PACKS); }

    public static void openSkin(Screen parent) { open(parent, SKIN); }

    /** The shared Packs page asks this from Minecraft's options on 1.8.9; {@link com.atw.modern.menu.Menus} does it here. */
    static boolean openPacks() { return false; }

    @Override protected boolean press(int button) { return tab == SETTINGS && OptionRows.mouse(button) || Press.at(button); }

    @Override protected void wheel(int amount) {
        if (tab == PACKS) PacksPage.wheel(amount);
        else if (tab == SHADERS) ShadersPage.wheel(amount);
        else if (tab == SKIN) LookPage.wheel(amount);
        else if (tab == MODS) ModsPage.wheel(amount);
        else OptionRows.wheel(amount);
    }

    @Override protected boolean key(int code) {
        // The key that opens the window closes it too, except where it is wanted for something else: a capital letter, or a new key.
        if (menuKey(code) && !TextBox.typing() && !OptionRows.waits()) {
            close();
            return true;
        }
        if (tab == SHADERS) return ShadersPage.key(code);
        if (tab == MODS) return ModsPage.typed();
        if (tab == SETTINGS) return OptionRows.typed();
        if (tab != PACKS || code == ESC) return false;
        PacksPage.typed();
        return true;
    }

    @Override protected void typed() {
        if (tab == PACKS) PacksPage.typed();
        else if (tab == MODS) ModsPage.typed();
        else if (tab == SETTINGS) OptionRows.typed();
    }

    @Override public void close() {
        if (tab == SHADERS && ShadersPage.back()) return;
        PacksPage.leave();
        super.close();
    }

    /** Also when one of Minecraft's pages opens over it. */
    @Override public void removed() {
        SettingsPage.leave();
        super.removed();
    }

    @Override protected void paint() {
        Paint.open();
        Paint.roomy(!(tab == SHADERS && ShadersPage.full()));
        try {
            Page.begin(this);
            if (tab == SHADERS && ShadersPage.full()) { ShadersPage.draw(); return; }
            Backdrop.window();
            frame();
            if (tab == PACKS) PacksPage.draw();
            else if (tab == SHADERS) ShadersPage.draw();
            else if (tab == SKIN) LookPage.draw();
            else if (tab == MODS) ModsPage.draw();
            else SettingsPage.draw();
            Page.drawTip();
        } finally {
            // Clicks and the wheel come between two frames and need the scale of the last one.
            float drawn = Paint.s;
            Paint.roomy(false);
            Paint.s = drawn;
            Paint.close();
        }
    }

    private void frame() {
        float s = Paint.s, left = Paint.x(168), top = Paint.y(73), width = 1104 * s, height = 664 * s;
        Paint.begin();
        Paint.softShadow(left, top + 22 * s, width, height, 70 * s, 0x6606071E);
        Paint.rect(left, top + height, width, 8 * s, 0xFF151519);
        Paint.rect(left, top, width, height, 0xFF252526);
        Paint.end();
        // Level with the tabs beside it, raised edge included.
        float room = 230 * s;
        Wordmark.draw("ATW CLIENT", Paint.x(LEFT) + Wordmark.width("ATW CLIENT", room) / 2f, Paint.y(124.5f) - Wordmark.height("ATW CLIENT", room) / 2, room);
        float letters = Type.together(Type.ROW, 105 * s, TABS);
        for (int i = 0; i < TABS.length; i++) {
            int chosen = i;
            Page.lettered(TABS[i], 447 + 123 * i, 98, 113, 50, Surface.Size.NORMAL, letters, i == tab, TABS[i], button -> choose(chosen));
        }
        boolean over = Page.area(1204, 101.5f, 43, 43, button -> { Sounds.play("click"); close(); });
        Surface.iconButton(Icon.X, Paint.x(1204), Paint.y(101.5f), 43 * s, 43 * s, 20, Icon.X, over);
    }

    private void choose(int next) {
        Sounds.play("click");
        if (next == PROFILES) { PacksPage.leave(); Bridge.openLunar(); return; }
        if (next != PACKS) PacksPage.leave();
        if (next != SETTINGS) SettingsPage.leave();
        OptionRows.close();
        TextBox.leave();
        tab = next;
    }

    // ---- Shared by the pages ----

    static void searchIcon(float x) {
        Paint.begin();
        Icon.SEARCH.draw(Paint.x(x), Paint.y(MIDDLE - 10), 20 * Paint.s, 1);
        Paint.end();
    }

    /** Text being edited, with its caret and selection. */
    static void typed(String text, int caret, int other, boolean focused, float x, float y, float room, float type) {
        float s = Paint.s, size = Type.of(type), start = Paint.x(x);
        // Keep the caret in view when the text is wider than the field.
        int from = 0, to = text.length();
        while (from < caret && Page.wide(text.substring(from, caret), type) > room - 14) from++;
        while (to > caret && Page.wide(text.substring(from, to), type) > room) to--;
        String visible = text.substring(from, to);
        if (caret != other) {
            float a = start + part(visible, Math.min(caret, other) - from, type), b = start + part(visible, Math.max(caret, other) - from, type);
            // Every letter ends with a gap of an eighth of its size; the same gap goes in front.
            Page.mark(a - size / 8, b - a + size / 8, y, type, 5, 0xB0000000 | Theme.accent().middle);
        }
        if (!visible.isEmpty()) Page.text(visible, x, y, type, Surface.TEXT);
        if (focused && System.currentTimeMillis() / 500 % 2 == 0) Page.mark(Math.round(start + part(visible, caret - from, type)), Math.max(1, Math.round(2 * s)), y, type, 3, Surface.TEXT);
    }

    private static float part(String text, int end, float type) {
        String before = text.substring(0, Math.max(0, Math.min(text.length(), end)));
        return before.isEmpty() ? 0 : Page.wide(before, type) * Paint.s;
    }
}
