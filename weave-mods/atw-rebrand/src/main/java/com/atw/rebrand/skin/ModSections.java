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
    static final String ATW = "ATW", YOURS = "Yours", OTHER = "HUD";
    /** The parts in their order. res/mod-tabs.json says which of Lunar's mods is where. */
    static final List<String> NAMES = List.of(ATW, YOURS, "HUD", "Combat", "Players", "World");
    /** A heading and the gap below it. */
    static final float HEADING = 38;
    /** A name counts as soon as its heading is this close to the top, and the last ones have this much of the way at least. */
    private static final float NEAR = 40, LEAST = 60;
    private static final int GONE = 0xFF65666E;
    private static final Map<String, String> PLACES = read();

    /** top is where the heading is, or the cards where there is none. */
    record Part<T>(String name, List<T> cards, float top) {}

    private static final String[] WHICH = {"All", "Enabled"};
    /** The switch is this wide, and the words of the search begin here. */
    private static final float SWITCH = 192, SEARCH = ModsWindow.LEFT + ModsWindow.INSET + 34;
    static final String HINT = "Search mods...";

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
            for (Part<T> part : parts) if (part.name.equals(wanted)) { scroll.to(part.top, content, ModsWindow.VIEW); pinned = wanted; }
            wanted = null;
        }
        scroll.measure(content, ModsWindow.VIEW);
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

    private static int rows(List<?> cards) { return (cards.size() + 2) / 3; }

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
        return parts.get(at(tops, scroll.at(), Math.max(0, content - ModsWindow.VIEW))).name;
    }

    /** Where the bar's right end begins with letters of this size. */
    private static float left(List<String> names, float right, float type) {
        float x = right - SWITCH - 10;
        for (String name : names) x -= Page.width(name, type) + 28 + 6;
        return x;
    }

    /** Letters come in few sizes, and in some windows the next one is much wider. The search keeps its room, so the names get the largest that leaves it. */
    private static float type(List<String> names, float right) {
        float needed = SEARCH + Page.width(HINT, 21) + 14;
        for (float type : new float[] {20, 17, 14}) if (left(names, right, type) >= needed) return type;
        return 11;
    }

    /** How wide the text in the search field can be beside these names. */
    static float room(List<String> names, float right) { return Math.min(270, left(names, right, type(names, right)) - SEARCH - 12); }

    /**
     * The right end of the bar: which mods, and the parts, laid out from their right end. names are the parts this game has, clear empties
     * the search and click is the sound of one.
     */
    void bar(List<String> names, float right, Scroll scroll, Runnable clear, Runnable click) {
        String now = current(scroll);
        float type = type(names, right);
        float[] left = new float[names.size()], wide = new float[names.size()];
        float x = right;
        for (int i = names.size() - 1; i >= 0; i--) {
            wide[i] = Page.width(names.get(i), type) + 28;
            left[i] = x -= wide[i];
            x -= 6;
        }
        if (now != null) {
            // From name to name without a jump.
            float at = Surface.slide(mark, names.indexOf(now));
            int from = Math.min(names.size() - 1, (int) at), to = Math.min(names.size() - 1, from + 1);
            float share = at - from, start = left[from] + (left[to] - left[from]) * share, width = wide[from] + (wide[to] - wide[from]) * share;
            Page.rect(start, ModsWindow.TOP + 10, width, 34, 0xFF131316);
            Page.rect(start, ModsWindow.TOP + 7, width, 34, 0xFF404046);
        }
        for (int i = 0; i < names.size(); i++) {
            String name = names.get(i);
            boolean there = !headed || parts.stream().anyMatch(part -> part.name.equals(name));
            boolean over = there && Page.area(left[i], ModsWindow.TOP, wide[i], ModsWindow.BAR, button -> { click.run(); clear.run(); go(name); });
            Page.line(name, left[i] + 14, ModsWindow.MIDDLE, type, !there ? GONE : over || name.equals(now) ? Surface.LIT : Surface.QUIET);
        }
        Page.segments(WHICH, enabled ? 1 : 0, left(names, right, type), ModsWindow.TOP + 7, SWITCH, 36, 18, true, which, chosen -> { click.run(); enabled = chosen == 1; follow(); scroll.reset(); });
    }
}
