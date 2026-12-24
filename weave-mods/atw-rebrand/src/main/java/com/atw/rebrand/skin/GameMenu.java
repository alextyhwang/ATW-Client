package com.atw.rebrand.skin;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.gui.achievement.GuiAchievements;
import net.minecraft.client.gui.achievement.GuiStats;

/**
 * The game menu. Escape opens the options window instead of Minecraft's screen, with that screen's buttons in {@link MenuRow} below
 * it. The screen itself is only asked for what its buttons do, because Lunar has a say in leaving a world.
 */
public final class GameMenu extends GuiIngameMenu {
    /** Numbers of its buttons; the second is Lunar's. */
    static final int LEAVE = 1, HOST = 101;

    private GameMenu() {}

    /** Called where Minecraft opens its menu. False leaves it to Minecraft. */
    public static boolean open() {
        Minecraft game = Minecraft.getMinecraft();
        if (LunarButtons.failed() || game.currentScreen != null || game.theWorld == null) return false;
        return ModsWindow.openInGame();
    }

    static boolean inWorld() { return Minecraft.getMinecraft().theWorld != null && Minecraft.getMinecraft().thePlayer != null; }

    static List<String> names() {
        boolean own = GameRows.ownWorld();
        List<String> names = new ArrayList<>(List.of(MenuRow.BACK));
        if (own) names.add(MenuRow.HOST);
        names.addAll(List.of(MenuRow.ACHIEVEMENTS, MenuRow.STATISTICS, own ? MenuRow.LEAVE : MenuRow.DISCONNECT));
        return names;
    }

    static void press(String name) {
        Minecraft game = Minecraft.getMinecraft();
        GuiScreen window = game.currentScreen;
        switch (name) {
            case MenuRow.BACK: ModsWindow.close(); break;
            case MenuRow.HOST: SettingsPage.show(SettingsSide.WORLD, GameRows.HOST); break;
            case MenuRow.ACHIEVEMENTS: game.displayGuiScreen(new GuiAchievements(window, game.thePlayer.getStatFileWriter())); break;
            case MenuRow.STATISTICS: game.displayGuiScreen(new GuiStats(window, game.thePlayer.getStatFileWriter())); break;
            default:
                ModsWindow.leavePage();
                press(LEAVE);
        }
    }

    /** What a click on that button of Minecraft's menu does, with everything Lunar adds to it. */
    static void press(int button) {
        Minecraft game = Minecraft.getMinecraft();
        GameMenu menu = new GameMenu();
        ScaledResolution size = new ScaledResolution(game);
        menu.setWorldAndResolution(game, size.getScaledWidth(), size.getScaledHeight());
        for (Object each : new ArrayList<Object>(menu.buttonList)) if (((GuiButton) each).id == button) {
            try { menu.actionPerformed((GuiButton) each); }
            catch (Exception error) { throw new IllegalStateException(error); }
            return;
        }
        throw new IllegalStateException("The game menu has no button " + button);
    }
}
