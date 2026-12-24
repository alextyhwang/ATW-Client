package com.atw.rebrand.skin;

/**
 * One mod in the list: icon, name and switch in one row, and below them in one line what it does. Every card has the same
 * edges and sizes. The page that owns it handles the clicks.
 */
final class ModCard {
    static final float WIDTH = 340, HEIGHT = 96, STEP = HEIGHT + 15, COMPACT = 58, PAD = 16, LINE = WIDTH - 2 * PAD;
    private static final float ICON = 36, NAME = PAD + ICON + 12;

    String icon, name;
    ModAbout about;
    /** Only what is out of the ordinary, such as "Locked by server"; it takes the place of the line. Else empty. */
    String state;
    /** False when there is nothing the player should do about it. */
    boolean warns = true;
    boolean on, switchable;
    /** One object per card, for its hover and its switch. */
    Object key, toggle;

    static boolean overSwitch(float x, float y, float height, boolean compact) { return Page.over(x + 254, y, 86, compact ? height : PAD + ICON + 4); }

    /** inside is whether the pointer is on the card, live is false for the one being dragged. */
    void draw(float x, float y, float height, boolean compact, boolean live, boolean inside) {
        // The card grows a little under the pointer, nothing else.
        float s = Paint.s, grow = 3 * Surface.hover(key, inside), left = Paint.x(x - grow), top = Paint.y(y - grow), wide = (WIDTH + 2 * grow) * s, tall = (height + 2 * grow) * s;
        Paint.begin();
        if (!live) Paint.softShadow(left, top + 9 * s, wide, tall, 24 * s, 0x88070612);
        Paint.rect(left, top + tall, wide, 4 * s, 0xFF19191D);
        Paint.gradient(left, top, wide, tall, 0xFF3C3C41, 0xFF313136);
        Paint.end();
        float middle = compact ? y + height / 2 : y + PAD + ICON / 2, room = (switchable ? 256 : WIDTH - PAD) - NAME;
        Sprites.draw(Sprites.has(icon) ? icon : "missing", Paint.x(x + PAD), Paint.y(middle - ICON / 2), ICON * s, true);
        // Two sizes and no more, so that names do not all look different.
        float type = Page.wide(name, 21) <= room ? 21 : 17;
        Page.text(Page.fit(name, type, room), x + NAME, middle - 11.5f * type / 21, type, Surface.TEXT);
        boolean overSwitch = inside && switchable && overSwitch(x, y, height, compact);
        if (switchable) Surface.toggle(Paint.x(x + 268), Paint.y(middle - 11.5f), on, Surface.hover(toggle, on), overSwitch ? 1 : 0);
        if (compact) return;
        float line = ModAbout.lineSize();
        Page.text(Page.fit(state.isEmpty() ? about.line : state, line, LINE), x + PAD, y + PAD + ICON + 11 + (17 - line) * 0.55f, line, state.isEmpty() ? Surface.QUIET : warns ? 0xFFFFB45E : Surface.OFF);
    }
}
