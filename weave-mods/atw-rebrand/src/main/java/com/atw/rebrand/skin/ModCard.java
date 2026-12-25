package com.atw.rebrand.skin;

/**
 * One mod in the list: icon, name and switch in one row, and below them in one line what it does. Every card has the same
 * edges and sizes. The page that owns it handles the clicks.
 */
final class ModCard {
    /** Icon, name and switch in one row, and one line below them over the whole card. What is seen has the same room above and below. An icon has 24 x 24 pixels, each a little less than one of the GUI's, but whole real ones (icon). A card in the compact list has only the first row. */
    static final float HEIGHT = 90, STEP = HEIGHT + 4 + 8, COMPACT = 52, PAD = 12;
    private static final float ICON = 36, NAME = PAD + ICON + 14, DOT = 4;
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

    static boolean overSwitch(float x, float y, float height, boolean compact) { return Page.over(x + Room.card() - 80, y, 80, compact ? height : PAD + ICON); }

    /** An icon's side in real pixels. At the GUI's own size it outweighs the name beside it, so each of its pixels has 2, 2, 3, 4 and 4 real ones for GUI pixels of 2 to 6. */
    static int icon() { return 24 * Math.max(2, (int) Math.floor(Paint.cell() * 0.8f)); }

    static float nameRoom(boolean switchable) { return Room.card() - NAME - PAD - (switchable ? 56 + 8 : 0); }

    static float lineRoom() { return Room.card() - 2 * PAD; }

    /** inside is whether the pointer is on the card, live is false for the one being dragged. */
    void draw(float x, float y, float height, boolean compact, boolean live, boolean inside) {
        // The card grows a little under the pointer, nothing else.
        float s = Paint.s, grow = 2 * Surface.hover(key, inside), left = Paint.loose(x - grow), top = Paint.y(y - grow), wide = (Room.card() + 2 * grow) * s, tall = (height + 2 * grow) * s;
        Paint.begin();
        if (!live) Paint.softShadow(left, top + 9 * s, wide, tall, 24 * s, 0x88070612);
        Paint.rect(left, top + tall, wide, 4 * s, 0xFF19191D);
        Paint.gradient(left, top, wide, tall, 0xFF3C3C41, 0xFF313136);
        Paint.end();
        float middle = compact ? y + height / 2 : y + PAD + ICON / 2, room = nameRoom(switchable);
        Sprites.draw(Sprites.has(icon) ? icon : "missing", Paint.x(x + PAD + ICON / 2) - icon() / 2f, Paint.y(middle) - icon() / 2f, icon(), true);
        float free = ours ? room - DOT - 8 : room;
        String shown = Page.fit(Page.wide(name, Type.ROW) > free && !about.brief.isEmpty() ? about.brief : name, Type.ROW, free);
        Page.name(shown, x + NAME, Page.top(middle, Type.ROW), Type.ROW, Surface.TEXT);
        if (ours) {
            Paint.begin();
            Paint.rect(Paint.x(x + NAME + Page.width(shown, Type.ROW) + 8), Paint.y(middle - DOT / 2), DOT * s, DOT * s, 0xFF000000 | Theme.accent().top);
            Paint.end();
        }
        float behind = Page.width(shown, Type.ROW) + (ours ? DOT + 8 : 0) + 12;
        boolean beside = !also.isEmpty() && shown.equals(name) && behind + Page.width(also, Type.NOTE) <= room;
        if (beside) Page.line(also, x + NAME + behind, middle, Type.NOTE, Surface.OFF);
        if (inside && !shown.equals(name)) Page.whole(name);
        else if (inside && ours) Page.tip(ONLY);
        boolean overSwitch = inside && switchable && overSwitch(x, y, height, compact);
        if (switchable) Surface.toggle(Paint.x(x + Room.card() - PAD - 56), Paint.y(middle - 12), on, Surface.flip(toggle, on), overSwitch ? 1 : 0);
        if (compact) return;
        String words = !state.isEmpty() ? state : also.isEmpty() || beside ? about.line : also, line = Page.fit(words, Type.NOTE, lineRoom());
        if (inside && !line.equals(words)) Page.tip(words);
        Page.text(line, x + PAD, y + PAD + ICON + 12, Type.NOTE, state.isEmpty() ? Surface.QUIET : warns ? 0xFFFFB45E : Surface.OFF);
    }
}
