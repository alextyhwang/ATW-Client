package com.atw.modern.menu;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import com.atw.modern.game.Pixels;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** The ATW surfaces: raised buttons, panels, the title and the background. */
final class Look {
    static final int TEXT = 0xFFE8E9EE, QUIET = 0xFFBDBDC4, OFF = 0xFF96979F, CARD = 0xF0252526, BODY = 0xF0343435;
    private static final String[][] LETTERS = {
        {"#######", "#######", "###.###", "###.###", "#######", "#######", "###.###", "###.###", "###.###", "###.###"},
        {"#######", "#######", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###.."},
        {"###....###", "###....###", "###....###", "###.##.###", "###.##.###", "##########", "##########", "####..####", ".###..###.", ".###..###."},
        null,
        {"#######", "#######", "###....", "###....", "###....", "###....", "###....", "###....", "#######", "#######"},
        {"###....", "###....", "###....", "###....", "###....", "###....", "###....", "###....", "#######", "#######"},
        {"###", "###", "###", "###", "###", "###", "###", "###", "###", "###"},
        {"#######", "#######", "###....", "###....", "######.", "######.", "###....", "###....", "#######", "#######"},
        {"###..###", "###..###", "####.###", "####.###", "########", "########", "###.####", "###.####", "###..###", "###..###"},
        {"#######", "#######", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###.."},
    };
    private static final int CELL = 6, EDGE = 14, LINE = 3;
    private static Pixels title, home;
    private static Theme.Accent titled;
    private static boolean looked;

    private Look() {}

    static void click() {
        //#if MC >= 260400
        Mc.mc().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK));
        //#else
        Mc.mc().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
        //#endif
    }

    static int mix(int a, int b, double t) {
        int out = 0;
        for (int shift = 0; shift < 24; shift += 8) out |= (int) Math.round((a >> shift & 255) * (1 - t) + (b >> shift & 255) * t) << shift;
        return out;
    }

    private static int light(int rgb, double by) {
        int out = 0;
        for (int shift = 0; shift < 24; shift += 8) out |= (int) Math.min(255, (rgb >> shift & 255) * by) << shift;
        return 0xFF000000 | out;
    }

    static void raised(Canvas c, int x, int y, int w, int h, boolean accent, boolean hot, boolean enabled) {
        Theme.Accent a = Theme.accent();
        int top = accent ? a.top : 0x53555D, middle = accent ? a.middle : 0x3D3E45, bottom = accent ? a.bottom : 0x292A30, rim = accent ? a.edge : 0x191A1F;
        double light = !enabled ? 0.62 : hot ? 1.2 : 1;
        int edge = h > 40 ? 6 : 4, bend = (int) (h * 0.543);
        c.fill(x - 2, y + 4, x + w + 2, y + h + edge + 5, 0x30000000);
        c.fill(x, y + h, x + w, y + h + edge, light(rim, light));
        for (int i = 0; i < h; i += 2)
            c.fill(x, y + i, x + w, Math.min(y + h, y + i + 2),
                    light(i < bend ? mix(top, middle, i / (double) bend) : mix(middle, bottom, (i - bend) / (double) (h - bend)), light));
        int glow = accent ? 0x10000000 | mix(a.top, 0xFFFFFF, 0.6) : 0x0AD8E3FF;
        for (int ring = 0; ring < 4; ring++) {
            int r = (ring + 1) * 3;
            c.fill(x, y, x + w, y + r, glow);
            c.fill(x, y + h - r, x + w, y + h, glow);
            c.fill(x, y + r, x + r, y + h - r, glow);
            c.fill(x + w - r, y + r, x + w, y + h - r, glow);
        }
    }

    /** Text of a design size, centred on a point. Capitals are 7 of the 8 pixels tall. */
    static void label(Canvas c, String text, double x, double y, int size, int argb) {
        double s = size / 8.0;
        c.push();
        c.translate(x, y);
        c.scale(s, s);
        c.translate(0, -3.5);
        c.centered(text, 0, 0, argb, true);
        c.pop();
    }

    static void text(Canvas c, String text, double x, double y, int size, int argb) {
        c.push();
        c.translate(x, y);
        c.scale(size / 8.0, size / 8.0);
        c.text(text, 0, 0, argb, true);
        c.pop();
    }

