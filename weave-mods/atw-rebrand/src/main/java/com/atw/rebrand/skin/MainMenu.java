package com.atw.rebrand.skin;

import com.atw.rebrand.hook.LunarNames;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreenResourcePacks;
import net.minecraft.client.gui.GuiSelectWorld;

/** The design's main menu, drawn over Lunar's own buttons. Their actions stay Lunar's. */
public final class MainMenu {
    private static float unit = 2;
    /** The main and game menu are this much smaller than the design page; the loading screen is not. */
    static final float SIZE = 0.9f;

    private MainMenu() {}

    public static boolean styled() { return !LunarButtons.failed(); }

    /** Every Lunar menu with the shared corner and bottom buttons; only the main menu keeps them. */
    public static void trim(Object menu) {
        try {
            for (String name : new String[]{LunarNames.COSMETICS, LunarNames.SKINS, LunarNames.SOCIAL, LunarNames.THEMES, LunarNames.ANNOUNCEMENT, LunarNames.REALMS})
                Lunar.hide(Lunar.get(menu, name));
            if (menu.getClass().getName().equals(LunarNames.MAIN_MENU.replace('/', '.'))) return;
            for (String name : new String[]{LunarNames.OPTIONS, LunarNames.LANGUAGE, LunarNames.CLIENT_MENU, LunarNames.REPLAYS, LunarNames.FABRIC_MODS, LunarNames.ACCOUNTS, LunarNames.QUIT})
                Lunar.hide(Lunar.get(menu, name));
        } catch (RuntimeException error) {
            LunarButtons.fail(error);
        }
    }

    public static void layout(Object menu) { Paint.at(SIZE, () -> arrange(menu)); }

    private static void arrange(Object menu) {
        try {
            float height = Lunar.call(menu, LunarNames.MENU_HEIGHT);
            unit = Paint.windowHeight() / height;
            Lunar.hide(Lunar.get(menu, LunarNames.STORE));
            // Lunar's opening animation would cover the menu with its own logo.
            Lunar.set(menu, LunarNames.INTRO, false);

            Object options = Lunar.get(menu, LunarNames.CLIENT_MENU);
            Lunar.hide(Lunar.get(menu, LunarNames.LANGUAGE));
            text(Lunar.get(menu, LunarNames.MULTIPLAYER), "Multiplayer", 483, 306, 474, -1);
            text(Lunar.get(menu, LunarNames.SINGLEPLAYER), "Singleplayer", 483, 379, 474, 0);
            text(options, "ATW Options", 483, 452, 474, 1);
            text(Lunar.get(menu, LunarNames.OPTIONS), "Minecraft Options", 483, 525, 474, 2);
            Lunar.onClick(options, (x, y, button) -> ModsWindow.openMods(false));
            // Playing alone needs no account. Lunar's button would ask for one first.
            Lunar.onClick(Lunar.get(menu, LunarNames.SINGLEPLAYER), (x, y, button) -> { open(new GuiSelectWorld(Minecraft.getMinecraft().currentScreen)); return true; });
            Lunar.onClick(Lunar.get(menu, LunarNames.OPTIONS), (x, y, button) -> ModsWindow.openMods(true));

            Object packs = Lunar.get(menu, LunarNames.SKINS), color = Lunar.get(menu, LunarNames.COSMETICS), replays = Lunar.get(menu, LunarNames.REPLAYS);
            if (replays != null) icon(replays, Icon.PLAY, "Replays", right(1200), corner(28), 43, 43, 20);
            icon(packs, Icon.GRID, "Resource packs", right(1255), corner(28), 43, 43, 20);
            Lunar.onClick(packs, (x, y, button) -> { open(new GuiScreenResourcePacks(Minecraft.getMinecraft().currentScreen)); return true; });
            icon(color, Icon.IMAGE, "Accent color", right(1310), corner(28), 43, 43, 20);
            Lunar.onClick(color, (x, y, button) -> { open(new AccentScreen(Minecraft.getMinecraft().currentScreen)); return true; });
            icon(Lunar.get(menu, LunarNames.QUIT), Icon.POWER, "Quit", right(1365), corner(28), 43, 43, 20);
            if (Show.present()) Lunar.onClick(Lunar.get(menu, LunarNames.QUIT), (x, y, button) -> Reveal.quit());
            for (Object shown : new Object[]{packs, color}) Lunar.show(shown, () -> true);
            account(Lunar.get(menu, LunarNames.ACCOUNTS));
        } catch (RuntimeException error) {
            LunarButtons.fail(error);
        }
    }

