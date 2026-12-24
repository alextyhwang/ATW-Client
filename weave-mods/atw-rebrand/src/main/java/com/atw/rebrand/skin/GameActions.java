package com.atw.rebrand.skin;

import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.achievement.GuiAchievements;
import net.minecraft.client.gui.achievement.GuiStats;
import org.lwjgl.input.Keyboard;

/** What Minecraft's game menu is for, from any screen. Every page opened here leads back to the screen it was called from. */
final class GameActions {
    /** The numbers of two of the menu's buttons: Minecraft's for leaving and Lunar's for its hosted worlds. */
    private static final int LEAVE = 1, HOSTED = 101;

    private GameActions() {}

    static boolean inWorld() { return Minecraft.getMinecraft().theWorld != null && Minecraft.getMinecraft().thePlayer != null; }

    /** The player's own singleplayer world: only there is something to host, and leaving saves it. */
    static boolean ownWorld() { return inWorld() && Minecraft.getMinecraft().isIntegratedServerRunning(); }

    /** The Settings tab at World, where the world is opened to others. */
    static boolean hostWorld() { return ModsWindow.openSettings(SettingsSide.WORLD, GameRows.HOST); }

    // In Minecraft only Done leads back from these two, and Escape goes to the game.

    static void achievements() {
        Minecraft game = Minecraft.getMinecraft();
        GuiScreen from = game.currentScreen;
        game.displayGuiScreen(new GuiAchievements(from, game.thePlayer.getStatFileWriter()) {
            @Override protected void keyTyped(char typed, int key) { if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(from); else super.keyTyped(typed, key); }
        });
    }

    static void statistics() {
        Minecraft game = Minecraft.getMinecraft();
        GuiScreen from = game.currentScreen;
        game.displayGuiScreen(new GuiStats(from, game.thePlayer.getStatFileWriter()) {
            @Override protected void keyTyped(char typed, int key) { if (key == Keyboard.KEY_ESCAPE) mc.displayGuiScreen(from); else super.keyTyped(typed, key); }
        });
    }

    /** Saves and quits to the title, or disconnects, as Minecraft's own button does. Lunar may ask first. */
    static void leave() { press(LEAVE); }

    /** Lunar's page for playing with friends who are elsewhere. */
    static void lunarHost() { press(HOSTED); }

    /** Lunar put its part into Minecraft's screen, so that screen does it, without ever being shown. */
    private static void press(int number) {
        Minecraft game = Minecraft.getMinecraft();
        ScaledResolution size = new ScaledResolution(game);
        Original menu = new Original();
        menu.setWorldAndResolution(game, size.getScaledWidth(), size.getScaledHeight());
        menu.press(number);
    }

    private static final class Original extends GuiIngameMenu {
        void press(int number) {
            for (GuiButton button : new ArrayList<>(buttonList)) if (button.id == number) {
                actionPerformed(button);
                return;
            }
            throw new IllegalStateException("The game menu has no button " + number);
        }
    }
}
