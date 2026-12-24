package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import com.atw.rebrand.ATWRebrand;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/**
 * "ATW Options": the HUD itself to arrange, with the way on to Mods and Settings in the middle, as in
 * Lunar. The grid, outlines and buttons are the design's; moving and scaling stay Lunar's.
 */
public final class HudEditor {
    /** What Lunar's colors mean while it draws the editor. */
    private static final int IDLE = 553648127, HOVERED = -2130706433, SELECTED = 1350565844, HANDLE = -8388652;
    private static final long CONFIRM_NANOS = 3_000_000_000L;
    private static final float TOP = 721, BAR = 378, LEFT = 720 - BAR / 2;
    private static boolean grid = true, marked, asking;
    private static long asked, openedBy;
    private static float faded = 1;
    private static long drawn;
    /** The editor in use, the game screen around it, and the menu it was opened from: null in the game. */
    private static Object current;
    private static GuiScreen view, from, menu;

    private HudEditor() {}

    /** The one way in for the main menu, its key and the game menu. In the game, Lunar opens the editor itself. */
    static boolean open() {
        if (LunarButtons.failed()) return false;
        asking = true;
        menu = Minecraft.getMinecraft().currentScreen;
        try { ModsWindow.openEditor(); }
        catch (RuntimeException | LinkageError error) { return LunarButtons.fail(error); }
        finally { asking = false; menu = null; }
        return true;
    }

    /** In a world, over the game itself: leaving goes back to the game. */
    static void openInGame() {
        if (LunarButtons.failed()) return;
        asking = true;
        menu = null;
        Minecraft.getMinecraft().currentScreen = null;
        try { ModsWindow.openEditor(); }
        catch (RuntimeException | LinkageError error) { LunarButtons.fail(error); }
        finally { asking = false; }
        // Without the editor Minecraft's own menu is better than nothing.
        if (Minecraft.getMinecraft().currentScreen == null) Minecraft.getMinecraft().displayGuiScreen(new net.minecraft.client.gui.GuiIngameMenu());
    }

    public static void layout(Object screen) {
        if (LunarButtons.failed()) return;
        try {
            GuiScreen shown = Minecraft.getMinecraft().currentScreen;
            if (screen != current) {
                if (!asking && ModsWindow.key(shown)) return;
                from = asking ? menu : null;
                current = screen;
                view = shown;
                openedBy = Keyboard.getEventNanoseconds();
            }
            asked = 0;
            for (String name : new String[]{HUD_EMOTES, HUD_HELP, HUD_REPORT}) Lunar.hide(Lunar.get(screen, name));
            Paint.measure();
            Object bar = Lunar.get(screen, HUD_COSMETICS);
            Lunar.show(bar, () -> true);
            // Lunar already keeps pieces from being grabbed through these two.
            float[] middle = HudMenu.area(playing());
            place(screen, Lunar.get(screen, HUD_MODS), middle[0], middle[1], middle[2], middle[3], () -> middle(screen));
            place(screen, bar, LEFT, 708, BAR, 78, () -> bar(screen));
        } catch (RuntimeException | LinkageError error) {
            LunarButtons.fail(error);
        }
    }

    private static void place(Object screen, Object button, float x, float y, float width, float height, Runnable painter) {
        float unit = Paint.windowHeight() / Lunar.<Float>call(screen, MENU_HEIGHT);
        Lunar.bounds(button, Paint.x(x) / unit, Paint.y(y) / unit, width * Paint.s / unit, height * Paint.s / unit);
        LunarButtons.paint(button, (left, top, wide, tall, hovered) -> painter.run());
        Lunar.onClick(button, (left, top, pressed) -> {
            // Pressing anywhere on the screen starts a selection box; not here.
            Lunar.set(screen, HUD_X, 0f);
            Lunar.set(screen, HUD_Y, 0f);
            return Page.press(pressed);
        });
    }

    /** Fades while a piece is moved, so the middle of the screen can be seen and used. */
    private static void middle(Object screen) {
        long now = System.nanoTime();
        float step = Math.min(1, (now - drawn) / 120_000_000f), alpha = Paint.alpha;
        drawn = now;
        boolean moving = Mouse.isButtonDown(0) && (Lunar.get(screen, HUD_MOVING) != null || Lunar.get(screen, HUD_SCALING) != null);
        faded = Math.max(0.12f, Math.min(1, faded + (moving ? -step : step)));
        Paint.alpha = alpha * faded;
        try {
            HudMenu.draw(playing(), GameActions.ownWorld(), "Achievements", true, HudEditor::chosen);
        } finally { Paint.alpha = alpha; }
    }

    private static boolean playing() { return GameActions.inWorld(); }

