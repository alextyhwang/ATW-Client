package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What a mod does, in plain words: one line for its card and a few sentences above its settings. The words are in
 * res/mod-texts.json, which the launcher reads too.
 */
final class ModAbout {
    /** One paragraph, with a word in front of it unless it is the first. */
    record Part(String head, String text) {}

    /** The order on the page. "more" goes on where "see" ends. */
    private static final String[][] HEADS = {{"see", ""}, {"keys", "Keys"}, {"cost", "FPS"}, {"not", "Note"}};
    private static final float PAD = 20, HEAD = 78, STEP = 23, BETWEEN = 10;
    private static final JsonObject WORDS = read();
    private static final Map<String, List<String>> WRAPPED = new HashMap<>();

    private static float sizedFor, lineSize;

    final String name, line;
    /** False for words from a mod's own file, which can be of any length. */
    final boolean ours;
    final List<Part> parts = new ArrayList<>();

    private ModAbout(String name, String line, boolean ours) {
        this.name = name;
        this.line = line;
        this.ours = ours;
    }

    private static JsonObject read() {
        try (InputStream in = ModAbout.class.getResourceAsStream("/atw-rebrand/mod-texts.json")) {
            if (in != null) return new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (java.io.IOException | RuntimeException unreadable) { ATWRebrand.log("What the mods do is unknown: " + unreadable); }
        return new JsonObject();
    }

    /** group is atw, fabric or lunar; client is "1.8.9" or "newer", where our own mods differ. Null when we have no words for it. */
    static ModAbout find(String group, String id, String client) {
        JsonObject all = WORDS.getAsJsonObject(group), mod = all == null ? null : all.getAsJsonObject(id);
        if (mod == null) return null;
        JsonObject here = mod.has(client) ? mod.getAsJsonObject(client) : new JsonObject();
        ModAbout about = new ModAbout(word(mod, "name"), word(mod, "line"), true);
        for (String[] head : HEADS) {
            String text = here.has(head[0]) ? word(here, head[0]) : word(mod, head[0]);
            if (head[0].equals("see") && here.has("more")) text += " " + word(here, "more");
            about.add(head[1], text);
        }
        return about;
    }

    /** For a mod we have no words for: what it says about itself. */
    static ModAbout of(String name, String text) {
        String words = text == null ? "" : text.replaceAll("\u00a7.", "").replaceAll("\\s+", " ").trim();
        int end = words.indexOf(". ");
        ModAbout about = new ModAbout(name, words.isEmpty() ? "No description" : end < 0 ? words : words.substring(0, end + 1), false);
        about.add("", words.isEmpty() ? "Its author wrote no description." : words);
        return about;
    }

    ModAbout add(String head, String text) {
        if (text != null && !text.isEmpty()) parts.add(new Part(head, text));
        return this;
    }

    private static String word(JsonObject from, String key) { return from.has(key) ? from.get(key).getAsString() : ""; }

    /** One size for the lines of all cards: the largest in which every line of ours fits, because in small windows letters are wider for their size. */
    static float lineSize() {
        if (sizedFor == Paint.s) return lineSize;
        sizedFor = Paint.s;
        for (float size : new float[] {17, 14, 11}) {
            lineSize = size;
            boolean fits = true;
            for (java.util.Map.Entry<String, com.google.gson.JsonElement> group : WORDS.entrySet())
                for (java.util.Map.Entry<String, com.google.gson.JsonElement> mod : group.getValue().getAsJsonObject().entrySet())
                    fits &= Page.width(word(mod.getValue().getAsJsonObject(), "line"), size) <= ModCard.LINE;
            if (fits) break;
        }
        return lineSize;
    }

    /** Measuring letters is slow, and the same words are asked for in every frame. */
    static List<String> wrap(String text, float size, float room) {
        if (WRAPPED.size() > 600) WRAPPED.clear();
        return WRAPPED.computeIfAbsent(Paint.s + "|" + size + "|" + room + "|" + text, key -> Page.wrap(text, size, room));
    }

    // ---- The page ----

    private float room(Part part) { return ModsWindow.WIDTH - 2 * PAD - (part.head.isEmpty() ? 0 : HEAD); }

    /** The words above the settings, in design pixels. */
    float height() {
        float height = 2 * PAD - BETWEEN - 6;
        for (Part part : parts) height += STEP * wrap(part.text, 17, room(part)).size() + BETWEEN;
        return height;
    }

    void draw(float y) {
        Page.rect(ModsWindow.LEFT, y, ModsWindow.WIDTH, height(), 0xFF2B2B2E);
        float at = y + PAD;
        for (Part part : parts) {
            float left = ModsWindow.LEFT + PAD + (part.head.isEmpty() ? 0 : HEAD);
            if (!part.head.isEmpty()) Page.text(part.head, ModsWindow.LEFT + PAD, at, 17, Surface.QUIET);
            for (String words : wrap(part.text, 17, room(part))) {
                Page.text(words, left, at, 17, Surface.TEXT);
                at += STEP;
            }
            at += BETWEEN;
        }
    }

    /** The bar of a mod's page: back, icon, name and line in one row. right is where the line has to end. state takes the place of the line. */
    static void bar(String icon, String name, String line, String state, float right, Page.Action back) {
        Page.rect(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.BAR, 0xFF1B1B1E);
        float middle = ModsWindow.TOP + ModsWindow.BAR / 2, left = 288;
        Page.icon(Icon.LEFT, 196, middle - 21, 42, 20, "All mods", back);
        Sprites.draw(Sprites.has(icon) ? icon : "missing", Paint.x(243), Paint.y(middle - 16), 32 * Paint.s, true);
        String title = Page.fit(name, 21, right - left);
        Page.text(title, left, middle - 11.5f, 21, Surface.TEXT);
        left += Page.wide(title, 21) + 16;
        String below = state.isEmpty() ? line : state;
        if (!below.isEmpty() && right - left > 60) Page.text(Page.fit(below, 17, right - left), left, middle - 8.5f, 17, Surface.QUIET);
    }

    /** The mod's own switch at the right end of the bar, where the switches of its settings are too. */
    static void toggle(boolean on, Object key, Page.Action flip) {
        boolean hovered = Page.area(1161, ModsWindow.TOP, 76, ModsWindow.BAR, flip);
        Surface.toggle(Paint.x(1171), Paint.y(ModsWindow.TOP + 12.5f), on, Surface.hover(key, on), hovered ? 1 : 0);
    }
}
