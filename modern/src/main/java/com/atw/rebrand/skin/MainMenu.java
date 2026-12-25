package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;
import com.atw.modern.link.Bridge;
import com.atw.modern.menu.AtwScreen;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;

/** The design's main menu, with the places and motion of the 1.8.9 client's. */
public final class MainMenu extends AtwScreen {
    /** The three buttons, as wide as the name above them, and their distance. */
    static final float WIDE = 380, LEFT = 720 - WIDE / 2, HIGH = 48, EDGE = 4, FIRST = 359, STEP = HIGH + EDGE + 8,
            /** Where the name above them ends. */
            NAME = FIRST - 30;


    public MainMenu() { super("ATW Client", null); }

    /** Read by the shared pages and sent to the launcher's pack finder. */
    public static String version() {
        //#if MC >= 12106
        return SharedConstants.getCurrentVersion().name();
        //#else
        return SharedConstants.getCurrentVersion().getName();
        //#endif
    }

    /** On the screen, and done coming in. */
    public boolean settled() { return drawn() && !Reveal.running(); }

    @Override protected boolean escapes() { return false; }

    @Override protected boolean press(int button) { return Press.at(button); }

    @Override protected void wheel(int amount) { AccountList.wheel(amount); }

    @Override protected boolean key(int code) {
        if (!menuKey(code)) return false;
        ModsWindow.openMods(this);
        return true;
    }

    @Override protected void paint() {
        Paint.open();
        try {
            Loading.missed();
            Reveal.tick();
            if (Reveal.running()) Backdrop.arriving(Loading.done + (1 - Loading.done) * Math.min(1, Reveal.time() / 250));
            else Living.draw(Backdrop::home);
            Page.begin(this);
            float moved = Reveal.moved();
            if (Reveal.running()) {
                Reveal.arriving(1 - Reveal.out(Reveal.time() / 160), 0, Loading::track);
                Reveal.arriving(1 - Reveal.in(0, 200), 0, Loading::footer);
            }
            Wordmark.menu(Paint.x(720), Paint.y(Room.NAME), Paint.y(NAME), moved);
            Reveal.arriving(Reveal.in(0, 200), 0, () -> footer(Version.NAME, corner(32), bottom(758), Type.of(Type.ROW), Surface.TEXT));
            Reveal.arriving(Reveal.in(680, 220), 0, MainMenu::hint);
            stack("Multiplayer", FIRST, -1, () -> com.atw.modern.menu.Menus.openServers(this));
            stack("Singleplayer", FIRST + STEP, 0, () -> Mc.open(new SelectWorldScreen(this)));
            stack("Settings", FIRST + 2 * STEP, 1, () -> ModsWindow.open(this, ModsWindow.SETTINGS));
            icon(Icon.STAR, "Skin and capes", 1308, () -> ModsWindow.open(this, ModsWindow.SKIN));
            icon(Icon.POWER, "Quit", 1364, () -> Mc.open(new QuitScreen(this)));
            AccountList.draw(corner(32), upper(), 44 * Paint.s, Type.ROW);
            Page.drawTip();
        } finally { Paint.close(); }
    }

    static float corner(float design) { return design * Paint.s; }

    /** Where the parts in the upper corners begin; in a low window higher, clear of the name. */
    private static float upper() { return corner(Room.low() ? 12 : 28); }

    static float right(float design) { return Paint.windowWidth() - (Paint.DESIGN_WIDTH - design) * Paint.s; }

    static float bottom(float design) { return Paint.windowHeight() - (Paint.DESIGN_HEIGHT - design) * Paint.s; }

    /** One of the three main buttons. order -1 is the main one, which grows out of the loading bar. */
    private static void stack(String label, float y, int order, Runnable press) {
        boolean primary = order < 0, hovered = Page.area(LEFT, y, WIDE, HIGH, button -> { Sounds.play("click"); press.run(); });
        float s = Paint.s, left = Paint.x(LEFT), top = Paint.y(y), wide = WIDE * s, face = HIGH * s;
        Reveal.arriving(primary ? 1 : Reveal.in(300 + order * 55, 240), 16, () -> {
            float over = Surface.hover(label, hovered), grown = Reveal.moved();
            boolean pressed = Surface.pressed(hovered);
            if (primary && grown < 1) {
                float barX = Paint.x(720 - Room.bar() / 2), barY = Paint.y(Room.TRACK + 6), barWide = Room.bar() * s, barFace = Room.BAR_HIGH * s;
                float nowX = barX + (left - barX) * grown, nowY = barY + (top - barY) * grown, nowWide = barWide + (wide - barWide) * grown, nowFace = barFace + (face - barFace) * grown;
                Surface.between(nowX, nowY, nowWide, nowFace, grown, Theme.accent());
                Reveal.arriving(Reveal.in(430, 90), 0, () -> Surface.label(label, nowX, nowY, nowWide, nowFace, Type.BUTTON, 1, true));
                return;
            }
            float move = Surface.raised(left, top, wide, face, Surface.Size.NORMAL, primary ? Theme.accent() : null, over, pressed, true);
            Surface.label(label, left, top + move, wide, face, Type.BUTTON, Surface.light(over, pressed), true);
        });
    }

    /** x counts from the right edge of the page, so the corner keeps its distance on wide windows. */
    private static void icon(Icon icon, String tooltip, float x, Runnable press) {
        float s = Paint.s, left = right(x), top = upper(), dx = Paint.design(left, true), dy = Paint.design(top, false);
        boolean hovered = Page.area(dx, dy, Page.SMALL, Page.SMALL, button -> { Sounds.play("click"); press.run(); });
        if (hovered) Page.tip(tooltip);
        Reveal.arriving(Reveal.in(560, 260), 0, () -> Surface.iconButton(icon, left, top, Page.SMALL * s, Page.SMALL * s, icon, hovered));
    }

    /** The key that opens the Mods page, in the bottom right corner. */
    private static void hint() {
        float s = Paint.s, size = Type.of(Type.ROW);
        String hint = "Mods", key = OptionRows.menuKey();
        if (key.equals("Not set")) return;
        float keyWidth = (Page.width(key, Type.NOTE) + 20) * s, left = right(1408) - keyWidth - (Page.width(hint, Type.NOTE) + 10) * s;
        Paint.begin();
        float top = bottom(748), line = 2 * s;
        Paint.rect(left, top + 2 * s, keyWidth, 32 * s, 0x8813131C);
        Paint.rect(left, top, keyWidth, 32 * s, 0xC9272731);
        Paint.outline(left, top, keyWidth, 32 * s, line, 0x77FFFFFF);
        Paint.end();
        footer(key, left + 10 * s, bottom(758), size, Surface.TEXT);
        footer(hint, left + keyWidth + 10 * s, bottom(758), size, Surface.TEXT);
    }

    static void footer(String text, float x, float y, float size, int color) { Type.draw(text, size, x, y, color, 2 * Paint.s, Surface.DROP); }
}
