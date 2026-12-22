package com.atw.rebrand.skin;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.menu.AtwScreen;
import com.atw.modern.menu.Menus;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.screens.Screen;

/** The design's game menu. */
public final class PauseMenu extends AtwScreen {
    /** Minecraft's own menu, kept because leaving a world is its work. */
    private final Screen original;

    public PauseMenu(Screen original) {
        super("Game menu", null);
        this.original = original;
    }

    @Override protected boolean press(int button) { return Press.at(button); }

    @Override protected boolean key(int code) {
        if (code != MENU_KEY) return false;
        ModsWindow.openMods(this);
        return true;
    }

    @Override protected void paint() {
        Paint.open();
        try { Paint.at(MainMenu.SIZE, () -> {
            Backdrop.window();
            Page.begin(this);
            float s = Paint.s, size = Type.size(20 * s);
            Wordmark.draw("GAME MENU", Paint.x(720), Paint.y(214), 305 * s);
            String version = "ATW Client " + MainMenu.version();
            MainMenu.footer(place(), MainMenu.corner(32), MainMenu.bottom(762), size, Surface.TEXT);
            MainMenu.footer(version, MainMenu.right(1408) - Type.width(version, size), MainMenu.bottom(762), size, Surface.TEXT);
            one("Back to Game", 306, true, this::close);
            one("ATW Options", 379, false, () -> ModsWindow.openMods(this));
            one("Minecraft Options", 452, false, () -> Mc.open(MainMenu.options(this)));
            one(Mc.mc().hasSingleplayerServer() ? "Save and Quit" : "Disconnect", 525, false, this::leave);
        }); } finally { Paint.close(); }
    }

    private static void one(String label, float y, boolean primary, Runnable press) {
        Page.button(label, 483, y, 474, 56, Surface.Size.NORMAL, 24, primary, label, button -> { Sounds.play("click"); press.run(); });
    }

    private void leave() {
        // Its buttons exist once it knows the size of the window. It is never shown.
        //#if MC >= 12111
        original.init(Canvas.width(), Canvas.height());
        //#else
        original.init(Mc.mc(), Canvas.width(), Canvas.height());
        //#endif
        if (!Menus.press(original, "menu.returnToMenu", "menu.disconnect")) Menus.showOriginal(original);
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
