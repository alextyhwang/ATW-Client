package com.atw.rebrand.skin;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.util.EnumChatFormatting;

/** The design's pause menu over Minecraft's and Lunar's own buttons. */
public final class PauseMenu {
    private static final int BACK = 4, OPTIONS = 0, LEAVE = 1, CLIENT = 100;

    private PauseMenu() {}

    /** Draws the whole screen. False leaves it to the game. */
    public static boolean draw(List<GuiButton> buttons, int mouseX, int mouseY) {
        if (LunarButtons.failed()) return false;
        try {
            float unit = Paint.open();
            try { Paint.at(MainMenu.SIZE, () -> {
                Backdrop.window();
                float s = Paint.s, size = Type.size(20 * s);
                Wordmark.draw("GAME MENU", Paint.x(720), Paint.y(214), 305 * s);
                String version = "ATW Client 1.8.9";
                MainMenu.footer(place(), MainMenu.corner(32), MainMenu.bottom(762), size, Surface.TEXT);
                MainMenu.footer(version, MainMenu.right(1408) - Type.width(version, size), MainMenu.bottom(762), size, Surface.TEXT);
                boolean online = !Minecraft.getMinecraft().isSingleplayer();
                for (GuiButton button : buttons) {
                    switch (button.id) {
                        case BACK: one(button, "Back to Game", 483, 306, 474, 56, unit, mouseX, mouseY); break;
                        case CLIENT: one(button, "ATW Options", 483, 379, 474, 56, unit, mouseX, mouseY); break;
                        case OPTIONS: one(button, "Minecraft Options", 483, 452, 474, 56, unit, mouseX, mouseY); break;
                        case LEAVE: one(button, online ? "Disconnect" : "Save and Quit", 483, 525, 474, 56, unit, mouseX, mouseY); break;
                        default: button.visible = false;
                    }
                }
            }); } finally { Paint.close(); }
            return true;
        } catch (RuntimeException | LinkageError error) {
            return LunarButtons.fail(error);
        }
    }

    private static void one(GuiButton button, String label, float x, float y, float width, float height, float unit, int mouseX, int mouseY) {
        float s = Paint.s, left = Paint.x(x), top = Paint.y(y);
        button.xPosition = Math.round(left / unit);
        button.yPosition = Math.round(top / unit);
        button.setWidth(Math.round(width * s / unit));
        GameButtons.setHeight(button, Math.round(height * s / unit));
        button.visible = true;
        boolean hovered = button.enabled && mouseX * unit >= left && mouseX * unit < left + width * s && mouseY * unit >= top && mouseY * unit < top + height * s;
        float over = Surface.hover(button, hovered);
        boolean pressed = Surface.pressed(hovered), primary = button.id == BACK;
        float move = Surface.raised(left, top, width * s, height * s, Surface.Size.NORMAL, primary ? Theme.accent() : null, over, pressed, button.enabled);
        Surface.label(label, left, top + move, width * s, height * s, 24, Surface.light(over, pressed), button.enabled);
    }

    /** True when the button was handled here. */
    public static boolean pressed(GuiButton button) { return button.id == CLIENT && HudEditor.open(); }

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
