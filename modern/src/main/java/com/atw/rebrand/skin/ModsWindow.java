package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;
import com.atw.modern.link.LunarMods;
import com.atw.modern.menu.AtwScreen;
import com.atw.modern.old.Keyboard;
import com.atw.modern.old.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/**
 * The design's window with its six tabs, for everything there is to set up. Packs, Shaders and Skin are the
 * very pages of 1.8.9; Mods, Settings and Profiles show Lunar's and Minecraft's next to ours. The places of
 * things on screen are set in the game menu. It opens from the main menu, the game menu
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
        ProfilesPage.reset();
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
        else if (tab == PROFILES) ProfilesPage.wheel(amount);
        else OptionRows.wheel(amount);
    }

    @Override protected boolean key(int code) {
        // The key that opens the window closes it too, except where it is wanted for something else: a capital letter, or a new key.
        if (menuKey(code) && !TextBox.typing() && !OptionRows.waits()) {
            close();
            return true;
        }
        if (tab == SHADERS) return ShadersPage.key(code);
        if (tab == SKIN) return LookPage.key(code);
        if (tab == MODS) return ModsPage.typed();
        if (tab == PROFILES) return ProfilesPage.typed();
        if (tab == SETTINGS) return OptionRows.typed();
        if (tab != PACKS) return false;
        if (code == ESC && !TextBox.typing()) return false;
        PacksPage.typed();
        return true;
    }

    @Override protected void typed() {
        if (tab == PACKS) PacksPage.typed();
        else if (tab == MODS) ModsPage.typed();
        else if (tab == PROFILES) ProfilesPage.typed();
        else if (tab == SETTINGS) OptionRows.typed();
    }

    @Override public void close() {
        if (tab == SHADERS && ShadersPage.back()) return;
        PacksPage.leave();
        super.close();
    }

    /** Also when one of Minecraft's pages opens over it. */
    @Override public void removed() {
        TextBox.leave();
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
            else if (tab == PROFILES) ProfilesPage.draw();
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
        float room = 240 * s;
        Wordmark.draw("ATW CLIENT", Paint.x(LEFT) + Wordmark.width("ATW CLIENT", room) / 2f, Paint.y(124.5f) - Wordmark.height("ATW CLIENT", room) / 2, room);
        float letters = Type.together(Type.ROW, 90 * s, TABS);
        for (int i = 0; i < TABS.length; i++) {
            int chosen = i;
            Page.lettered(TABS[i], 447 + 123 * i, 98, 113, 50, Surface.Size.NORMAL, letters, i == tab, TABS[i], button -> choose(chosen));
        }
        boolean over = Page.area(1204, 101.5f, 43, 43, button -> { Sounds.play("click"); close(); });
        Surface.iconButton(Icon.X, Paint.x(1204), Paint.y(101.5f), 43 * s, 43 * s, 20, Icon.X, over);
    }

    private void choose(int next) {
        Sounds.play("click");
        go(next);
    }

    private void go(int next) {
        if (next != PACKS) PacksPage.leave();
        if (next != SETTINGS) SettingsPage.leave();
        OptionRows.close();
        TextBox.leave();
        tab = next;
    }

    /** From a result of the Settings tab to a page of the Mods tab. */
    static void toMods(Runnable open) {
        if (Mc.screen() instanceof ModsWindow) ((ModsWindow) Mc.screen()).go(MODS);
        open.run();
    }

    // ---- Shared by the pages ----

    static void searchIcon(float x) {
        Paint.begin();
        Icon.SEARCH.draw(Paint.x(x), Paint.y(MIDDLE - 10), 20 * Paint.s, 1);
        Paint.end();
    }
}
