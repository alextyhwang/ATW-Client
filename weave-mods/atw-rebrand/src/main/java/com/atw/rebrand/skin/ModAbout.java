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
 * What a mod does, in plain words: one line for its card and a few sentences beside its settings. The words are in
 * res/mod-texts.json, which the launcher reads too.
 */
final class ModAbout {
    /** One paragraph, with a word in front of it unless it is the first. */
    record Part(String head, String text) {}

    /** The order on the page. "more" goes on where "see" ends. */
    private static final String[][] HEADS = {{"see", ""}, {"keys", "Keys"}, {"cost", "FPS"}, {"not", "Note"}};
    private static final JsonObject WORDS = read();
    private static final Map<String, List<String>> WRAPPED = new HashMap<>();

    private static float sizedFor, nameSize;

    final String name, line;
    /** False for words from a mod's own file, which can be of any length. */
    final boolean ours;
    final List<Part> parts = new ArrayList<>();
    /** Pictures by a word in an option's name; the empty word is the mod's own. */
    private final Map<String, String> pictures = new java.util.LinkedHashMap<>();
    /** What options do that do not say so themselves, by their name. */
    private final Map<String, String> options = new HashMap<>();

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
        about.pictures.put("", id);
        for (JsonObject from : List.of(mod, here)) {
            if (from.has("pictures")) from.getAsJsonObject("pictures").entrySet().forEach(each -> about.pictures.put(each.getKey(), each.getValue().getAsString()));
            if (from.has("options")) from.getAsJsonObject("options").entrySet().forEach(each -> about.options.put(each.getKey(), each.getValue().getAsString()));
        }
        return about;
    }

    /** One word of the file about a mod, or an empty one. */
    static String said(String group, String id, String key) {
        JsonObject all = WORDS.getAsJsonObject(group), mod = all == null ? null : all.getAsJsonObject(id);
        return mod == null ? "" : word(mod, key);
    }

    /** For a mod we have no words for: what it says about itself. */
    static ModAbout of(String name, String text) {
        String words = text == null ? "" : text.replaceAll("\u00a7.", "").replaceAll("\\s+", " ").trim();
        int end = words.indexOf(". ");
        ModAbout about = new ModAbout(name, words.isEmpty() ? "No description" : end < 0 ? words : words.substring(0, end + 1), false);
        about.add("", words.isEmpty() ? "No description" : words);
        return about;
    }

    ModAbout add(String head, String text) {
        if (text != null && !text.isEmpty()) parts.add(new Part(head, text));
        return this;
    }

    /** The picture for an option, or the mod's own. */
    String picture(String option) {
        String name = option.toLowerCase(java.util.Locale.ROOT), found = pictures.getOrDefault("", "");
        for (Map.Entry<String, String> each : pictures.entrySet()) if (!each.getKey().isEmpty() && name.contains(each.getKey())) found = each.getValue();
        return found;
    }

    /** What an option does: its own words, or ours. */
    String option(String option, String words) { return words == null || words.isEmpty() ? options.getOrDefault(option, "") : words; }

    private static String word(JsonObject from, String key) { return from.has(key) ? from.get(key).getAsString() : ""; }

    /** One size for the names of all cards: the larger one where nearly every name has room for it. In between, letters that only grow by whole pixels are too wide. */
    static float nameSize() {
        if (sizedFor == Paint.s) return nameSize;
        sizedFor = Paint.s;
        int all = 0, cut = 0;
        for (java.util.Map.Entry<String, com.google.gson.JsonElement> group : WORDS.entrySet())
            for (java.util.Map.Entry<String, com.google.gson.JsonElement> mod : group.getValue().getAsJsonObject().entrySet()) {
                all++;
                if (Page.width(word(mod.getValue().getAsJsonObject(), "name"), Type.ROW) > ModCard.nameRoom(true)) cut++;
            }
        return nameSize = cut * 25 <= all ? Type.ROW : Type.NOTE;
    }

    /** Measuring letters is slow, and the same words are asked for in every frame. */
    static List<String> wrap(String text, float size, float room) {
        if (WRAPPED.size() > 600) WRAPPED.clear();
        return WRAPPED.computeIfAbsent(Paint.s + "|" + size + "|" + room + "|" + text, key -> Page.wrap(text, size, room));
    }

    // ---- The page: ModSide has the words, this the bar above ----

    /**
     * The bar of a mod's page has the columns of the page below it: back, icon and name above {@link ModSide}; from SEARCH on the
     * search field, a state such as "Locked by server", the actions and the switch above the settings. Everything has its middle on
     * {@link ModsWindow#MIDDLE}. end is where the controls on the right begin.
     */
    static void bar(String icon, String name, String state, float end, Page.Action back) {
        Page.rect(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.BAR, 0xFF1B1B1E);
        float left = ModsWindow.LEFT + ModsWindow.INSET, middle = ModsWindow.MIDDLE;
        // The arrow is narrower than its square; its tip is above the words of the page.
        Page.icon(Icon.LEFT, left - 15, middle - 21, 42, 20, "All mods", back);
        Sprites.draw(Sprites.has(icon) ? icon : "missing", Paint.x(left + 34), Paint.y(middle - 16), 32 * Paint.s, true);
        Page.line(Page.fit(name, Type.ROW, SEARCH - left - 78 - 16), left + 78, middle, Type.ROW, Surface.TEXT);
        if (!state.isEmpty()) Page.line(state, end - 16 - Page.width(state, 17), middle, 17, 0xFFFFB45E);
    }

    /** Where the search field begins, above the names of the settings, and how wide its text can be. */
    static final float SEARCH = ModSide.START + ModsWindow.INSET, ROOM = 240;

    /** The mod's own switch at the right end of the bar, where the switches of its settings are too. */
    static void toggle(boolean on, Object key, Page.Action flip) {
        boolean hovered = Page.area(1161, ModsWindow.TOP, 76, ModsWindow.BAR, flip);
        Surface.toggle(Paint.x(1171), Paint.y(ModsWindow.MIDDLE - 11.5f), on, Surface.flip(key, on), hovered ? 1 : 0);
    }
}
