package com.atw.rebrand.skin;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiScreen;

/**
 * Esc in a world opens ATW Options, our {@link HudEditor}, in the place of Minecraft's game menu. That menu is on the screen for a moment and stays
 * empty; it comes back with all its buttons when the skin has failed.
 */
public final class PauseMenu {
    private PauseMenu() {}

    /** True leaves the screen empty. */
    public static boolean draw(GuiScreen menu, List<GuiButton> buttons) {
        boolean ours = !LunarButtons.failed();
        for (GuiButton button : buttons) button.visible = !ours;
        return ours;
    }

    /** True when a button was handled here; all are Minecraft's. */
    public static boolean pressed(GuiButton button) { return false; }

    /** Once a tick. A screen cannot be replaced while it is drawn or being opened. */
    public static void tick() {
        if (Minecraft.getMinecraft().currentScreen instanceof GuiIngameMenu && GameActions.inWorld() && !LunarButtons.failed()) HudEditor.openInGame();
    }
}