    private static void open(net.minecraft.client.gui.GuiScreen screen) { Minecraft.getMinecraft().displayGuiScreen(screen); }

    /** Corner controls keep their distance from the window's edges at any shape. */
    static float corner(float design) { return design * Paint.s; }

    static float right(float design) { return Paint.windowWidth() - (Paint.DESIGN_WIDTH - design) * Paint.s; }

    static float bottom(float design) { return Paint.windowHeight() - (Paint.DESIGN_HEIGHT - design) * Paint.s; }

    private static void place(Object component, float x, float y, float width, float height) {
        Lunar.bounds(component, x / unit, y / unit, width / unit, height / unit);
    }

    /** The accent alone marks the main action (order -1); size and lettering are the same for all. */
    private static void text(Object button, String label, float x, float y, float width, int order) {
        boolean primary = order < 0;
        float s = Paint.s, left = Paint.x(x), top = Paint.y(y), wide = width * s, face = 56 * s;
        place(button, left, top, wide, face);
        LunarButtons.paint(button, (px, py, w, h, hovered) -> Reveal.arriving(primary ? 1 : Reveal.in(300 + order * 55, 240), 16, () -> {
            float over = Surface.hover(button, hovered), grown = Reveal.moved();
            boolean pressed = Surface.pressed(hovered);
            if (primary && grown < 1) {
                // It grows out of the loading bar; its name appears once it is nearly there.
                float full = Paint.full(), barX = Paint.x(720) - 285 * full, barY = Paint.y(405) + 69 * full, barWide = 570 * full, barFace = 15 * full;
                float nowX = barX + (left - barX) * grown, nowY = barY + (top - barY) * grown, nowWide = barWide + (wide - barWide) * grown, nowFace = barFace + (face - barFace) * grown;
                Surface.between(nowX, nowY, nowWide, nowFace, grown, Theme.accent());
                Reveal.arriving(Reveal.in(430, 90), 0, () -> Surface.label(label, nowX, nowY, nowWide, nowFace, 24, 1, true));
                return;
            }
            float move = Surface.raised(left, top, wide, face, Surface.Size.NORMAL, primary ? Theme.accent() : null, over, pressed, true);
            Surface.label(label, left, top + move, wide, face, 24, Surface.light(over, pressed), true);
        }));
    }

    private static void icon(Object button, Icon icon, String tooltip, float x, float y, float width, float height, float size) {
        float s = Paint.s;
        place(button, x, y, width * s, height * s);
        LunarButtons.paint(button, (px, py, w, h, hovered) -> Reveal.arriving(Reveal.in(560, 260), 0, () -> {
            Surface.iconButton(icon, x, y, width * s, height * s, size, button, hovered);
            if (!hovered) return;
            Page.begin(button);
            Page.tip(tooltip);
            Page.drawTip();
        }));
    }

    /** Lunar's account switcher. The list takes its row height and lettering from the name plate's. */
    private static void account(Object switcher) {
        AccountList.layout(switcher, corner(32), corner(28), 43 * Paint.s, 19, unit);
    }

