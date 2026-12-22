package com.atw.modern.menu;

import com.atw.modern.Atw;
import com.atw.modern.game.Mc;
import java.util.function.BooleanSupplier;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

/** Puts our menus in the place of Minecraft's and Lunar's. */
public final class Menus {
    private static final boolean PLAIN = Boolean.getBoolean("atw.plainMenus");
    private static String last = "";

    private Menus() {}

    /** Asked for every screen about to open. */
    public static Screen instead(Screen screen) {
        if (PLAIN || screen == null || screen instanceof AtwScreen) return screen;
        if (screen instanceof TitleScreen && Mc.mc().level == null) return new MainMenu();
        return screen;
    }

    public static void tick() {
        Screen now = Mc.screen();
        String name = now == null ? "none" : now.getClass().getName();
        if (!name.equals(last)) Atw.log("screen " + (last = name));
        if (PLAIN || now == null || now instanceof AtwScreen) return;
        // Lunar opens its own main menu without asking, so it is replaced a moment later.
        if (now instanceof TitleScreen || Mc.mc().level == null && lunarMain(now)) Mc.open(new MainMenu());
        else if (now instanceof PauseScreen && ((PauseScreen) now).children().size() > 0) Mc.open(new PauseMenu(now));
    }

    private static boolean lunarMain(Screen screen) {
        return screen.getClass().getName().startsWith("com.moonsworth.") && screen.getTitle().getString().equals("Title Screen");
    }

    /** Presses one of the buttons of a Minecraft screen, found by the translation of its words. */
    public static boolean press(Screen screen, String... keys) {
        for (String key : keys) if (pressLabel(screen, net.minecraft.client.resources.language.I18n.get(key))) return true;
        return false;
    }

    public static boolean pressLabel(Screen screen, String label) {
        for (GuiEventListener child : screen.children()) {
            if (!(child instanceof AbstractButton)) continue;
            AbstractButton button = (AbstractButton) child;
            if (button.getMessage().getString().equals(label)) {
                //#if MC >= 260400
                button.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0, false));
                //#elif MC >= 12109
                button.onPress(new net.minecraft.client.input.KeyEvent(257, 0, 0));
                //#else
                button.onPress();
                //#endif
                return true;
            }
        }
        return false;
    }
}
