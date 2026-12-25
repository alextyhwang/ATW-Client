package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import com.atw.rebrand.ATWRebrand;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/** Which of Lunar's screens may open. Asked before a screen is there, so not one picture of the others is seen. */
public final class Gate {
    /** What ATW has no place for, whoever asks: friends, cosmetics, skins, emotes and their wheel, the store, messages, reporting a bug to Lunar. */
    private static final Set<String> SHUT = Set.of(FRIENDS_SCREEN, COSMETICS_SCREEN, SKINS_SCREEN, EMOTES_SCREEN, EMOTE_WHEEL, STORE_SCREEN, MESSAGE_SCREEN, REPORT_SCREEN);
    /** Those our skin is drawn over. If its hook did not know one of these classes, the screen would be Lunar's. */
    private static final Set<String> OURS = Set.of(MAIN_MENU, HUD_SCREEN, WINDOW_SCREEN);

    private Gate() {}

    public static GuiScreen instead(GuiScreen wanted) {
        if (wanted == null) return null;
        try {
            if (!Lunar.is(wanted, GAME_SIDE)) return wanted;
            Object inside = Lunar.get(wanted, GAME_SCREEN);
            if (inside != null && Lunar.is(inside, WRAPPED_MENU)) inside = Lunar.get(inside, WRAPPED_SCREEN);
            if (inside == null) return wanted;
            Question question = Question.of(inside);
            if (question != null) return new AskScreen(Minecraft.getMinecraft().currentScreen, question);
            String name = inside.getClass().getName().replace('.', '/');
            if (OURS.contains(name) && System.getProperty("atw.unfamiliar") != null) return new SafeScreen();
            if (!SHUT.contains(name)) return wanted;
            ATWRebrand.log("Lunar's screen stays closed: " + name.substring(name.length() - 61));
            // Whatever was on the screen stays there.
            return Minecraft.getMinecraft().currentScreen;
        } catch (RuntimeException | LinkageError error) {
            Safe.caught(error);
            return Minecraft.getMinecraft().theWorld == null ? new SafeScreen() : null;
        }
    }
}
