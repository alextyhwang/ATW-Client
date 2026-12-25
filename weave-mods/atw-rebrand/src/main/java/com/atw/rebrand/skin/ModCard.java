package com.atw.rebrand.skin;

/**
 * One mod in the list: icon, name and switch in one row, and below them in one line what it does. Every card has the same
 * edges and sizes. The page that owns it handles the clicks.
 */
final class ModCard {
    static final float WIDTH = 340, HEIGHT = 96, STEP = HEIGHT + 15, COMPACT = 58, PAD = 16, LINE = WIDTH - 2 * PAD, GAP = 15;
    private static final float ICON = 36, NAME = PAD + ICON + 12, DOT = 7;
    static final String ONLY = "Only in ATW Client";

    String icon, name;
    ModAbout about;
    /** Only what is out of the ordinary, such as "Locked by server"; it takes the place of the line. Else empty. */
    String state;
    /** The other word a search found this by, or empty. Beside the name, or in place of the line where the name leaves no room. */
    String also = "";
    /** False when there is nothing the player should do about it. */
    boolean warns = true;
    boolean on, switchable;
    /** Marked with a dot: a mod that no other client has. */
    boolean ours;
    /** One object per card, for its hover and its switch. */
    Object key, toggle;

    /** How well a mod fits a search, or null. "atw" finds the ones with the dot. inside names one of its settings that fits, or is empty for another reason, or null. */
    static Search.Hit fit(Search search, String id, String name, String line, boolean ours, java.util.function.Supplier<String> inside) {
        Search.Hit hit = search.fit(Search.MOD + id, name, line);
        if (hit != null) return hit;
        if (ours && search.plain().length() > 2 && "atwclient".startsWith(search.plain())) return new Search.Hit(Search.TEXT * 4 + 3, "");
        String setting = inside.get();
        return setting == null ? null : new Search.Hit(Search.INSIDE * 4, setting);
    }

    /** Letters stop getting smaller with the window at some point; from there on two cards stand side by side instead of three. */
    static int columns() { return Paint.s < 0.8f ? 2 : 3; }

    static float width() { return columns() == 3 ? WIDTH : (ModsWindow.WIDTH - GAP) / 2; }

    static boolean overSwitch(float x, float y, float height, boolean compact) { return Page.over(x + width() - 86, y, 86, compact ? height : PAD + ICON + 4); }

    static float nameRoom(boolean switchable) { return (switchable ? width() - 80 : width() - PAD) - NAME; }

    /** inside is whether the pointer is on the card, live is false for the one being dragged. */
    void draw(float x, float y, float height, boolean compact, boolean live, boolean inside) {
        // The card grows a little under the pointer, nothing else.
        float s = Paint.s, grow = 3 * Surface.hover(key, inside), left = Paint.x(x - grow), top = Paint.y(y - grow), wide = (width() + 2 * grow) * s, tall = (height + 2 * grow) * s;
        Paint.begin();
        if (!live) Paint.softShadow(left, top + 9 * s, wide, tall, 24 * s, 0x88070612);
        Paint.rect(left, top + tall, wide, 4 * s, 0xFF19191D);
        Paint.gradient(left, top, wide, tall, 0xFF3C3C41, 0xFF313136);
        Paint.end();
        float middle = compact ? y + height / 2 : y + PAD + ICON / 2, room = nameRoom(switchable);
        Sprites.draw(Sprites.has(icon) ? icon : "missing", Paint.x(x + PAD), Paint.y(middle - ICON / 2), ICON * s, true);
        float letters = ModAbout.nameSize();
        String shown = Page.fit(name, letters, ours ? room - DOT - 9 : room);
        Page.line(shown, x + NAME, middle, letters, Surface.TEXT);
        if (ours) {
            float dot = Math.max(3, Math.round(DOT * s)), at = Math.round(Paint.x(x + NAME + 9) + Page.width(shown, letters) * s);
            Paint.begin();
            Paint.rect(at, Math.round(Paint.y(middle) - dot / 2), dot, dot, 0xFF000000 | Theme.accent().top);
            Paint.end();
        }
        float behind = Page.width(shown, letters) + (ours ? DOT + 9 : 0) + 12;
        boolean beside = !also.isEmpty() && shown.equals(name) && behind + Page.width(also, Type.NOTE) <= room;
        if (beside) Page.line(also, x + NAME + behind, middle, Type.NOTE, Surface.OFF);
        if (inside && !shown.equals(name)) Page.whole(name);
        else if (inside && ours) Page.tip(ONLY);
        boolean overSwitch = inside && switchable && overSwitch(x, y, height, compact);
        if (switchable) Surface.toggle(Paint.x(x + width() - 72), Paint.y(middle - 11.5f), on, Surface.flip(toggle, on), overSwitch ? 1 : 0);
        if (compact) return;
        String words = !state.isEmpty() ? state : also.isEmpty() || beside ? about.line : also, line = Page.fit(words, Type.NOTE, width() - 2 * PAD);
        if (inside && !line.equals(words)) Page.tip(words);
        // As far from the lower edge as the icon is from the upper one.
        Page.line(line, x + PAD, y + HEIGHT - PAD - Type.of(Type.NOTE) * 0.375f / s, Type.NOTE, state.isEmpty() ? Surface.QUIET : warns ? 0xFFFFB45E : Surface.OFF);
    }
}