    private static void chosen(int button) {
        Minecraft game = Minecraft.getMinecraft();
        switch (button) {
            case HudMenu.MODS: ModsWindow.openMods(false); break;
            case HudMenu.SETTINGS: ModsWindow.openMods(true); break;
            case HudMenu.BACK: leave(); break;
            case HudMenu.ADVANCEMENTS: GameActions.achievements(); break;
            case HudMenu.STATISTICS: GameActions.statistics(); break;
            case HudMenu.HOST: GameActions.hostWorld(); break;
            default: GameActions.leave();
        }
    }

    private static void bar(Object screen) {
        float s = Paint.s;
        Paint.begin();
        Paint.rect(Paint.x(LEFT), Paint.y(781), BAR * s, 5 * s, 0xFF141418);
        Paint.rect(Paint.x(LEFT), Paint.y(708), BAR * s, 73 * s, 0xFF252526);
        Paint.end();
        boolean sure = asked != 0 && System.nanoTime() - asked < CONFIRM_NANOS;
        Page.small(grid ? "Hide grid" : "Show grid", LEFT + 17, TOP, 134, false, "grid", button -> grid = !grid);
        Page.small(sure ? "Sure?" : "Reset", LEFT + 163, TOP, 96, false, "reset", button -> {
            if (sure) reset(screen);
            asked = sure ? 0 : System.nanoTime();
        });
        Page.small("Done", LEFT + 271, TOP, 90, false, "done", button -> leave());
        if (sure) Page.tip("Click again to move every item back to its default place. Ctrl+Z undoes it.");
        Page.drawTip();
    }

    /** One step back: to the menu the editor was opened from, or to the game. */
    private static void leave() {
        GuiScreen to = from;
        current = view = from = null;
        Minecraft.getMinecraft().displayGuiScreen(to);
    }

    /** Escape on any Lunar screen. True when it led one step back instead of closing everything. */
    public static boolean escape(Object shown) {
        if (LunarButtons.failed()) return false;
        try {
            if (shown == view) { leave(); return true; }
            return ModsWindow.escape(shown);
        } catch (RuntimeException | LinkageError error) {
            return LunarButtons.fail(error);
        }
    }

    /** The menu key closes what it opened. Not with the very press that opened it, and not as part of Ctrl+Z. */
    public static void key(Object screen, Object key) {
        if (LunarButtons.failed() || screen != current || key == null || Keyboard.isRepeatEvent() || Keyboard.getEventNanoseconds() == openedBy || GuiScreen.isCtrlKeyDown()) return;
        try { if (key.toString().equals(ModsWindow.menuKey())) { leave(); ModsWindow.closedByKey(); } }
        catch (RuntimeException | LinkageError error) { LunarButtons.fail(error); }
    }

    /** Lunar saves after a drag, but not after arrow keys, scaling or Ctrl+Z. Runs however the editor closes. */
    public static void closed(Object screen) {
        if (LunarButtons.failed()) return;
        try { save(screen); }
        catch (RuntimeException | LinkageError error) { LunarButtons.fail(error); }
    }

    private static void save(Object screen) { Lunar.call(Lunar.call(ModsWindow.client(screen), CLIENT_MODS), SAVE); }

    /** One step in Lunar's own undo list, so Ctrl+Z brings the whole layout back. */
    private static void reset(Object screen) {
        long now = System.currentTimeMillis();
        List<Object> undo = Lunar.get(screen, HUD_UNDO);
        for (Object widget : ModsWindow.list(Lunar.<Set<Object>>call(screen, HUD_WIDGETS))) {
            undo.add(Lunar.create(Lunar.type(screen, HUD_STEP), widget, Lunar.call(widget, WIDGET_ANCHOR), Lunar.call(widget, "getScale"), Lunar.call(widget, "getX"), Lunar.call(widget, "getY"), now));
            Lunar.call(widget, WIDGET_RESET);
        }
        for (AtwMod.Piece piece : ours()) piece.reset();
        save(screen);
    }

    /** Replaces the border Lunar draws around the whole screen. */
    public static boolean grid() {
        if (LunarButtons.failed()) return false;
        // Below the grid and the buttons. Before the design's own drawing begins, because it changes more than colors.
        if (current != null) for (AtwMod.Piece piece : ours()) piece.draw();
        Paint.open();
        // Before both groups of buttons, whichever Lunar draws first.
        if (current != null) { Page.begin(current); pieces(); }
        if (!grid) { Paint.close(); return true; }
        float s = Paint.s, width = Paint.windowWidth(), height = Paint.windowHeight(), step = 40 * s, line = Math.max(1, Math.round(s));
        Paint.begin();
        // The design centers a square, not a line.
        for (float x = (width / 2 + step / 2) % step; x < width; x += step) Paint.rect(Math.round(x), 0, line, height, 0x22FFFFFF);
        for (float y = (height / 2 + step / 2) % step; y < height; y += step) Paint.rect(0, Math.round(y), width, line, 0x22FFFFFF);
        Paint.end();
        Paint.close();
        return true;
    }

    // ---- What our own mods have on the screen, such as the map ----

    private static List<AtwMod.Piece> pieces;
    private static AtwMod.Piece dragged;
    private static float gripX, gripY;
    private static boolean held;

