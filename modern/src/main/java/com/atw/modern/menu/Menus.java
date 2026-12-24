package com.atw.modern.menu;

import com.atw.modern.Atw;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import com.atw.rebrand.skin.MainMenu;
import com.atw.rebrand.skin.ModsWindow;
import com.atw.rebrand.skin.PauseMenu;

/** Puts our menus in the place of Minecraft's and Lunar's. */
public final class Menus {
    private static final boolean PLAIN = Boolean.getBoolean("atw.plainMenus");
    private static Screen last, original;
    private static String home;
    /** Whether the Lunar page on screen was asked for, and whether a world was left since our menu was last shown. */
    private static boolean chosen, left;
    private static long expected;
    /** Set when our page cannot be used, so that Minecraft's own may open. */
    public static boolean packsFailed;

    private Menus() {}

    public static boolean plain() {
        return PLAIN;
    }

    /** A computer that is still busy starting can take this long to bring up Lunar's page. */
    private static final long PATIENCE = 6_000_000_000L;
    private static Screen lunarHome;
    private static int asked, waited;
    /** Whether a page has just come up, and whether Lunar's pages now are the ones we asked for. */
    private static boolean opened, edits;
    private static String route = "";

    /**
     * Opens Lunar's own menu for one of our buttons. In a world its key does that. On the main menu
     * only a button of Lunar's home page does, so that page comes up for a moment.
     */
    public static void openLunar() {
        lunars = true;
        com.atw.modern.link.Bridge.middle(false);
        reach();
    }

    /** Whether Lunar's editor was opened for its own buttons; else ours are in its middle. */
    private static boolean lunars;
    /** Ticks until Lunar's editor should be there. */
    private static int coming;

    /** ATW Options: Lunar's editor with our middle, as soon as nothing else is on the screen. */
    private static Screen editor() {
        lunars = false;
        coming = 40;
        return null;
    }

    /** Whether the middle of Lunar's editor is ours now. */
    public static boolean ours() { return Atw.minimap.arranging && !lunars; }

    private static void reach() {
        expected = System.nanoTime();
        if (Mc.mc().level != null) {
            Mc.open(null);
            Mc.press(com.atw.modern.game.Keys.toGame(com.atw.modern.link.LunarMods.menuCode()));
        } else if (lunarHome != null) {
            asked = 0;
            Mc.open(lunarHome);
        }
    }

    /** Set when Lunar's editor did not come. */
    private static boolean fallen;

    private static boolean expecting() {
        return expected != 0 && System.nanoTime() - expected < PATIENCE;
    }

    private static Screen visited, origin;

    /** Opens a page that would close into the game, so that it leads back to a screen of ours. */
    public static void visit(Screen page, Screen back) {
        origin = back;
        visited = page;
        Mc.open(page);
    }

    /** Asked for every screen about to open, before Lunar puts its own in its place. */
    public static Screen instead(Screen screen) {
        if (screen == null && visited != null && Mc.screen() == visited && Mc.mc().level != null) {
            Screen back = origin;
            visited = origin = null;
            return back;
        }
        if (screen instanceof PauseMenu && !fallen && Mc.mc().level != null && com.atw.modern.link.Bridge.ready()) return editor();
        fallen = false;
        if (PLAIN || screen == null || screen instanceof AtwScreen) return screen;
        if (screen instanceof TitleScreen && Mc.mc().level == null) return new MainMenu();
        if (screen instanceof PackSelectionScreen && !packsFailed) {
            ModsWindow.openPacks(Mc.screen());
            return Mc.screen();
        }
        if (screen instanceof PauseScreen && screen != original && Mc.mc().level != null && screen.getTitle().getString().equals(net.minecraft.client.resources.language.I18n.get("menu.game"))) return com.atw.modern.link.Bridge.ready() ? editor() : new PauseMenu();
        return screen;
    }

    /** Presses the last button of Minecraft's game menu, because leaving a world is its work. It shows only if that button cannot be found. */
    public static void leaveWorld() {
        Screen menu = new PauseScreen(true);
        // Its buttons exist once it knows the size of the window.
        //#if MC >= 12111
        menu.init(Canvas.width(), Canvas.height());
        //#else
        menu.init(Mc.mc(), Canvas.width(), Canvas.height());
        //#endif
        if (press(menu, "menu.returnToMenu", "menu.disconnect")) return;
        original = menu;
        Mc.open(menu);
    }

