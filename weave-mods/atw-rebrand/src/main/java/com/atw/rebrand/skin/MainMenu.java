package com.atw.rebrand.skin;

import com.atw.rebrand.hook.LunarNames;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiSelectWorld;

/** The design's main menu, drawn over Lunar's own buttons. Their actions stay Lunar's. */
public final class MainMenu {
    private static float unit = 2;
    /** The window's size and the GUI pixel that the menu was laid out for. */
    private static float wide, tall, size;
    /** The three buttons, as wide as the name above them, and their distance. */
    static final float WIDE = 380, LEFT = 720 - WIDE / 2, HIGH = 48, EDGE = 4, FIRST = 359, STEP = HIGH + EDGE + 8,
            /** Where the name above them ends. */
            NAME = FIRST - 30;


    private MainMenu() {}

    public static boolean styled() { return true; }

    /** Every Lunar menu with the shared corner and bottom buttons; only the main menu keeps them. */
    public static void trim(Object menu) {
        try {
            for (String name : new String[]{LunarNames.COSMETICS, LunarNames.SKINS, LunarNames.SOCIAL, LunarNames.THEMES, LunarNames.ANNOUNCEMENT, LunarNames.REALMS})
                Lunar.hide(Lunar.get(menu, name));
            if (menu.getClass().getName().equals(LunarNames.MAIN_MENU.replace('/', '.'))) return;
            for (String name : new String[]{LunarNames.OPTIONS, LunarNames.LANGUAGE, LunarNames.CLIENT_MENU, LunarNames.REPLAYS, LunarNames.FABRIC_MODS, LunarNames.ACCOUNTS, LunarNames.QUIT})
                Lunar.hide(Lunar.get(menu, name));
        } catch (RuntimeException | LinkageError error) {
            Safe.broken(error);
        }
    }

    public static void layout(Object menu) { arrange(menu); }

    private static void arrange(Object menu) {
        try {
            Safe.test("layout");
            // Lunar lays a menu out before anything of it is drawn.
            Paint.measure();
            wide = Paint.windowWidth();
            tall = Paint.windowHeight();
            size = Paint.s;
            float height = Lunar.call(menu, LunarNames.MENU_HEIGHT);
            unit = Paint.windowHeight() / height;
            Lunar.hide(Lunar.get(menu, LunarNames.STORE));
            // Lunar's opening animation would cover the menu with its own logo.
            Lunar.set(menu, LunarNames.INTRO, false);

            Object settings = Lunar.get(menu, LunarNames.OPTIONS);
            for (String name : new String[]{LunarNames.LANGUAGE, LunarNames.CLIENT_MENU}) Lunar.hide(Lunar.get(menu, name));
            text(Lunar.get(menu, LunarNames.MULTIPLAYER), "Multiplayer", FIRST, -1);
            text(Lunar.get(menu, LunarNames.SINGLEPLAYER), "Singleplayer", FIRST + STEP, 0);
            text(settings, "Settings", FIRST + 2 * STEP, 1);
            // Playing alone needs no account. Lunar's button would ask for one first.
            Lunar.onClick(Lunar.get(menu, LunarNames.SINGLEPLAYER), (x, y, button) -> { open(new GuiSelectWorld(Minecraft.getMinecraft().currentScreen)); return true; });
            Lunar.onClick(settings, (x, y, button) -> ModsWindow.openMods(true));

            Object replays = Lunar.get(menu, LunarNames.REPLAYS);
            if (replays != null) icon(replays, Icon.PLAY, "Replays", right(1308), upper());
            icon(Lunar.get(menu, LunarNames.QUIT), Icon.POWER, "Quit", right(1364), upper());
            Lunar.onClick(Lunar.get(menu, LunarNames.QUIT), (x, y, button) -> { open(new QuitScreen(Minecraft.getMinecraft().currentScreen)); return true; });
            account(Lunar.get(menu, LunarNames.ACCOUNTS));
        } catch (RuntimeException | LinkageError error) {
            // Without its places the menu is Lunar's, and it is laid out only once.
            Safe.now(error);
        }
    }

    private static void open(net.minecraft.client.gui.GuiScreen screen) { Minecraft.getMinecraft().displayGuiScreen(screen); }

    /** Corner controls keep their distance from the window's edges at any shape. */
    static float corner(float design) { return design * Paint.s; }

    /** Where the parts in the upper corners begin; in a low window higher, clear of the name. */
    private static float upper() { return corner(Room.low() ? 12 : 28); }

    static float right(float design) { return Paint.windowWidth() - (Paint.DESIGN_WIDTH - design) * Paint.s; }

    static float bottom(float design) { return Paint.windowHeight() - (Paint.DESIGN_HEIGHT - design) * Paint.s; }

    private static void place(Object component, float x, float y, float width, float height) {
        Lunar.bounds(component, x / unit, y / unit, width / unit, height / unit);
    }

