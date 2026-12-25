package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The Mods page's list in the parts its bar names, one below the other. The bar marks the part at the top of the page, and a click on a
 * name goes to its part. All and Enabled beside them choose which mods are listed. T is the page's card.
 */
final class ModSections<T> {
    static final String PERFORMANCE = "Performance", YOURS = "Yours", OTHER = "HUD";
    /** The parts in their order. res/mod-tabs.json says which of Lunar's mods is where; for the others it is in res/mod-texts.json. */
    static final List<String> NAMES = List.of("HUD", "Combat", "Players", "World", PERFORMANCE, YOURS);
    /** A heading and the gap below it. */
    static final float HEADING = 36;
    /** A name counts as soon as its heading is this close to the top, and the last ones have this much of the way at least. */
    private static final float NEAR = 40, LEAST = 60;
    private static final int GONE = 0xFF65666E;
    private static final Map<String, String> PLACES = read();

    /** top is where the heading is, or the cards where there is none. */
    record Part<T>(String name, List<T> cards, float top) {}

    private static final String[] WHICH = {"All", "Enabled"};
    /** The design's room beside a name and between two. */
    private static final float PAD = 14, GAP = 6;
    /** Between the switch and the names, which are two things: more than between two names. As high as the marked name. */
    private static final float APART = 18, HIGH = 32;
    static final String HINT = "Search...";

    private final Object mark = new Object(), which = new Object();
    private List<Part<T>> parts = List.of();
    private float content;
    private boolean enabled, headed;
    /** The part a click asked for: goes there with the next list, and stays marked until the player scrolls. */
    private String wanted, pinned;

    private static Map<String, String> read() {
        Map<String, String> places = new HashMap<>();
        try (InputStream in = ModSections.class.getResourceAsStream("/atw-rebrand/mod-tabs.json")) {
            if (in != null) for (Map.Entry<String, JsonElement> tab : new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject().entrySet())
                for (JsonElement id : tab.getValue().getAsJsonArray()) places.put(id.getAsString(), tab.getKey());
        } catch (java.io.IOException | RuntimeException unreadable) { ATWRebrand.log("The parts of the Mods page are unknown: " + unreadable); }
        return places;
    }

    /** Where one of Lunar's mods is listed. One that is new in Lunar has to be somewhere too. */
    static String of(String id) { return PLACES.getOrDefault(id, OTHER); }

    static boolean knows(String id) { return PLACES.containsKey(id); }

    /** Where one of ours ("atw") or a Fabric mod ("fabric") is listed. What the game needs or only gets faster by is together; a mod we have no words for is the player's. */
    static String of(String group, String id) {
        String tab = ModAbout.said(group, id, "tab");
        return ModAbout.said(group, id, "group").equals("speed") ? PERFORMANCE : !tab.isEmpty() ? tab : group.equals("fabric") ? YOURS : OTHER;
    }

    void reset() {
        enabled = false;
        wanted = pinned = null;
    }

    /** Only the mods that are on. */
    boolean enabled() { return enabled; }

    /** The player scrolls, so the mark follows the page again. */
    void follow() { pinned = null; }

    /** To this part, with the next frame. */
    void go(String name) { wanted = name; }

    List<Part<T>> parts() { return parts; }

    /** False for the results of a search, which are one list with the best ones first. */
    boolean headed() { return headed; }

    /** step is the height of a row with the gap below it. */
    void lay(List<T> cards, Function<T, String> place, boolean search, float step, Scroll scroll) {
        headed = !search;
        List<Part<T>> laid = new ArrayList<>();
        float y = 0;
        if (search) {
            if (!cards.isEmpty()) laid.add(new Part<>("", cards, 0));
            y = rows(cards) * step;
        } else for (String name : NAMES) {
            List<T> here = new ArrayList<>();
            for (T card : cards) if (place.apply(card).equals(name)) here.add(card);
            if (here.isEmpty()) continue;
            laid.add(new Part<>(name, here, y));
            y += HEADING + rows(here) * step;
        }
        parts = laid;
        // The gap below the last row is not needed, room for its edge is.
        content = y - 6;
        // A search ends at the top of the list, wherever it began.
        if (scroll.dragging() || search) follow();
        if (wanted != null && headed) {
            for (Part<T> part : parts) if (part.name.equals(wanted)) { scroll.to(part.top, content, Room.view); pinned = wanted; }
            wanted = null;
        }
        scroll.measure(content, Room.view);
    }

    /** Puts one card into a slot among those of its part, which keep the places in the list that they had together. All others stay. */
    static <T> void move(List<T> cards, Predicate<T> part, T moved, int slot) {
        List<Integer> places = new ArrayList<>();
        List<T> same = new ArrayList<>();
        for (int i = 0; i < cards.size(); i++) if (part.test(cards.get(i))) {
            places.add(i);
            same.add(cards.get(i));
        }
        if (!same.remove(moved)) return;
        same.add(Math.max(0, Math.min(slot, same.size())), moved);
        for (int i = 0; i < same.size(); i++) cards.set(places.get(i), same.get(i));
    }

