package com.atw.rebrand.skin;

/**
 * How large our pages are and what room they have, the same for every version. The one place that decides it.
 *
 * Everything is made of GUI pixels, squares of 2 real pixels and more, and a window only chooses how many: so a page is the same picture at every size.
 * The pages count in design pixels, two for each GUI pixel. So a size is even there, and x is even and y odd, counted from the middle 720, 405.
 * A window too small for the smallest size gets a smaller page, not smaller letters, and one with much room wider cards. src/launch/launchshow.cpp has the same numbers for its picture.
 */
final class Room {
    static final int LEAST = 2, MOST = 12;
    /**
     * The GUI pixels a window has to have, across and down, before one takes another real pixel: what a page with three cards needs. So 1280 x 720,
     * 1920 x 1080, 2560 x 1440 and 3840 x 2160 all have 640 x 360 and show the same picture, and with a title bar and a taskbar they keep their size.
     */
    private static final int ACROSS = 600, DOWN = 333;
    /**
     * The same on a screen with more pixels for a point, such as a MacBook's. There a GUI pixel of fewer than two points is hard to read, so it keeps
     * two as long as this much is left, and the pages take less room.
     */
    private static final int LEAST_ACROSS = 540, LEAST_DOWN = 320;
    /** While somebody drags the edge of the window, a larger size waits for this much more, so that it cannot flicker between two. */
    private static final int SLACK = 24, DRAGGED = 100;
    private static float windowWide, windowTall, windowScale;
    private static int held;

    /** The bar at the top of a page, and how far everything begins from the edge of its box. */
    static final float BAR = 48, INSET = 20, GAP = 12;
    /** The page has room for three cards side by side. Where the window has much more than that, they get wider, up to this, and the lists longer. */
    private static final float WIDE = 3 * 344 + 2 * GAP, WIDEST = 3 * 416 + 2 * GAP, NARROWEST = 660, TALL = 664, TALLEST = 832, LOWEST = 400, FULL = 0.8f, EDGE = 24, FROM_BAR = 98;
    /** What stays of the window above and below a page together, its lower edge included. */
    private static final float MARGIN = 40;
    /** Below the frame's upper edge the tabs, as high as the mark beside them. */
    private static final float TABS = 48, TAB = 104, BETWEEN = 8;
    /** The page inside the window with the tabs, the bar's middle, and the list below the bar. Design pixels. */
    static float left, right, width, top, end, middle, list, view;
    /** The left part of a page with two, as wide as a card, and where the right one begins. */
    static float side, start;

    /** The loading screen, which the launcher draws too: the squares of the name, where it stands, the words, and the track with the bar inside. */
    static final int MARK = 3;
    static final float NAME = 307, WORDS = 439, TRACK = 469, TRACK_WIDE = 580, BAR_HIGH = 16;
    /** How wide the track is here: a tiny window has less room. */
    static float track;

    private Room() {}

    /** Real pixels for one GUI pixel in a window of this many, on a screen with that many for a point. */
    static int cell(float wide, float tall, float scale) {
        int calm = Math.max(LEAST, Math.min(MOST, (int) Math.min(wide / ACROSS, tall / DOWN)));
        for (int cell = Math.min(MOST, Math.round(LEAST * scale)); cell > calm; cell--) if (wide >= cell * LEAST_ACROSS && tall >= cell * LEAST_DOWN) return cell;
        return calm;
    }

    /** Called with the window as it is now, before anything is drawn or clicked. */
    static int measure(float wide, float tall, float scale) {
        if (wide == windowWide && tall == windowTall && scale == windowScale) return held;
        int now = cell(wide, tall, scale);
        boolean dragged = held != 0 && scale == windowScale && Math.abs(wide - windowWide) < DRAGGED && Math.abs(tall - windowTall) < DRAGGED;
        if (dragged && now > held && cell(wide - SLACK, tall - SLACK, scale) <= held) now = held;
        windowWide = wide;
        windowTall = tall;
        windowScale = scale;
        lay(wide * 2 / now, tall * 2 / now);
        return held = now;
    }

    /** The window's size in design pixels. */
    private static void lay(float wide, float tall) {
        float across = Math.max(WIDE, Math.min(WIDEST, wide * FULL - 2 * EDGE)), down = Math.max(TALL, Math.min(TALLEST, tall * FULL));
        width = 12 * (float) Math.floor(Math.max(NARROWEST, Math.min(across, wide - 2 * EDGE - 24)) / 12);
        float high = 4 * (float) Math.floor(Math.max(LOWEST, Math.min(down, tall - MARGIN)) / 4), upper = 405 - high / 2;
        left = 720 - width / 2;
        right = left + width;
        top = upper + FROM_BAR;
        end = upper + high - EDGE;
        middle = top + BAR / 2;
        list = top + BAR + GAP;
        view = end - list;
        track = 4 * (float) Math.floor(Math.min(TRACK_WIDE, wide - 40) / 4);
        side = columns() > 2 ? card() : 4 * (float) Math.floor(width / 14);
        start = left + side + GAP;
    }

    /** Cards side by side on the Mods page: three, and two only where three have no room. */
    static int columns() { return width >= 1032 ? 3 : 2; }

    static float card() { return (width - (columns() - 1) * GAP) / columns(); }

    static float bar() { return track - 12; }

    /** The middle of the right part. */
    static float across() { return (start + right) / 2; }

    /** The window's edges in design pixels. */
    static float bottom() { return 405 + (float) Math.floor(windowTall / held); }

    static float above() { return 405 - (float) Math.floor(windowTall / held); }

    /** How much of the window is above and below the middle: small windows leave out what is seldom needed. */
    static boolean low() { return windowTall / held < 270; }

    /** The window around every page: its name, the tabs and the way out. */
    static void frame(String[] tabs, int tab, Page.Action choose, Page.Action close) {
        float s = Paint.s, upper = top - FROM_BAR, high = end - upper + EDGE;
        Paint.begin();
        Paint.softShadow(Paint.x(left - EDGE), Paint.y(upper + 22), (width + 2 * EDGE) * s, high * s, 70 * s, 0x6606071E);
        Paint.rect(Paint.x(left - EDGE), Paint.y(upper + high), (width + 2 * EDGE) * s, 8 * s, 0xFF151519);
        Paint.rect(Paint.x(left - EDGE), Paint.y(upper), (width + 2 * EDGE) * s, high * s, 0xFF252526);
        Paint.end();
        // A narrow window has room for the tabs only.
        float y = upper + EDGE, mark = Wordmark.width(Wordmark.NAME, 2) + EDGE, free = width - TABS - 16, gaps = (tabs.length - 1) * BETWEEN;
        boolean named = free - mark - gaps >= 88 * tabs.length;
        float wide = 2 * (float) Math.floor(Math.min(named ? TAB : 200, (free - (named ? mark : 0) - gaps) / tabs.length) / 2), x = right - TABS - 16 - tabs.length * wide - gaps;
        if (named) Wordmark.draw(Wordmark.NAME, Paint.x(left + Wordmark.width(Wordmark.NAME, 2) / 2), Paint.y(y), 2);
        for (int i = 0; i < tabs.length; i++) {
            int chosen = i;
            Page.button(tabs[i], x + (wide + BETWEEN) * i, y, wide, TABS, Surface.Size.NORMAL, Type.ROW, i == tab, tabs[i], button -> choose.run(chosen));
        }
        boolean over = Page.area(right - TABS, y, TABS, TABS, close);
        Surface.iconButton(Icon.X, Paint.x(right - TABS), Paint.y(y), TABS * s, TABS * s, Icon.X, over);
    }
}
