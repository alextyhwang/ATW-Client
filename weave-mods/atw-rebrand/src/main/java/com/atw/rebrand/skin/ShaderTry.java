package com.atw.rebrand.skin;

import com.atw.rebrand.skin.ShaderLink.Row;
import com.atw.rebrand.skin.ShaderLink.State;
import java.util.ArrayList;
import java.util.List;

/**
 * A look over the player's own world, with nothing in front of it but a slim bar: what it is, what it costs here, keep it or
 * not. Undo brings back exactly what was on.
 */
final class ShaderTry {
    private static final long SETTLE = 700_000_000L, SECOND = 1_000_000_000L;
    private static String key, before;
    private static int now, then, frames;
    private static long since;
    private static boolean leaving, asked;

    private ShaderTry() {}

    static void start(String look) {
        before = "";
        State state = Shaders.LINK.state();
        if (state != null) for (Row row : state.rows()) if (row.active) before = row.key;
        key = look;
        now = then = -1;
        leaving = asked = false;
        count();
        Shaders.ENGINE.showTry();
    }

    private static void count() {
        since = System.nanoTime() + SETTLE;
        frames = 0;
    }

    private static List<Row> choices() {
        List<Row> choices = new ArrayList<>();
        State state = Shaders.LINK.state();
        if (state != null) for (Row row : state.rows()) if (row.kind.equals("look") || row.kind.equals("pack")) choices.add(row);
        return choices;
    }

    static void turn(int by) {
        List<Row> choices = choices();
        if (leaving || !asked || choices.isEmpty()) return;
        int at = 0;
        for (int i = 0; i < choices.size(); i++) if (choices.get(i).key.equals(key)) at = i;
        key = choices.get(Math.floorMod(at + by, choices.size())).key;
        use();
    }

    private static void use() {
        now = -1;
        count();
        Shaders.LINK.use(key);
    }

    static void keep() { if (!leaving) Shaders.ENGINE.closeScreen(); }

    static void undo() {
        if (leaving) return;
        leaving = true;
        // Still measuring: nothing has changed yet.
        if (!asked) Shaders.ENGINE.closeScreen();
        else Shaders.LINK.use(before);
    }

    static boolean key(int code) {
        if (code == GameShaders.LEFT || code == GameShaders.RIGHT) turn(code == GameShaders.RIGHT ? 1 : -1);
        else if (code == GameShaders.ENTER) keep();
        else return false;
        return true;
    }

    static void draw() {
        ShaderLink link = Shaders.LINK;
        link.inUse();
        String loading = Shaders.work();
        State state = link.state();
        Row row = null;
        if (state != null) for (Row each : state.rows()) if (each.key.equals(key) && !each.kind.equals("off")) row = each;
        boolean busy = !loading.isEmpty() || row != null && row.progress >= 0;
        if (busy) count();
        else measure();
        if (leaving && !Shaders.busy() && active(state).equals(before)) { Shaders.ENGINE.closeScreen(); return; }

        float bottom = Room.bottom(), width = Math.min(940, 2 * (720 - Paint.design(0, true)) - 24), x = 720 - width / 2, y = bottom - 84;
        Page.area(x, y, width, 66, button -> { });
        Paint.begin();
        Paint.softShadow(Paint.x(x), Paint.y(y + 6), width * Paint.s, 66 * Paint.s, 24 * Paint.s, 0x80070612);
        Paint.rect(Paint.x(x), Paint.y(y + 66), width * Paint.s, 4 * Paint.s, 0xF2151519);
        Paint.rect(Paint.x(x), Paint.y(y), width * Paint.s, 66 * Paint.s, 0xF2252526);
        Paint.end();
        step(Icon.LEFT, x + 12, y, -1);
        step(Icon.RIGHT, x + width - 12 - 40 - 252, y, 1);
        Page.small("Undo", x + width - 12 - 110, y + 10, 110, false, "try.undo", button -> undo());
        Page.small("Keep", x + width - 12 - 110 - 10 - 110, y + 10, 110, true, "try.keep", button -> keep());

        float left = x + 68;
        String name = row == null ? "" : Page.fit(row.name, Type.ROW, 300);
        Page.text(name, left, y + 14, Type.ROW, Surface.LIT);
        String words = !loading.isEmpty() ? loading : busy || state != null && failed(state) ? state.status()
                : now < 0 ? "Measuring..." : now + " FPS now, " + then + " before";
        Page.text(Page.fit(words, Type.NOTE, Math.min(500, width - 460)), left, y + 40, Type.NOTE, asked && !busy && now >= 0 ? Surface.TEXT : Surface.QUIET);
    }

    /** What we asked for is not what is on. */
    private static boolean failed(State state) { return asked && !leaving && active(state).isEmpty(); }

    private static String active(State state) {
        if (state != null) for (Row row : state.rows()) if (row.active) return row.key;
        return "";
    }

    /** Counts this screen's own frames, one second at a time. */
    private static void measure() {
        long time = System.nanoTime();
        if (time < since) return;
        frames++;
        if (time - since < SECOND) return;
        int fps = (int) Math.round(frames * 1e9 / (time - since));
        since = time;
        frames = 0;
        if (asked) { now = now < 0 ? fps : (now + fps) / 2; return; }
        then = fps;
        asked = true;
        use();
    }

    private static void step(Icon icon, float x, float y, int by) {
        boolean over = Page.area(x, y + 12, 40, 40, button -> turn(by));
        Surface.iconButton(icon, Paint.x(x), Paint.y(y + 12), 40 * Paint.s, 40 * Paint.s, by < 0 ? "try.left" : "try.right", over);
    }
}