    /** The accent alone marks the main action (order -1); size and lettering are the same for all. */
    private static void text(Object button, String label, float y, int order) {
        boolean primary = order < 0;
        float[] at = area(y);
        place(button, at[0], at[1], at[2], at[3]);
        LunarButtons.paint(button, (px, py, w, h, hovered) -> Reveal.arriving(primary ? 1 : Reveal.in(300 + order * 55, 240), 16, () -> {
            float s = Paint.s, left = at[0], top = at[1], wide = at[2], face = at[3];
            float over = Surface.hover(button, hovered), grown = Reveal.moved();
            boolean pressed = Surface.pressed(hovered);
            if (primary && grown < 1) {
                // It grows out of the loading bar; its name appears once it is nearly there.
                float barX = Paint.x(720 - Room.bar() / 2), barY = Paint.y(Room.TRACK + 6), barWide = Room.bar() * s, barFace = Room.BAR_HIGH * s;
                float nowX = barX + (left - barX) * grown, nowY = barY + (top - barY) * grown, nowWide = barWide + (wide - barWide) * grown, nowFace = barFace + (face - barFace) * grown;
                Surface.between(nowX, nowY, nowWide, nowFace, grown, Theme.accent());
                Reveal.arriving(Reveal.in(430, 90), 0, () -> Surface.label(label, nowX, nowY, nowWide, nowFace, Type.BUTTON, 1, true));
                return;
            }
            float move = Surface.raised(left, top, wide, face, Surface.Size.NORMAL, primary ? Theme.accent() : null, over, pressed, true);
            Surface.label(label, left, top + move, wide, face, Type.BUTTON, Surface.light(over, pressed), true);
        }));
    }

    /** A button's left, top, width and height in real pixels. */
    static float[] area(float y) { return new float[] {Paint.x(LEFT), Paint.y(y), WIDE * Paint.s, HIGH * Paint.s}; }

    private static void icon(Object button, Icon icon, String tooltip, float x, float y) {
        float s = Paint.s, side = Page.SMALL * s;
        place(button, x, y, side, side);
        LunarButtons.paint(button, (px, py, w, h, hovered) -> Reveal.arriving(Reveal.in(560, 260), 0, () -> {
            Surface.iconButton(icon, x, y, side, side, button, hovered);
            if (!hovered) return;
            Page.begin(button);
            Page.tip(tooltip);
            Page.drawTip();
        }));
    }

    /** Lunar's account switcher. The list takes its row height and lettering from the name plate's. */
    private static void account(Object switcher) {
        AccountList.layout(switcher, corner(32), upper(), 44 * Paint.s, Type.ROW, unit);
    }

    /** Lunar writes the words under its button, where a solid one hides them. */
    public static void login(Object screen) {
        Object button = Lunar.get(screen, LunarNames.LOGIN_BUTTON);
        MenuText.signIn = true;
        if (SignIn.possible()) Lunar.onRelease(button, (x, y, mouse) -> { SignIn.begin(); return true; });
        LunarButtons.paint(button, (x, y, width, height, hovered) -> {
            // At a small GUI scale Lunar's button is narrower than the words at their design size.
            float s = Paint.s = Math.min(Paint.s, width / 260), face = height - 4 * s, over = Surface.hover(button, hovered), size = Type.of(Type.ROW);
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
            Surface.text(says, left + mark + 12 * s, middle - Type.capitals(size) / 2 - 1 * s, size, light, true);
        });
    }

    /** The footer's promise. */
    public static void key(Object menu, Object key) {
        if (menu.getClass().getName().equals(LunarNames.MAIN_MENU.replace('/', '.')) && key != null && key.toString().equals(ModsWindow.menuKey())) ModsWindow.openMods(false);
    }

    /** Replaces Lunar's panorama. */
    public static boolean background(Object menu) {
        try {
            Safe.test("background");
            Paint.open();
            try {
                boolean editor = Lunar.is(menu, LunarNames.WRAPPED_MENU) && Lunar.is(Lunar.get(menu, LunarNames.WRAPPED_SCREEN), LunarNames.HUD_SCREEN);
                boolean main = menu.getClass().getName().equals(LunarNames.MAIN_MENU.replace('/', '.'));
                if (main) Reveal.tick();
                if (main && Reveal.running()) Backdrop.arriving(Loading.done + (1 - Loading.done) * Math.min(1, Reveal.time() / 250));
                else if (main) Living.draw(Backdrop::home);
                else if (editor) Backdrop.home();
                else Backdrop.window();
            } finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            Safe.ground();
            return Safe.broken(error);
        }
    }

    /** The title and footer. Runs before the buttons, so nothing here can cover them. */
    public static void title(Object menu) {
        try {
            Safe.test("title");
            Paint.open();
            // The buttons take clicks where they were laid out, so that has to be where the name is drawn.
            if (Paint.windowWidth() != wide || Paint.windowHeight() != tall || Paint.s != size) layout(menu);
            try {
                float moved = Reveal.moved();
                if (Reveal.running()) {
                    Reveal.arriving(1 - Reveal.out(Reveal.time() / 160), 0, Loading::track);
                    Reveal.arriving(1 - Reveal.in(0, 200), 0, Loading::footer);
                }
                Wordmark.menu(Paint.x(720), Paint.y(Room.NAME), Paint.y(NAME), moved);
                Reveal.arriving(Reveal.in(0, 200), 0, () -> footer(Version.NAME, corner(32), bottom(758), Type.of(Type.ROW), Surface.TEXT));
                Reveal.arriving(Reveal.in(680, 220), 0, MainMenu::hint);
            } finally { Paint.close(); }
        } catch (RuntimeException | LinkageError error) {
            Safe.title("ATW CLIENT", 40);
            Safe.broken(error);
        }
    }

    /** The key that opens the Mods page, in the bottom right corner. */
    private static void hint() {
        float s = Paint.s, size = Type.of(Type.ROW);
        String hint = "Mods", set = ModsWindow.menuKey(), key = set.equals("KEY_RSHIFT") ? "R Shift" : OptionsPage.keys(set.replace("KEY_", ""));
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

    static void footer(String text, float x, float y, float size, int color) {
        Type.draw(text, size, x, y, color, 2 * Paint.s, Surface.DROP);
    }
}
