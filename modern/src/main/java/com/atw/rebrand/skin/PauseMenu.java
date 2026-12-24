package com.atw.rebrand.skin;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.GamePages;
import com.atw.modern.game.HostWorld;
import com.atw.modern.game.Mc;
import com.atw.modern.menu.AtwScreen;
import com.atw.modern.menu.Menus;
import com.atw.modern.old.Minecraft;
import com.atw.modern.old.Mouse;
import java.util.List;
import java.util.Locale;

/**
 * ATW Options: what Esc and Right Shift open in a world. {@link Menus} shows Lunar's HUD editor in its place, with {@link HudMenu} in the middle, so that
 * the HUD can be dragged; this screen of our own has the same look for when that page is not there.
 */
public final class PauseMenu extends AtwScreen {
    public PauseMenu() { super("ATW Options", null); }

    @Override protected boolean press(int button) { return Press.at(button); }

    @Override protected boolean key(int code) {
        if (!menuKey(code)) return false;
        close();
        return true;
    }

    @Override protected void paint() {
        Paint.open();
        try {
            Backdrop.window();
            Page.begin(this);
            float size = Type.size(20 * Paint.s);
            if (playing()) MainMenu.footer(place(), MainMenu.corner(32), MainMenu.bottom(762), size, Surface.TEXT);
            MainMenu.footer(Version.NAME, MainMenu.right(1408) - Type.width(Version.NAME, size), MainMenu.bottom(762), size, Surface.TEXT);
            HudMenu.draw(playing(), HostWorld.owner(), "Advancements", false, PauseMenu::choose);
            Page.drawTip();
        } finally { Paint.close(); }
    }

    private static boolean playing() { return Mc.mc().level != null; }

    // ---- The same on top of Lunar's HUD editor

    private static final Object EDITOR = new Object();
    private static boolean swallowed;

    /** Drawn with the game's HUD, which is below Lunar's page; the page leaves its middle empty for it (modern/ui/atw.js). */
    public static void drawInEditor(Canvas canvas) {
        pointer();
        Minecraft.canvas = canvas;
        Paint.open();
        try {
            Page.begin(EDITOR);
            HudMenu.draw(true, HostWorld.owner(), "Advancements", true, PauseMenu::choose);
            Page.drawTip();
        } finally { Paint.close(); }
    }

    private static void pointer() {
        Mouse.x = (float) (Mc.pointerX() * Canvas.scale());
        Mouse.y = (float) (Mc.pointerY() * Canvas.scale());
    }

    /** The left button over Lunar's editor. True when it was on one of our buttons and the editor must not hear of it. */
    public static boolean pressInEditor(boolean down) {
        Mouse.left = down;
        pointer();
        if (!down) {
            boolean ours = swallowed;
            swallowed = false;
            return ours;
        }
        return swallowed = Press.at(0);
    }

    private static void choose(int number) {
        Sounds.play("click");
        // Whatever opens from here leads back here.
        PauseMenu back = new PauseMenu();
        switch (number) {
            case HudMenu.MODS -> ModsWindow.openMods(back);
            case HudMenu.SETTINGS -> ModsWindow.open(back, ModsWindow.SETTINGS);
            case HudMenu.BACK -> Mc.open(null);
            case HudMenu.ADVANCEMENTS -> GamePages.advancements(back);
            case HudMenu.STATISTICS -> GamePages.statistics(back);
            case HudMenu.HOST -> ModsWindow.openWorld(back);
            default -> Menus.leaveWorld();
        }
    }

    /** "Bed Wars  /  Hypixel": the sidebar's title, then the server. */
    private static String place() {
        boolean alone = Mc.mc().hasSingleplayerServer();
        String where = alone ? "Singleplayer" : Mc.serverName().isEmpty() ? "Multiplayer" : Mc.serverName();
        List<String> sidebar = Mc.sidebar();
        String title = sidebar.isEmpty() ? alone ? Mc.worldName() : "" : sidebar.get(0);
        if (!title.isEmpty() && title.equals(title.toUpperCase(Locale.ROOT))) {
            StringBuilder words = new StringBuilder();
            for (String word : title.toLowerCase(Locale.ROOT).split(" ")) if (!word.isEmpty()) words.append(words.length() == 0 ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            title = words.toString();
        }
        String both = title.isEmpty() ? where : title + "   /   " + where;
        return Type.canDraw(both) ? both : Type.canDraw(where) ? where : "Multiplayer";
    }
}