    /** Lunar writes the words under its button, where a solid one hides them. */
    public static void login(Object screen) {
        Object button = Lunar.get(screen, LunarNames.LOGIN_BUTTON);
        MenuText.signIn = true;
        if (SignIn.possible()) Lunar.onRelease(button, (x, y, mouse) -> { SignIn.begin(); return true; });
        LunarButtons.paint(button, (x, y, width, height, hovered) -> {
            // At a small GUI scale Lunar's button is narrower than the words at their design size.
            float s = Paint.s = Math.min(Paint.s, width / 260), face = height - 5 * s, over = Surface.hover(button, hovered), size = Type.size(20 * s);
            boolean pressed = Surface.pressed(hovered);
            float move = Surface.raised(x, y, width, face, Surface.Size.NORMAL, null, over, pressed, true), light = Surface.light(over, pressed);
            String says = SignIn.running() ? "Sign-in is open" : "Sign in with Microsoft";
            float words = Type.width(says, size), mark = 19 * s, left = x + (width - words - mark - 12 * s) / 2, middle = y + move + face / 2, half = 9 * s;
            Paint.begin();
            Paint.rect(left, middle - half - s / 2, half, half, 0xFFF25022);
            Paint.rect(left + half + s, middle - half - s / 2, half, half, 0xFF7FBA00);
            Paint.rect(left, middle + s / 2, half, half, 0xFF00A4EF);
            Paint.rect(left + half + s, middle + s / 2, half, half, 0xFFFFB900);
            Paint.end();
            Surface.text(says, left + mark + 12 * s, middle - size * 0.375f - 1 * s, size, light, true);
        });
    }

    /** The footer's promise: the key for ATW Options works here too. */
    public static void key(Object menu, Object key) {
        if (menu.getClass().getName().equals(LunarNames.MAIN_MENU.replace('/', '.')) && key != null && key.toString().equals(ModsWindow.menuKey())) ModsWindow.openMods(false);
    }

    /** Replaces Lunar's panorama. */
    public static boolean background(Object menu) {
        if (LunarButtons.failed()) return false;
        try {
            Paint.open();
            try {
                boolean editor = Lunar.is(menu, LunarNames.WRAPPED_MENU) && Lunar.is(Lunar.get(menu, LunarNames.WRAPPED_SCREEN), LunarNames.HUD_SCREEN);
                boolean main = menu.getClass().getName().equals(LunarNames.MAIN_MENU.replace('/', '.'));
                if (main) Reveal.tick();
                if (main && Reveal.running()) Backdrop.arriving(Loading.done + (1 - Loading.done) * Math.min(1, Reveal.time() / 250));
                else if (editor || main) Backdrop.home();
                else Backdrop.window();
            } finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            return LunarButtons.fail(error);
        }
    }

    /** The title and footer. Runs before the buttons, so nothing here can cover them. */
    public static void title(Object menu) {
        if (LunarButtons.failed()) return;
        try {
            Paint.open();
            try {
                float moved = Reveal.moved();
                if (Reveal.running()) {
                    Reveal.arriving(1 - Reveal.out(Reveal.time() / 160), 0, Loading::track);
                    Reveal.arriving(1 - Reveal.in(0, 200), 0, Loading::footer);
                }
                Paint.at(SIZE, () -> {
                if (moved < 1) Wordmark.between("ATW CLIENT", Paint.x(720), Paint.y(405) - 98 * Paint.full(), 400 * Paint.full(), Paint.y(202), 474 * Paint.s, moved);
                else Wordmark.draw("ATW CLIENT", Paint.x(720), Paint.y(202), 474 * Paint.s);
                Reveal.arriving(Reveal.in(0, 200), 0, () -> footer(Version.NAME, corner(32), bottom(757), Type.size(20 * Paint.s), Surface.TEXT));
                Reveal.arriving(Reveal.in(680, 220), 0, MainMenu::hint);
                });
            } finally { Paint.close(); }
        } catch (RuntimeException | LinkageError error) {
            LunarButtons.fail(error);
        }
    }

    /** The key that opens ATW Options, in the bottom right corner. */
    private static void hint() {
        float s = Paint.s, size = Type.size(20 * s);
        String hint = "ATW Options", set = ModsWindow.menuKey(), key = set.equals("KEY_RSHIFT") ? "R Shift" : OptionsPage.keys(set.replace("KEY_", ""));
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

    static void footer(String text, float x, float y, float size, int color) {
        Type.draw(text, size, x, y, color, 3 * Paint.s, Surface.DROP);
    }
}
