package com.atw.rebrand.skin;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.input.Keyboard;

/**
 * Draws {@link GameMenu} over Minecraft's own menu. The screen stays Minecraft's, and so does what its buttons do, because Lunar has a
 * say in some of it, such as leaving a world.
 */
public final class PauseMenu {
    /** Minecraft's numbers for its buttons, one of Lunar's, and two of ours. */
    private static final int LEAVE = 1, BACK = 4, ACHIEVEMENTS = 5, STATISTICS = 6, OPTIONS = 201, WORLD = 202;
    static final int LUNAR_HOST = 101;
    /** While the menu is on screen it is drawn more often than this. */
    private static final long GONE = 250_000_000L;
    private static GuiScreen shown;
    private static long seen;
    /** The menu's key was already down when this menu came up. */
    private static boolean held;

    private PauseMenu() {}

    static boolean inWorld() { return Minecraft.getMinecraft().theWorld != null && Minecraft.getMinecraft().thePlayer != null; }

    /** The game menu if it is, or was a moment ago, on screen. */
    static GuiScreen showing() { return shown != null && System.nanoTime() - seen < GONE ? shown : null; }

    /** Draws the whole screen. False leaves it to the game. */
    public static boolean draw(GuiScreen menu, List<GuiButton> buttons) {
        if (LunarButtons.failed()) { giveBack(buttons); return false; }
        try {
            boolean first = showing() != menu;
            shown = menu;
            seen = System.nanoTime();
            for (GuiButton button : buttons) button.visible = button instanceof Click;
            if (buttons.stream().noneMatch(Click.class::isInstance)) buttons.add(new Click());
            Paint.open();
            try { Paint.at(MainMenu.SIZE, () -> {
                Backdrop.window();
                Page.begin(Minecraft.getMinecraft());
                float size = Type.size(20 * Paint.s);
                String version = "ATW Client 1.8.9";
                MainMenu.footer(place(), MainMenu.corner(32), MainMenu.bottom(762), size, Surface.TEXT);
                MainMenu.footer(version, MainMenu.right(1408) - Type.width(version, size), MainMenu.bottom(762), size, Surface.TEXT);
                GameMenu.draw(GameRows.ownWorld(), "Achievements", button -> Click.chosen = button);
            }); } finally { Paint.close(); }
            // Lunar listens for the menu's key only while no screen is open.
            boolean down = Keyboard.isKeyDown(Keyboard.getKeyIndex(ModsWindow.menuKey().replace("KEY_", "")));
            if (first) held = down;
            if (down && !held) ModsWindow.openMods(false);
            held = down;
            return true;
        } catch (RuntimeException | LinkageError error) {
            giveBack(buttons);
            return LunarButtons.fail(error);
        }
    }

    /** Without the skin the menu is Minecraft's again, with all its buttons. */
    private static void giveBack(List<GuiButton> buttons) {
        if (!buttons.removeIf(Click.class::isInstance)) return;
        for (GuiButton button : buttons) button.visible = true;
    }

    /**
     * Stands in for Minecraft's buttons, whose places are not ours: it takes a click on one of the drawn buttons and has the number of
     * the one Minecraft or Lunar would have there.
     */
    private static final class Click extends GuiButton {
        private static final int[] NUMBERS = {BACK, OPTIONS, ACHIEVEMENTS, STATISTICS, WORLD, LEAVE};
        private static int chosen;

        Click() { super(0, 0, 0, ""); }

        @Override public boolean mousePressed(Minecraft game, int x, int y) {
            chosen = -1;
            Page.press(0);
            if (chosen < 0) return false;
            id = NUMBERS[chosen];
            return true;
        }
    }

    /** True when the button was handled here; all others are Minecraft's. */
    public static boolean pressed(GuiButton button) {
        if (LunarButtons.failed()) return false;
        return button.id == OPTIONS ? ModsWindow.openMods(false) : button.id == WORLD && ModsWindow.openSettings(SettingsSide.WORLD, GameRows.HOST);
    }

    /** What a click on that button of Minecraft's menu does, for a button that is not on ours. */
    static void press(int number) {
        Minecraft game = Minecraft.getMinecraft();
        Original menu = new Original();
        ScaledResolution size = new ScaledResolution(game);
        menu.setWorldAndResolution(game, size.getScaledWidth(), size.getScaledHeight());
        menu.press(number);
    }

    private static final class Original extends GuiIngameMenu {
        void press(int number) {
            for (GuiButton button : new ArrayList<>(buttonList)) if (button.id == number) try { actionPerformed(button); return; }
            catch (Exception error) { throw new IllegalStateException(error); }
            throw new IllegalStateException("The game menu has no button " + number);
        }
    }

    /** "Bed Wars  /  Hypixel": the sidebar's title, then the server. */
    private static String place() {
        Minecraft game = Minecraft.getMinecraft();
        String where = game.isSingleplayer() ? "Singleplayer" : game.getCurrentServerData() == null ? "Multiplayer" : game.getCurrentServerData().serverName;
        ScoreObjective sidebar = game.theWorld == null ? null : game.theWorld.getScoreboard().getObjectiveInDisplaySlot(1);
        String title = sidebar == null ? game.isSingleplayer() ? game.getIntegratedServer().getWorldName() : "" : EnumChatFormatting.getTextWithoutFormattingCodes(sidebar.getDisplayName()).trim();
        if (title.equals(title.toUpperCase(java.util.Locale.ROOT))) {
            StringBuilder words = new StringBuilder();
            for (String word : title.toLowerCase(java.util.Locale.ROOT).split(" ")) if (!word.isEmpty()) words.append(words.length() == 0 ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            title = words.toString();
        }
        String both = title.isEmpty() ? where : title + "   /   " + where;
        return Type.canDraw(both) ? both : Type.canDraw(where) ? where : "Multiplayer";
    }
}
