package com.atw.modern.menu;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.GamePages;
import com.atw.modern.game.Mc;
import com.atw.rebrand.skin.MainMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;

/**
 * What is shown for a frame in which a page of ours could not be drawn: a plain menu that needs nothing but Minecraft's own rectangles and letters. The page is
 * tried again with every frame, so one error is one frame, and a page that never works leaves a menu in our colors. Lunar's never comes back.
 */
public final class Safe {
    private static final int WIDTH = 200, HEIGHT = 20, STEP = 25, GROUND = 0xFF1B1B21, FACE = 0xFF343435, OVER = 0xFF46464A, EDGE = 0xFF19191D, MAIN = 0xFF2F6FE0, TEXT = 0xFFF0F0F4;

    private record Choice(String label, Runnable press) {}

    private Safe() {}

    private static List<Choice> choices(AtwScreen on) {
        List<Choice> all = new ArrayList<>();
        boolean playing = Mc.mc().level != null;
        if (on.parent != null) all.add(new Choice("Back", () -> Mc.open(on.parent)));
        else if (playing) all.add(new Choice("Back to Game", () -> Mc.open(null)));
        else {
            all.add(new Choice("Multiplayer", () -> Mc.open(new JoinMultiplayerScreen(on))));
            all.add(new Choice("Singleplayer", () -> Mc.open(new SelectWorldScreen(on))));
        }
        all.add(new Choice("Options", () -> Mc.open(GamePages.options(on))));
        if (playing) all.add(new Choice(Mc.mc().hasSingleplayerServer() ? "Save and Quit to Title" : "Disconnect", Menus::leaveWorld));
        else if (on instanceof MainMenu) all.add(new Choice("Quit", Mc.mc()::stop));
        return all;
    }

    private static int top(int count) { return Math.max(40, Canvas.height() / 2 - count * STEP / 2 + 10); }

    static void draw(Canvas canvas, AtwScreen on, double x, double y) {
        ground(canvas);
        List<Choice> all = choices(on);
        int left = Canvas.width() / 2 - WIDTH / 2, top = top(all.size()), chosen = at(on, x, y);
        canvas.centered("ATW CLIENT", Canvas.width() / 2, top - 24, TEXT, true);
        for (int i = 0; i < all.size(); i++) {
            int from = top + i * STEP;
            canvas.fill(left, from + 2, left + WIDTH, from + HEIGHT + 2, EDGE);
            canvas.fill(left, from, left + WIDTH, from + HEIGHT, i == chosen ? OVER : i == 0 ? MAIN : FACE);
            canvas.centered(all.get(i).label, Canvas.width() / 2, from + 6, TEXT, true);
        }
    }

    private static int at(AtwScreen on, double x, double y) {
        int count = choices(on).size(), left = Canvas.width() / 2 - WIDTH / 2, row = (int) Math.floor((y - top(count)) / STEP);
        return x < left || x >= left + WIDTH || row < 0 || row >= count || y - top(count) - row * STEP >= HEIGHT ? -1 : row;
    }

    static boolean press(AtwScreen on, double x, double y) {
        int chosen = at(on, x, y);
        if (chosen >= 0) choices(on).get(chosen).press.run();
        return chosen >= 0;
    }

    /** One color over everything. */
    public static void ground(Canvas canvas) { canvas.fill(0, 0, Canvas.width(), Canvas.height(), GROUND); }

    /** The same for the time in which the game loads something. */
    public static void loading(Canvas canvas, float progress) {
        ground(canvas);
        int middle = Canvas.width() / 2, y = Canvas.height() / 2;
        canvas.centered("ATW CLIENT", middle, y - 24, TEXT, true);
        canvas.fill(middle - 100, y, middle + 100, y + 8, EDGE);
        canvas.fill(middle - 100, y, middle - 100 + Math.round(200 * Math.max(0, Math.min(1, progress))), y + 8, MAIN);
    }
}
