package com.atw.rebrand.skin;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiMultiplayer;
import net.minecraft.client.gui.GuiOptions;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSelectWorld;

/** The main menu and the game menu when ours do not work. It has no button of Minecraft's, because those are drawn by our skin as well. */
final class SafeScreen extends GuiScreen {
    private static final int WIDTH = 200, HEIGHT = 20, STEP = 25;

    private static final class Choice {
        final String label;
        final Runnable press;

        Choice(String label, Runnable press) { this.label = label; this.press = press; }
    }

    private final List<Choice> choices = new ArrayList<>();

    @Override public void initGui() {
        choices.clear();
        if (mc.theWorld != null) {
            choices.add(new Choice("Back to Game", () -> mc.displayGuiScreen(null)));
            choices.add(new Choice("Options", () -> mc.displayGuiScreen(new GuiOptions(this, mc.gameSettings))));
            choices.add(new Choice(mc.isIntegratedServerRunning() ? "Save and Quit to Title" : "Disconnect", SafeScreen::leave));
            return;
        }
        choices.add(new Choice("Multiplayer", () -> mc.displayGuiScreen(new GuiMultiplayer(this))));
        choices.add(new Choice("Singleplayer", () -> mc.displayGuiScreen(new GuiSelectWorld(this))));
        choices.add(new Choice("Options", () -> mc.displayGuiScreen(new GuiOptions(this, mc.gameSettings))));
        choices.add(new Choice("Quit", mc::shutdown));
    }

    /** As Minecraft's own button does it. */
    private static void leave() {
        Minecraft game = Minecraft.getMinecraft();
        game.theWorld.sendQuittingDisconnectingPacket();
        game.loadWorld(null);
        game.displayGuiScreen(null);
    }

    private int top() { return Math.max(40, height / 2 - choices.size() * STEP / 2 + 10); }

    private int at(int x, int y) {
        int row = Math.floorDiv(y - top(), STEP);
        return Math.abs(2 * x - width) >= WIDTH || row < 0 || row >= choices.size() || y - top() - row * STEP >= HEIGHT ? -1 : row;
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        Safe.ground();
        Safe.title("ATW CLIENT", top() - 24);
        int left = width / 2 - WIDTH / 2, chosen = at(mouseX, mouseY);
        for (int i = 0; i < choices.size(); i++) {
            int y = top() + i * STEP;
            Gui.drawRect(left, y + 2, left + WIDTH, y + HEIGHT + 2, Safe.EDGE);
            Gui.drawRect(left, y, left + WIDTH, y + HEIGHT, i == chosen ? Safe.OVER : i == 0 ? Safe.MAIN : Safe.FACE);
            drawCenteredString(fontRendererObj, choices.get(i).label, width / 2, y + 6, Safe.TEXT);
        }
    }

    @Override protected void mouseClicked(int mouseX, int mouseY, int button) {
        int chosen = button == 0 ? at(mouseX, mouseY) : -1;
        if (chosen >= 0) choices.get(chosen).press.run();
    }

    @Override protected void keyTyped(char typed, int key) { if (key == 1 && mc.theWorld != null) mc.displayGuiScreen(null); }
}
