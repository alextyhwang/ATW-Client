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
 * very pages of 1.8.9; Mods and Settings show Lunar's next to ours. Profiles and the places of
 * things on screen are left to Lunar's own editor.
 */
public final class ModsWindow extends AtwScreen {
    static final float LEFT = 193, WIDTH = 1054, TOP = 170, BOTTOM = 634, DEEP = 713;
    private static final String[] TABS = {"Mods", "Settings", "Packs", "Shaders", "Skin", "Profiles"};
    static final int MODS = 0, SETTINGS = 1, PACKS = 2, SHADERS = 3, SKIN = 4, PROFILES = 5;
    private int tab;

    private ModsWindow(Screen parent, int tab) {
        super("ATW Options", parent);
        this.tab = tab;
    }

    static void open(Screen parent, int tab) {
        Minecraft.getMinecraft().refreshSettings();
        ModsPage.reset();
        SettingsPage.reset();
        PacksPage.reset();
        ShadersPage.reset();
        LookPage.reset();
        LunarMods.forget();
        Mc.open(new ModsWindow(parent, tab));
    }

    public static void openMods(Screen parent) { open(parent, MODS); }

    public static void openPacks(Screen parent) { open(parent, PACKS); }

    public static void openSkin(Screen parent) { open(parent, SKIN); }

    /** The shared Packs page asks this from Minecraft's options on 1.8.9; {@link com.atw.modern.menu.Menus} does it here. */
    static boolean openPacks() { return false; }

    @Override protected boolean press(int button) { return Press.at(button); }

    @Override protected void wheel(int amount) {
        if (tab == PACKS) PacksPage.wheel(amount);
        else if (tab == SHADERS) ShadersPage.wheel(amount);
        else if (tab == SKIN) LookPage.wheel(amount);
        else if (tab == MODS) ModsPage.wheel(amount);
        else OptionRows.wheel(amount);
    }

    @Override protected boolean key(int code) {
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

    @Override protected void paint() {
        Paint.open();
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
            if (tab == MODS || tab == SETTINGS) footer();
            Page.drawTip();
        } finally { Paint.close(); }
    }

    private void frame() {
        float s = Paint.s, left = Paint.x(168), top = Paint.y(73), width = 1104 * s, height = 664 * s;
        Paint.begin();
        Paint.softShadow(left, top + 22 * s, width, height, 70 * s, 0x6606071E);
        Paint.rect(left, top + height, width, 8 * s, 0xFF151519);
        Paint.rect(left, top, width, height, 0xFF252526);
        Paint.end();
        Wordmark.draw("ATW CLIENT", Paint.x(308), Paint.y(124.5f) - Wordmark.height("ATW CLIENT", 230 * s) / 2, 230 * s);
        for (int i = 0; i < TABS.length; i++) {
            int chosen = i;
            Page.button(TABS[i], 447 + 123 * i, 98, 113, 50, Surface.Size.NORMAL, 21, i == tab, TABS[i], button -> choose(chosen));
        }
        boolean over = Page.area(1204, 101.5f, 43, 43, button -> { Sounds.play("click"); close(); });
        Surface.iconButton(Icon.X, Paint.x(1204), Paint.y(101.5f), 43 * s, 43 * s, 20, Icon.X, over);
    }

    private void choose(int next) {
        Sounds.play("click");
        if (next == PROFILES) { PacksPage.leave(); Bridge.openLunar(); return; }
        if (next != PACKS) PacksPage.leave();
        OptionRows.close();
        tab = next;
    }

    private void footer() {
        Page.text(ModsPage.enabled() + " enabled", LEFT + 2, 673.6f, 19, Surface.QUIET);
        Page.small("Edit HUD", LEFT + WIDTH - 130, 662, 130, false, "window.hud", button -> { Sounds.play("click"); Bridge.openLunar(); });
    }

    // ---- Shared by the pages ----

    static void searchIcon(float x) {
        Paint.begin();
        Icon.SEARCH.draw(Paint.x(x), Paint.y(195), 20 * Paint.s, 1);
        Paint.end();
    }

    /** Text being edited, with its caret. */
    static void typed(String text, int caret, int other, boolean focused, float x, float y, float room, float type) {
        float s = Paint.s, size = Type.size(type * s), start = Paint.x(x), top = Paint.y(y);
        int from = 0;
        while (from < caret && Page.wide(text.substring(from, caret), type) > room - 14) from++;
        String visible = text.substring(from);
        if (!visible.isEmpty()) Page.text(visible, x, y, type, Surface.TEXT);
        if (focused && System.currentTimeMillis() / 500 % 2 == 0) {
            Paint.begin();
            Paint.rect(start + Page.wide(visible, type) * s + s, top - 3 * s, Math.max(1, 2 * s), 22 * s, Surface.TEXT);
            Paint.end();
        }
    }
}
