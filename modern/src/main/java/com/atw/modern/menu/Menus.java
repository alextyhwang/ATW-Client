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
    /** Whether a world was left since our menu was last shown. */
    private static boolean left;
    private static long expected;
    /** Set when our page cannot be used, so that Minecraft's own may open. */
    public static boolean packsFailed;

    /** Set while a button of ours asks for Iris' own screen, where a pack's single settings are. */
    private static boolean asked;

    private Menus() {}

    public static boolean plain() {
        return PLAIN;
    }

    /** A computer that is still busy starting can take this long to bring up Lunar's page. */
    private static final long PATIENCE = 6_000_000_000L;
    /** What Lunar's web page shows now, and the page on the screen that may show it. */
    private static String route = "", page = "";

    /** Ticks until Lunar's editor should be there. */
    private static int coming;

    /** ATW Options: Lunar's editor for the HUD with our middle, as soon as nothing else is on the screen. */
    private static Screen editor() {
        coming = 40;
        return null;
    }

    /** The places of things on the screen, for one of our buttons. In a world that is ATW Options; on the main menu there is no HUD to see. */
    public static void arrange() {
        if (Mc.mc().level != null) Mc.open(new PauseMenu());
    }

    public static boolean canArrange() { return Mc.mc().level != null; }

    /** Whether the middle of Lunar's editor is ours now. */
    public static boolean ours() { return Atw.minimap.arranging; }

    /** Our part of the editor could not be drawn: the menu of our own instead, which has a plain form as well. */
    public static void editorFailed() {
        fallen = true;
        Mc.open(new PauseMenu());
    }

    private static void reach() {
        expected = System.nanoTime();
        Mc.open(null);
        Mc.press(com.atw.modern.game.Keys.toGame(com.atw.modern.link.LunarMods.menuCode()));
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
        if (!PLAIN) seen("");
        if (PLAIN || screen == null || screen instanceof AtwScreen) return screen;
        if (screen.getClass().getName().startsWith("com.moonsworth.")) return lunars(screen);
        if (screen instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen) servers = System.nanoTime();
        if (screen instanceof TitleScreen && Mc.mc().level == null) return new MainMenu();
        //#if MC >= 11904
        // Minecraft's welcome before its first menu, also when it could not read its settings. ATW asks nothing, and the settings are in ours.
        if (screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            Mc.mc().options.onboardAccessibility = false;
            Mc.mc().options.save();
            return new MainMenu();
        }
        //#endif
        if (screen instanceof PackSelectionScreen && !packsFailed) {
            ModsWindow.openPacks(Mc.screen());
            return Mc.screen();
        }
        // Iris' key, and its entry on Sodium's page. The class moved to another package, but kept its name.
        if (!asked && iris(screen) && !iris(Mc.screen())) {
            ModsWindow.openShaders(Mc.screen());
            return Mc.screen();
        }
        if (screen instanceof PauseScreen && screen != original && Mc.mc().level != null && screen.getTitle().getString().equals(net.minecraft.client.resources.language.I18n.get("menu.game"))) return com.atw.modern.link.Bridge.ready() ? editor() : new PauseMenu();
        return screen;
    }

    private static boolean iris(Screen screen) {
        return screen != null && screen.getClass().getName().endsWith(".iris.gui.screen.ShaderPackScreen");
    }

    /** For our buttons that lead to a mod's own screen, Iris' too. */
    public static void openAsked(Screen screen) {
        asked = true;
        try { Mc.open(screen); }
        finally { asked = false; }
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

    // ---- Lunar's own screens

    /**
     * The pages of Lunar's we use: a new or changed waypoint, and what single mods bring along, such as the recordings of Replay. Every other
     * page is ours, or has no place here; com.atw.start.Patch cuts those in Lunar's jar as well.
     */
    static final java.util.Set<String> USED = java.util.Set.of("/navigator", "/configure_waypoint", "/marker_wheel", "/spirit_leap", "/profit_tracker", "/profile_viewer", "/rewind", "/rewind_effects", "/rewinds_list");

    /** What opens in the place of one of Lunar's screens. It is asked before the screen is there, so not one frame of it is seen. */
    private static Screen lunars(Screen screen) {
        String path = path(screen);
        boolean playing = Mc.mc().level != null;
        Screen question = path == null ? com.atw.rebrand.skin.AskScreen.of(inside(screen), Mc.screen()) : null;
        if (question != null) return question;
        if (path != null && USED.contains(path)) {
            page = path;
            // The web page may be there already.
            if (route.equals(path)) seen(path);
            return screen;
        }
        // Its screens without a web page are the HUD editor and what its mods and servers ask in a world.
        if (path == null && playing) return screen;
        if (path == null && !left && Mc.screen() != null && !(Mc.screen() instanceof MainMenu)) return screen;
        Atw.log("Lunar's screen stays closed: " + (path == null ? screen.getClass().getSimpleName() : path));
        // Without an account Lunar puts its own sign-in in the place of the server list. Ours is the launcher's window.
        if (!playing && servers != 0 && System.nanoTime() - servers < PATIENCE) {
            servers = 0;
            com.atw.modern.link.Bridge.addAccount();
        }
        return playing ? null : new MainMenu();
    }

    /** When the server list was last asked for, and 0 once it is there. */
    private static long servers;

    /** For our button. Lunar can put its page in the place of the list before {@link #instead} is asked, which then never sees the list. */
    public static void openServers(Screen from) {
        servers = System.nanoTime();
        Mc.open(new net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen(from));
    }

    /** Lunar's own main menu, which opens unseen behind ours. */
    private static final String HOME = "/home";
    private static boolean behind;

    /** Until another page opens it works on for every frame: three quarters of a small graphics chip, for nothing. Showing our menu once more closes it, as every page of ours does. */
    private static void rest(Screen now) {
        if (!behind || !(now instanceof MainMenu) || !((MainMenu) now).settled()) return;
        behind = false;
        Mc.open(now);
    }

    /** Tells the changed screen class in Lunar's jar which page it may draw. None is the rule. */
    private static void seen(String path) {
        if (path.isEmpty()) page = "";
        System.setProperty("atw.page", path);
    }

    /** The route of a web page, or null for a screen without one. getPath is one of the few names Lunar does not scramble. */
    private static String path(Screen screen) {
        Object inside = inside(screen);
        String[] found = {null};
        if (inside != null) held(inside, value -> {
            if (!value.getClass().getName().startsWith("com.moonsworth.")) return false;
            try {
                java.lang.reflect.Method method = value.getClass().getMethod("getPath");
                if (method.getReturnType() != String.class) return false;
                method.setAccessible(true);
                String path = (String) method.invoke(value);
                if (path == null || !path.startsWith("/")) return false;
                found[0] = path;
                return true;
            } catch (ReflectiveOperationException none) {
                return false;
            }
        });
        return found[0];
    }

    public static void tick() {
        boolean playing = Mc.mc().level != null;
        Screen now = Mc.screen();
        if (now instanceof net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen) servers = 0;
        rest(now);
        com.atw.rebrand.skin.Living.tick();
        // Whatever comes in the place of our menu first, a server from the settings or a question of Minecraft's: the launcher's picture must not stay over it.
        if ((playing || now != null && !(now instanceof AtwScreen) && !now.getClass().getName().startsWith("com.moonsworth.")) && !Mc.loading()) com.atw.rebrand.skin.Show.other();
        if (now != last) {
            // It is here, so closing it again is the player's wish and no reason to ask once more.
            if (now != null && editor(now)) expected = 0;
            last = now;
            Atw.minimap.arranging = !PLAIN && playing && now != null && editor(now);
            Atw.log("screen " + (now == null ? "none" : now.getClass().getName()));
        }
        if (coming > 0 && playing) {
            if (now != null) coming = 0;
            else if (coming-- == 40) reach();
            else if (coming == 0) {
                fallen = true;
                Mc.open(new PauseMenu());
            }
        }
        if (playing) left = true;
        else if (now instanceof AtwScreen) {
            left = false;
            System.clearProperty("atw.lunar.starting");
        }
        // However it came here: past setScreen, or a page Lunar changed into another one.
        if (!PLAIN && now != null && !(now instanceof AtwScreen) && now.getClass().getName().startsWith("com.moonsworth.")) {
            Screen ours = lunars(now);
            if (ours != now) Mc.open(ours);
        }
    }

    /** Which of its views Lunar's web page shows now. */
    public static void route(String path) {
        route = path;
        behind = path.equals(HOME);
        if (path.equals(page)) seen(path);
        Atw.log("menu page at " + path);
    }

    /** A page of Lunar's is on its way. It shows nothing until it is there, so these words do. */
    public static boolean waiting() { return !page.isEmpty() && !page.equals(route); }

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
        if (!com.atw.rebrand.skin.Loading.draw(canvas, done ? 1 : progress)) Safe.loading(canvas, progress);
        if (done) Atw.guard("Loading done", () -> Mc.endLoading());
    }

    /** The sound hook leaves Minecraft and Lunar buttons alone. */
    public static net.minecraft.client.resources.sounds.SoundInstance sound(net.minecraft.client.resources.sounds.SoundInstance sound) {
        return sound;
    }
}