    static double width(String text, int size) {
        return Canvas.textWidth(text) * size / 8.0;
    }

    static String fit(String text, int size, double room) {
        if (width(text, size) <= room) return text;
        while (!text.isEmpty() && width(text + "...", size) > room) text = text.substring(0, text.length() - 1);
        return text + "...";
    }

    static void toggle(Canvas c, int x, int y, boolean on, boolean hot) {
        Theme.Accent a = Theme.accent();
        c.fill(x, y, x + 52, y + 26, on ? 0xFF000000 | a.bottom : 0xFF1B1B1E);
        int k = on ? x + 26 : x;
        c.fill(k, y, k + 26, y + 22, light(on ? a.middle : 0x5C5C60, hot ? 1.2 : 1));
        c.fill(k, y + 22, k + 26, y + 26, 0xFF000000 | (on ? a.edge : 0x2C2C2C));
    }

    static void background(Canvas c, boolean inWorld) {
        int w = Canvas.width(), h = Canvas.height();
        if (inWorld) {
            c.fill(0, 0, w, h, 0x9C101014);
            return;
        }
        if (!looked) {
            looked = true;
            home = Pixels.load("home", "/atw/home.png");
        }
        c.fill(0, 0, w, h, 0xFF1D1E22);
        if (home == null) return;
        double s = Math.max(w / (double) home.width, h / (double) home.height);
        int iw = (int) Math.ceil(home.width * s), ih = (int) Math.ceil(home.height * s);
        home.draw(c, (w - iw) / 2, (h - ih) / 2, iw, ih);
    }

    static void title(Canvas c, int centre, int y, int wide) {
        if (title == null || titled != Theme.accent()) paintTitle();
        int h = title.height * wide / title.width;
        title.draw(c, centre - wide / 2, y, wide, h);
    }

    private static void paintTitle() {
        Theme.Accent a = titled = Theme.accent();
        int across = 0, gap = 9;
        for (String[] l : LETTERS) across += l == null ? 22 : l[0].length() * CELL + gap;
        int w = across - gap + 2 * LINE, tall = 10 * CELL, h = tall + EDGE + 2 * LINE;
        byte[] face = new byte[w * h];
        int x = LINE, ink = 2;
        for (String[] l : LETTERS) {
            if (l == null) {
                x += 22;
                ink = 1;
                continue;
            }
            for (int py = 0; py < tall; py++)
                for (int px = 0; px < l[0].length() * CELL; px++)
                    if (l[py / CELL].charAt(px / CELL) == '#') face[(LINE + py) * w + x + px] = (byte) ink;
            x += l[0].length() * CELL + gap;
        }
        byte[] body = face.clone();
        for (int i = 0; i < w * h; i++) for (int up = 1; up <= EDGE && body[i] == 0 && i - up * w >= 0; up++) body[i] = face[i - up * w];
        if (title == null) title = new Pixels("title", w, h);
        for (int y = 0; y < h; y++) for (int px = 0; px < w; px++) {
            int i = y * w + px, argb = 0;
            if (face[i] != 0) {
                double down = (y - LINE) / (double) tall;
                boolean lit = y < 2 * LINE || face[i - LINE * w] == 0;
                argb = 0xFF000000 | (face[i] == 1 ? lit ? 0xFFFFFF : mix(0xFFFFFF, 0xC6CEDD, down) : lit ? mix(a.top, 0xFFFFFF, 0.6) : mix(mix(a.top, 0xFFFFFF, 0.17), a.middle, down));
            } else if (body[i] != 0) argb = 0xFF000000 | (body[i] == 1 ? 0x6B7384 : a.bottom);
            else if (near(body, w, h, px, y)) argb = 0xFF15161D;
            title.set(px, y, argb);
        }
        title.upload();
    }

    private static boolean near(byte[] body, int w, int h, int x, int y) {
        for (int py = Math.max(0, y - LINE); py <= Math.min(h - 1, y + LINE); py++)
            for (int px = Math.max(0, x - LINE); px <= Math.min(w - 1, x + LINE); px++) if (body[py * w + px] != 0) return true;
        return false;
    }
}
