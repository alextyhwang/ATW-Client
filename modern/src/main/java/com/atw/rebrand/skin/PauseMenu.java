package com.atw.rebrand.skin;

import com.atw.modern.game.GamePages;
import com.atw.modern.game.HostWorld;
import com.atw.modern.game.Mc;
import com.atw.modern.menu.AtwScreen;
import com.atw.modern.menu.Menus;
import java.util.List;
import java.util.Locale;

/** What Esc opens in a world: {@link GameMenu} in the place of Minecraft's game menu. */
public final class PauseMenu extends AtwScreen {
    public PauseMenu() { super("Game menu", null); }

    @Override protected boolean press(int button) { return Press.at(button); }

    @Override protected boolean key(int code) {
        if (!menuKey(code)) return false;
        ModsWindow.openMods(this);
        return true;
    }

    @Override protected void paint() {
        Paint.open();
        try { Paint.at(MainMenu.SIZE, () -> {
            Backdrop.window();
            Page.begin(this);
            float size = Type.size(20 * Paint.s);
            String version = "ATW Client " + MainMenu.version();
            MainMenu.footer(place(), MainMenu.corner(32), MainMenu.bottom(762), size, Surface.TEXT);
            MainMenu.footer(version, MainMenu.right(1408) - Type.width(version, size), MainMenu.bottom(762), size, Surface.TEXT);
            GameMenu.draw(HostWorld.owner(), "Advancements", this::choose);
        }); } finally { Paint.close(); }
    }

    private void choose(int number) {
        Sounds.play("click");
        switch (number) {
            case GameMenu.BACK -> close();
            case GameMenu.OPTIONS -> ModsWindow.openMods(this);
            case GameMenu.ADVANCEMENTS -> GamePages.advancements(this);
            case GameMenu.STATISTICS -> GamePages.statistics(this);
            case GameMenu.HOST -> ModsWindow.openWorld(this);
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
