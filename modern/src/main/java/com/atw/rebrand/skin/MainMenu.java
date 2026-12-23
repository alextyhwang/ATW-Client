package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;
import com.atw.modern.link.Bridge;
import com.atw.modern.menu.AtwScreen;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;

/** The design's main menu, with the places and motion of the 1.8.9 client's. */
public final class MainMenu extends AtwScreen {
    static final float SIZE = 0.9f;

    public MainMenu() { super("ATW Client", null); }

    /** Read by the shared pages and sent to the launcher's pack finder. */
    public static String version() {
        //#if MC >= 12106
        return SharedConstants.getCurrentVersion().name();
        //#else
        return SharedConstants.getCurrentVersion().getName();
        //#endif
    }

    public static Screen options(Screen parent) {
        //#if MC >= 260100 && MC < 260300
        return new net.minecraft.client.gui.screens.options.OptionsScreen(parent, Mc.mc().options, false);
        //#elif MC >= 12100
        return new net.minecraft.client.gui.screens.options.OptionsScreen(parent, Mc.mc().options);
        //#else
        return new net.minecraft.client.gui.screens.OptionsScreen(parent, Mc.mc().options);
        //#endif
    }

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
            else Backdrop.home();
            Page.begin(this);
            float moved = Reveal.moved();
            if (Reveal.running()) {
                Reveal.arriving(1 - Reveal.out(Reveal.time() / 160), 0, Loading::track);
                Reveal.arriving(1 - Reveal.in(0, 200), 0, Loading::footer);
            }
            Paint.at(SIZE, () -> {
                if (moved < 1) Wordmark.between("ATW CLIENT", Paint.x(720), Paint.y(405) - 98 * Paint.full(), 400 * Paint.full(), Paint.y(202), 474 * Paint.s, moved);
                else Wordmark.draw("ATW CLIENT", Paint.x(720), Paint.y(202), 474 * Paint.s);
                Reveal.arriving(Reveal.in(0, 200), 0, () -> footer("ATW Client " + version(), corner(32), bottom(757), Type.size(20 * Paint.s), Surface.TEXT));
                Reveal.arriving(Reveal.in(680, 220), 0, MainMenu::hint);
                stack("Multiplayer", 306, -1, () -> Mc.open(new JoinMultiplayerScreen(this)));
                stack("Singleplayer", 379, 0, () -> Mc.open(new SelectWorldScreen(this)));
                stack("ATW Options", 452, 1, () -> ModsWindow.openMods(this));
                stack("Minecraft Options", 525, 2, () -> Mc.open(options(this)));
                icon(Icon.STAR, "Skin and capes", 1200, () -> ModsWindow.open(this, ModsWindow.SKIN));
                icon(Icon.GRID, "Resource packs", 1255, () -> ModsWindow.open(this, ModsWindow.PACKS));
                icon(Icon.IMAGE, "Accent color", 1310, () -> Mc.open(new AccentScreen(this)));
                icon(Icon.POWER, "Quit", 1365, Show::leave);
                AccountList.draw(corner(32), corner(28), 43 * Paint.s, 19);
                Page.drawTip();
            });
        } finally { Paint.close(); }
    }

    static float corner(float design) { return design * Paint.s; }

    static float right(float design) { return Paint.windowWidth() - (Paint.DESIGN_WIDTH - design) * Paint.s; }

    static float bottom(float design) { return Paint.windowHeight() - (Paint.DESIGN_HEIGHT - design) * Paint.s; }

    /** One of the four main buttons. order -1 is the main one, which grows out of the loading bar. */
    private static void stack(String label, float y, int order, Runnable press) {
        boolean primary = order < 0, hovered = Page.area(483, y, 474, 56, button -> { Sounds.play("click"); press.run(); });
        float s = Paint.s, left = Paint.x(483), top = Paint.y(y), wide = 474 * s, face = 56 * s;
        Reveal.arriving(primary ? 1 : Reveal.in(300 + order * 55, 240), 16, () -> {
            float over = Surface.hover(label, hovered), grown = Reveal.moved();
            boolean pressed = Surface.pressed(hovered);
            if (primary && grown < 1) {
                float full = Paint.full(), barX = Paint.x(720) - 285 * full, barY = Paint.y(405) + 69 * full, barWide = 570 * full, barFace = 15 * full;
                float nowX = barX + (left - barX) * grown, nowY = barY + (top - barY) * grown, nowWide = barWide + (wide - barWide) * grown, nowFace = barFace + (face - barFace) * grown;
                Surface.between(nowX, nowY, nowWide, nowFace, grown, Theme.accent());
                Reveal.arriving(Reveal.in(430, 90), 0, () -> Surface.label(label, nowX, nowY, nowWide, nowFace, 24, 1, true));
                return;
            }
            float move = Surface.raised(left, top, wide, face, Surface.Size.NORMAL, primary ? Theme.accent() : null, over, pressed, true);
            Surface.label(label, left, top + move, wide, face, 24, Surface.light(over, pressed), true);
        });
    }

    /** x counts from the right edge of the page, so the corner keeps its distance on wide windows. */
    private static void icon(Icon icon, String tooltip, float x, Runnable press) {
        float s = Paint.s, left = right(x), top = corner(28), dx = Paint.DESIGN_WIDTH / 2 + (left - Paint.windowWidth() / 2) / s, dy = Paint.DESIGN_HEIGHT / 2 + (top - Paint.windowHeight() / 2) / s;
        boolean hovered = Page.area(dx, dy, 43, 43, button -> { Sounds.play("click"); press.run(); });
        if (hovered) Page.tip(tooltip);
        Reveal.arriving(Reveal.in(560, 260), 0, () -> Surface.iconButton(icon, left, top, 43 * s, 43 * s, 20, icon, hovered));
    }

    /** The key that opens ATW Options, in the bottom right corner. */
    private static void hint() {
        float s = Paint.s, size = Type.size(20 * s);
        String hint = "ATW Options", key = OptionRows.menuKey();
        if (key.equals("Not set")) return;
        float keyWidth = Type.width(key, size) + 18 * s, left = right(1408) - keyWidth - Type.width(hint, size) - 10 * s;
        Paint.begin();
        float top = bottom(750), line = Math.max(1, Math.round(2 * s));
        Paint.rect(left, top + 2 * s, keyWidth, 34 * s, 0x8813131C);
        Paint.rect(left, top, keyWidth, 34 * s, 0xC9272731);
        Paint.outline(left, top, keyWidth, 34 * s, line, 0x77FFFFFF);
        Paint.end();
        footer(key, left + 9 * s, bottom(757), size, Surface.TEXT);
        footer(hint, left + keyWidth + 10 * s, bottom(757), size, Surface.TEXT);
    }

    static void footer(String text, float x, float y, float size, int color) { Type.draw(text, size, x, y, color, 3 * Paint.s, Surface.DROP); }
}
