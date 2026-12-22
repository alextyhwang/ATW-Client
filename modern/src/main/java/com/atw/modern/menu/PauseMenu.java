package com.atw.modern.menu;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import net.minecraft.client.gui.screens.Screen;

public final class PauseMenu extends AtwScreen {
    /** Minecraft's own menu, kept because leaving a world is its work. */
    private final Screen original;

    public PauseMenu(Screen original) {
        super("Game menu", null);
        this.original = original;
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

    @Override
    protected void page(Canvas c) {
        boolean alone = Mc.mc().hasSingleplayerServer();
        Look.title(c, 720, 200, 474);
        button(c, "Back to Game", 483, 306, 474, 56, 24, true, this::close);
        button(c, "ATW Options", 483, 379, 474, 56, 24, false, () -> Mc.open(new ModsPage(this)));
        button(c, "Minecraft Options", 483, 452, 474, 56, 24, false, () -> Mc.open(MainMenu.options(this)));
        button(c, alone ? "Save and Quit to Title" : "Disconnect", 483, 525, 474, 56, 24, false, this::leave);
        button(c, "Packs", 1304, 28, 104, 40, 16, false, () -> Mc.open(new PacksPage(this)));
        Look.text(c, "ATW Client " + MainMenu.version(), 32, 757, 16, Look.TEXT);
    }
}