    public static void tick() {
        boolean playing = Mc.mc().level != null;
        Screen now = Mc.screen();
        opened = false;
        if (now != last) {
            // A Lunar page opened over one of our menus by the player's own key stays.
            chosen = last instanceof AtwScreen && !left || expecting() || chosen && !left && last != null && page(last) != null;
            edits = expecting() || edits && now != null && page(now) != null;
            opened = true;
            // It is here, so closing it again is the player's wish and no reason to ask once more.
            if (now != null && editor(now)) expected = 0;
            last = now;
            waited = 0;
            Atw.minimap.arranging = !PLAIN && playing && now != null && editor(now);
            Atw.log("screen " + (now == null ? "none" : now.getClass().getName()));
        }
        if (coming > 0 && playing) {
            if (now != null) coming = 0;
            else if (coming-- == 40) {
                com.atw.modern.link.Bridge.middle(true);
                reach();
            } else if (coming == 0) {
                fallen = true;
                Mc.open(new PauseMenu());
            }
        }
        // Lunar's page takes a moment to listen, so its button is pressed until something opens.
        if (now != null && now == lunarHome && expecting() && ++asked % 6 == 0) com.atw.modern.link.Bridge.click("gui.components.btnMenu");
        if (playing) left = true;
        if (PLAIN || now == null || now instanceof AtwScreen) return;
        // The player's own key opens it with our middle.
        if (playing && opened && editor(now) && !expecting() && !edits) lunars = false;
        if (playing) return;
        // At startup and after leaving a world Lunar opens its main menu without asking.
        String page = page(now);
        if (page == null || page.equals(home) && expecting()) return;
        // Its editor and mods list are the same kind of page as its home; the view tells them apart (/home_wrapped).
        if (chosen && !(page.equals(home) && route.equals("/home") && ++waited > 6)) return;
        home = page;
        lunarHome = now;
        left = false;
        // Opening ours lets Lunar set up its own once more. After that somebody can see it when it opens, so it gets its player.
        Mc.open(new MainMenu());
        System.clearProperty("atw.lunar.starting");
    }

    /** Which of its views Lunar's web page shows now. */
    public static void route(String path) {
        route = path;
        waited = 0;
        Atw.log("menu page at " + path);
    }

    /** Lunar shows all of its pages in one screen class. This is the class of the page inside, or null for other screens. */
    private static String page(Screen screen) {
        Object inside = inside(screen);
        return inside == null ? null : inside.getClass().getName();
    }

    private static Object inside(Screen screen) {
        return !screen.getClass().getName().startsWith("com.moonsworth.") ? null : held(screen, value -> value.getClass().getName().startsWith("com.moonsworth."));
    }

    /** Whether this is what Lunar's menu key opens. Only that page keeps the key's setting, whose name is not scrambled. */
    private static boolean editor(Screen screen) {
        Object inside = inside(screen);
        return inside != null && held(inside, value -> value instanceof Enum<?> && ((Enum<?>) value).name().equals("MOD_MENU_KEYBIND")) != null;
    }

    private static Object held(Object of, java.util.function.Predicate<Object> wanted) {
        for (java.lang.reflect.Field field : of.getClass().getDeclaredFields()) {
            try {
                if (java.lang.reflect.Modifier.isStatic(field.getModifiers())) continue;
                field.setAccessible(true);
                Object value = field.get(of);
                if (value != null && wanted.test(value)) return value;
            } catch (ReflectiveOperationException | RuntimeException closed) {
                // Another field may still tell.
            }
        }
        return null;
    }

    /** Presses one of the buttons of a Minecraft screen, found by the translation of its words. */
    public static boolean press(Screen screen, String... keys) {
        for (String key : keys) if (pressLabel(screen, net.minecraft.client.resources.language.I18n.get(key))) return true;
        return false;
    }

    public static boolean pressLabel(ContainerEventHandler screen, String label) {
        for (GuiEventListener child : screen.children()) {
            // 1.19.3 keeps the pause menu's buttons in a grid.
            if (child instanceof ContainerEventHandler && pressLabel((ContainerEventHandler) child, label)) return true;
            if (!(child instanceof AbstractButton)) continue;
            AbstractButton button = (AbstractButton) child;
            if (button.getMessage().getString().equals(label)) {
                //#if MC >= 260400
                button.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0, false));
                //#elif MC >= 12109
                button.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
                //#else
                button.onPress();
                //#endif
                return true;
            }
        }
        return false;
    }

    private static Object loading;

    /** The game's loading screen is drawing. Ours covers it, and the menu takes over the moment it is done. */
    public static void loading(Object overlay, com.atw.modern.game.Canvas canvas, float progress, boolean done) {
        if (PLAIN) return;
        if (overlay != loading) {
            if (loading != null) com.atw.rebrand.skin.Loading.again();
            loading = overlay;
        }
        com.atw.rebrand.skin.Loading.draw(canvas, done ? 1 : progress);
        if (done) Atw.guard("Loading done", () -> Mc.endLoading());
    }

    /** Minecraft's click while our interface sounds are on. */
    public static net.minecraft.client.resources.sounds.SoundInstance sound(net.minecraft.client.resources.sounds.SoundInstance sound) {
        try {
            //#if MC >= 12111
            String name = sound.getIdentifier().toString();
            //#else
            String name = sound.getLocation().toString();
            //#endif
            return name.equals("minecraft:ui.button.click") && com.atw.rebrand.skin.Sounds.ours() ? Mc.sound("click") : sound;
        } catch (RuntimeException | LinkageError unusual) {
            return sound;
        }
    }
}
