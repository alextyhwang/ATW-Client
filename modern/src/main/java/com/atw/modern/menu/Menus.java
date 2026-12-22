package com.atw.modern.menu;

import com.atw.modern.Atw;
import com.atw.modern.game.Mc;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;

/** Puts our menus in the place of Minecraft's and Lunar's. */
public final class Menus {
    private static final boolean PLAIN = Boolean.getBoolean("atw.plainMenus");
    private static Screen last, original;
    private static String home;
    /** Whether the Lunar page on screen was asked for, and whether a world was left since our menu was last shown. */
    private static boolean chosen, left;

    private Menus() {}

    /** Asked for every screen about to open, before Lunar puts its own in its place. */
    public static Screen instead(Screen screen) {
        if (PLAIN || screen == null || screen instanceof AtwScreen) return screen;
        if (screen instanceof TitleScreen && Mc.mc().level == null) return new MainMenu();
        if (screen instanceof PauseScreen && screen != original && Mc.mc().level != null && screen.getTitle().getString().equals(net.minecraft.client.resources.language.I18n.get("menu.game"))) return new PauseMenu(screen);
        return screen;
    }

    /** Minecraft's own pause menu, for the rare case that ours cannot leave a world itself. */
    static void showOriginal(Screen screen) {
        original = screen;
        Mc.open(screen);
    }

    public static void tick() {
        boolean playing = Mc.mc().level != null;
        Screen now = Mc.screen();
        if (now != last) {
            // A Lunar page opened over one of our menus by the player's own key stays.
            chosen = last instanceof AtwScreen && !left;
            last = now;
            Atw.log("screen " + (now == null ? "none" : now.getClass().getName()));
        }
        if (playing) left = true;
        if (PLAIN || now == null || now instanceof AtwScreen || playing) return;
        // At startup and after leaving a world Lunar opens its main menu without asking.
        String page = page(now);
        if (page == null || chosen && !page.equals(home)) return;
        home = page;
        left = false;
        Mc.open(new MainMenu());
    }

    /** Lunar shows all of its pages in one screen class. This is the class of the page inside, or null for other screens. */
    private static String page(Screen screen) {
        if (!screen.getClass().getName().startsWith("com.moonsworth.")) return null;
        for (java.lang.reflect.Field field : screen.getClass().getDeclaredFields()) {
            try {
                field.setAccessible(true);
                Object value = java.lang.reflect.Modifier.isStatic(field.getModifiers()) ? null : field.get(screen);
                if (value != null && value.getClass().getName().startsWith("com.moonsworth.")) return value.getClass().getName();
            } catch (ReflectiveOperationException | RuntimeException closed) {
                // Another field may still tell.
            }
        }
        return null;
    }

    /** Presses one of the buttons of a Minecraft screen, found by the translation of its words. */
    public static boolean press(Screen screen, String... keys) {
        for (String key : keys) if (pressLabel(screen, net.minecraft.client.resources.language.I18n.get(key))) return true;
        return false;
    }

    public static boolean pressLabel(ContainerEventHandler screen, String label) {
        for (GuiEventListener child : screen.children()) {
            // 1.19.3 keeps the pause menu's buttons in a grid.
            if (child instanceof ContainerEventHandler && pressLabel((ContainerEventHandler) child, label)) return true;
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