    private static int rows(List<?> cards) { return (cards.size() + Room.columns() - 1) / Room.columns(); }

    /** The part to mark for a page scrolled this far. The last ones may never reach the top, so they share the end of the way. */
    static int at(float[] tops, float scrolled, float limit) {
        int now = 0, count = tops.length;
        if (limit <= 0) return now;
        float least = Math.min(LEAST, limit / count);
        for (int i = 1; i < count; i++) if (scrolled >= Math.min(tops[i] - NEAR, limit - least * (count - i))) now = i;
        return now;
    }

    /** The marked part, or null in a search. */
    String current(Scroll scroll) {
        if (!headed || parts.isEmpty()) return null;
        float[] tops = new float[parts.size()];
        for (int i = 0; i < tops.length; i++) {
            tops[i] = parts.get(i).top;
            if (parts.get(i).name.equals(pinned)) return pinned;
        }
        return parts.get(at(tops, scroll.at(), Math.max(0, content - Room.view))).name;
    }

    /** How much of the design's gaps is left between them, and where the switch and the names begin. */
    private record Bar(float pad, float wide, float left, float[] at) {}

    /** Where the words of the search begin. */
    private static float search() { return Room.left + Room.INSET + 34; }

    /** The search keeps its room. In a window where the names would be in its way they come closer together. */
    private static Bar layout(List<String> names, float right) {
        // The switch is as wide as its longer word asks for.
        float wide = 2 * (Page.width("Enabled", Type.BAR) + 20) + 8, room = right - wide - APART - search() - Page.width(HINT, Type.BAR) - 14;
        float words = 0;
        for (String name : names) words += Page.width(name, Type.BAR);
        float loose = Math.max(0.2f, Math.min(1, (room - words) / (names.size() * (2 * PAD + GAP)))), pad = 2 * Math.round(PAD * loose / 2), gap = 2 * (float) Math.floor(GAP * loose / 2);
        float[] at = new float[names.size()];
        float x = right;
        for (int i = at.length - 1; i >= 0; i--) {
            at[i] = x -= Page.width(names.get(i), Type.BAR) + 2 * pad;
            x -= gap;
        }
        // A tiny window has no room for the choice between all and enabled.
        if (x - APART - wide - search() - 12 < Page.width(HINT, Type.BAR)) wide = 0;
        return new Bar(pad, wide, wide == 0 ? x : x - APART - wide, at);
    }

    /** How wide the text in the search field can be beside these names. */
    static float room(List<String> names, float right) { return Math.min(270, layout(names, right).left - search() - 12); }

    /**
     * The right end of the bar: which mods, and the parts, laid out from their right end. names are the parts this game has, clear empties
     * the search and click is the sound of one.
     */
    void bar(List<String> names, float right, Scroll scroll, Runnable clear, Runnable click) {
        String now = current(scroll);
        Bar bar = layout(names, right);
        float pad = bar.pad;
        float[] wide = new float[names.size()];
        for (int i = 0; i < wide.length; i++) wide[i] = Page.width(names.get(i), Type.BAR) + 2 * pad;
        if (now != null) {
            // From name to name without a jump.
            float at = Surface.slide(mark, names.indexOf(now));
            int from = Math.min(names.size() - 1, (int) at), to = Math.min(names.size() - 1, from + 1);
            float share = at - from, start = bar.at[from] + (bar.at[to] - bar.at[from]) * share, width = wide[from] + (wide[to] - wide[from]) * share;
            Paint.begin();
            Paint.rect(Paint.loose(start), Paint.y(Room.top + 10), width * Paint.s, 32 * Paint.s, 0xFF131316);
            Paint.rect(Paint.loose(start), Paint.y(Room.top + 8), width * Paint.s, 32 * Paint.s, 0xFF404046);
            Paint.end();
        }
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            boolean there = !headed || parts.stream().anyMatch(part -> part.name.equals(name));
            boolean over = there && Page.area(bar.at[i], Room.top, wide[i], Room.BAR, button -> { click.run(); clear.run(); go(name); });
            Page.line(name, bar.at[i] + pad, Room.middle, Type.BAR, !there ? GONE : over || name.equals(now) ? Surface.LIT : Surface.QUIET);
        }
        if (bar.wide == 0) enabled = false;
        else Page.segments(WHICH, enabled ? 1 : 0, bar.left, Room.top + 8, bar.wide, HIGH, Type.BAR, true, which, chosen -> { click.run(); enabled = chosen == 1; follow(); scroll.reset(); });
    }
}