    private static List<AtwMod.Piece> ours() {
        if (pieces == null) {
            pieces = new java.util.ArrayList<>();
            for (AtwMod mod : AtwMod.all()) pieces.addAll(mod.pieces());
        }
        return pieces;
    }

    private static void pieces() {
        boolean down = Mouse.isButtonDown(0), pressed = down && !held;
        held = down;
        float unit = new net.minecraft.client.gui.ScaledResolution(Minecraft.getMinecraft()).getScaleFactor(), x = Page.mouseX / unit, y = Page.mouseY / unit;
        if (dragged != null && !down) { dragged.done(); dragged = null; }
        for (AtwMod.Piece piece : ours()) {
            float[] area = piece.area();
            if (area == null) continue;
            boolean over = x >= area[0] && y >= area[1] && x < area[0] + area[2] && y < area[1] + area[3];
            // Lunar's own item on top of it goes first, and so do the buttons in the middle.
            if (pressed && over && Lunar.get(current, HUD_MOVING) == null && Lunar.get(current, HUD_SCALING) == null && !button()) {
                dragged = piece;
                gripX = x - area[0];
                gripY = y - area[1];
            }
            if (dragged == piece) {
                piece.move(x - gripX, y - gripY);
                area = piece.area();
                // Lunar would start a selection box with this press.
                Lunar.set(current, HUD_X, 0f);
                Lunar.set(current, HUD_Y, 0f);
                if (area == null) continue;
            }
            Paint.begin();
            if (over || dragged == piece) Paint.rect(area[0] * unit, area[1] * unit, area[2] * unit, area[3] * unit, dragged == piece ? 0x40000000 | Theme.accent().top : 0x26FFFFFF);
            Paint.end();
            marked = over || dragged == piece;
            dashed(area[0] * unit, area[1] * unit, area[2] * unit, area[3] * unit, marked);
            marked = false;
        }
    }

    private static boolean button() {
        float[] middle = HudMenu.area(playing());
        return Page.over(middle[0], middle[1], middle[2], middle[3]) || Page.over(LEFT, 708, BAR, 78);
    }

    /** Replaces the logo in the middle. */
    public static boolean title() { return !LunarButtons.failed(); }

    public static void fill(Object matrix, float x, float y, float width, float height, int color) {
        float unit = Paint.open();
        int accent = Theme.accent().top;
        Paint.begin();
        if (color == HANDLE) {
            float s = Paint.s, side = 12 * s, left = (x + width / 2) * unit - side / 2, top = (y + height / 2) * unit - side / 2;
            Paint.rect(left - 2 * s, top - 2 * s, side + 4 * s, side + 4 * s, 0xFF19191D);
            Paint.rect(left, top, side, side, 0xFF000000 | accent);
        } else {
            marked = color != IDLE;
            if (color != IDLE) Paint.rect(x * unit, y * unit, width * unit, height * unit, color == HOVERED ? 0x26FFFFFF : color == SELECTED ? 0x40000000 | accent : color);
        }
        Paint.end();
        Paint.close();
    }

    /** Distance between dashes so a side starts and ends with one, as a browser spaces them. */
    private static float dashes(float length) {
        float dash = 6 * Paint.s;
        return length <= dash ? length : (length - dash) / Math.max(1, Math.round((length - dash) / (10 * Paint.s)));
    }

    /** Dashes six long and about four apart, as the design's outline is drawn. */
    public static void outline(Object matrix, float x, float y, float width, float height, float line, int color, int inner) {
        // Some widgets have no size until they have something to show.
        if (width < 1 || height < 1) return;
        float unit = Paint.open();
        dashed(x * unit, y * unit, width * unit, height * unit, marked || color == HANDLE);
        Paint.close();
        marked = false;
    }

    /** In real pixels, around the given area. */
    private static void dashed(float x, float y, float width, float height, boolean lit) {
        float s = Paint.s, thick = Math.max(1, Math.round(2 * s));
        int shade = lit ? 0xFF000000 | Theme.accent().top : 0x88FFFFFF;
        float left = Math.round(x) - thick, top = Math.round(y) - thick, right = Math.round(x + width) + thick, bottom = Math.round(y + height) + thick;
        Paint.begin();
        float across = dashes(right - left), down = dashes(bottom - top), dash = 6 * s;
        for (float at = left; at < right - 1; at += across) {
            Paint.rect(at, top, Math.min(dash, right - at), thick, shade);
            Paint.rect(at, bottom - thick, Math.min(dash, right - at), thick, shade);
        }
        for (float at = top; at < bottom - 1; at += down) {
            // The corners already have the horizontal dashes; painting them twice would show.
            float from = Math.max(at, top + thick), to = Math.min(at + dash, bottom - thick);
            Paint.rect(left, from, thick, to - from, shade);
            Paint.rect(right - thick, from, thick, to - from, shade);
        }
        Paint.end();
    }
}
