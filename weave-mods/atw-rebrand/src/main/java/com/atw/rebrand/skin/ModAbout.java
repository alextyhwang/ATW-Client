package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.google.gson.JsonArray;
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

/**
 * What a mod does, in plain words: one line for its card, and the long version with pictures above its settings. The words are in
 * res/mod-texts.json, which the launcher reads too. The pictures are files beside the package (-Datw.mods); without them
 * the words take their place.
 */
final class ModAbout {
    /** One paragraph below a small heading. */
    record Part(String head, String text) {}

    /** A picture and the words below it. */
    record Shot(String file, String words) {}

    /** The order on the page. "more" goes on where "see" ends. */
    private static final String[][] HEADS = {{"see", "What it does"}, {"use", "When it helps"}, {"keys", "Keys and commands"}, {"cost", "FPS"}, {"not", "What it does not do"}, {"where", "Versions"}};
    private static final float LEFT = 213, ICON = 96, PICTURE = 400, HIGH = 225, EDGE = 14, STEP = 23;
    private static final JsonObject WORDS = read();
    private static final Map<String, List<String>> WRAPPED = new HashMap<>();

    final String name, line;
    /** False for words from a mod's own file, which can be of any length. */
    final boolean ours;
    final List<Part> parts = new ArrayList<>();
    private final List<Shot> shots = new ArrayList<>();
    private int chosen;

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
        JsonElement pictures = here.has("pictures") ? here.get("pictures") : mod.get("pictures");
        if (pictures != null) for (JsonElement each : pictures.getAsJsonArray()) {
            JsonArray pair = each.getAsJsonArray();
            about.shots.add(new Shot("mods/" + pair.get(0).getAsString(), pair.get(1).getAsString()));
        }
        else about.shots.add(new Shot("mods/" + id, ""));
        return about;
    }

    /** For a mod we have no words for: what it says about itself. */
    static ModAbout of(String name, String text) {
        String words = text == null ? "" : text.replaceAll("\u00a7.", "").replaceAll("\\s+", " ").trim();
        int end = words.indexOf(". ");
        ModAbout about = new ModAbout(name, words.isEmpty() ? "No description" : end < 0 ? words : words.substring(0, end + 1), false);
        about.add("What it does", words.isEmpty() ? "Its author wrote no description." : words);
        return about;
    }

    ModAbout add(String head, String text) {
        if (text != null && !text.isEmpty()) parts.add(new Part(head, text));
        return this;
    }

    private static String word(JsonObject from, String key) { return from.has(key) ? from.get(key).getAsString() : ""; }

    // ---- The line on a card ----

    /**
     * The line in at most this many rows, never cut inside a word. Our own lines get smaller letters where a window's size asks for it;
     * others end with dots. The size used comes back as the first entry of size.
     */
    List<String> rows(float room, int most, float[] size) {
        for (float each : ours ? new float[] {17, 14, 11} : new float[] {17}) {
            size[0] = each;
            List<String> rows = wrap(line, each, room);
            if (rows.size() <= most) return rows;
        }
        List<String> rows = new ArrayList<>(wrap(line, size[0], room).subList(0, most));
        String last = rows.get(most - 1);
        while (last.contains(" ") && Page.wide(last + "...", size[0]) > room) last = last.substring(0, last.lastIndexOf(' '));
        rows.set(most - 1, last + "...");
        return rows;
    }

    /** Measuring letters is slow, and the same words are asked for in every frame. */
    static List<String> wrap(String text, float size, float room) {
        if (WRAPPED.size() > 600) WRAPPED.clear();
        return WRAPPED.computeIfAbsent(Paint.s + "|" + size + "|" + room + "|" + text, key -> Page.wrap(text, size, room));
    }

    // ---- The long version ----

    private List<Shot> there() {
        List<Shot> there = new ArrayList<>();
        for (Shot shot : shots) if (ShaderPictures.has(shot.file)) there.add(shot);
        return there;
    }

    private static float beside(List<Shot> there) { return there.isEmpty() ? 1014 : 1014 - PICTURE - 24; }

    /** The part of the page above the settings, in design pixels. */
    float height() {
        List<Shot> there = there();
        float room = beside(there), words = EDGE + ICON + 18, pictures = 0;
        for (Part part : parts) words += 21 + STEP * wrap(part.text, 17, room).size() + 11;
        if (!there.isEmpty()) pictures = EDGE + HIGH + (there.size() > 1 ? 10 + thumb(there.size()) * 9 / 16 : 0) + (there.get(0).words.isEmpty() ? 0 : 30) + EDGE;
        return Math.max(words + 3, pictures);
    }

    private static float thumb(int count) { return (PICTURE - 10 * (count - 1)) / count; }

    /** state is a short word on how it is here, such as "Not on this version", or empty. */
    void draw(String icon, String state, float y) {
        List<Shot> there = there();
        float room = beside(there), s = Paint.s;
        Page.rect(ModsWindow.LEFT, y, ModsWindow.WIDTH, height(), 0xFF2B2B2E);
        Sprites.draw(Sprites.has(icon) ? icon : "missing", Paint.x(LEFT), Paint.y(y + EDGE), ICON * s, true);
        List<String> title = wrap(line, 24, room - ICON - 24);
        float line = 29 * Math.min(3, title.size()) + (state.isEmpty() ? 0 : 24), at = y + EDGE + (ICON - line) / 2 + 4;
        for (int i = 0; i < Math.min(3, title.size()); i++, at += 29) Page.text(title.get(i), LEFT + ICON + 24, at, 24, Surface.TEXT);
        if (!state.isEmpty()) Page.text(state, LEFT + ICON + 24, at + 2, 17, Surface.QUIET);
        at = y + EDGE + ICON + 18;
        for (Part part : parts) {
            Page.text(part.head, LEFT, at, 17, 0xFF000000 | Paint.mix(Theme.accent().top, 0xFFFFFF, 0.35f) & 0xFFFFFF);
            at += 21;
            for (String words : wrap(part.text, 17, room)) {
                Page.text(words, LEFT, at, 17, Surface.TEXT);
                at += STEP;
            }
            at += 11;
        }
        if (!there.isEmpty()) pictures(there, 1227 - PICTURE, y + EDGE);
    }

    private void pictures(List<Shot> there, float x, float y) {
        chosen = Math.min(chosen, there.size() - 1);
        picture(there.get(chosen).file, x, y, PICTURE, HIGH);
        y += HIGH + 10;
        if (there.size() > 1) {
            float wide = thumb(there.size()), high = wide * 9 / 16;
            for (int i = 0; i < there.size(); i++) {
                int index = i;
                float left = x + (wide + 10) * i;
                boolean over = Page.area(left, y, wide, high, button -> chosen = index);
                if (i == chosen) Page.rect(left - 3, y - 3, wide + 6, high + 6, 0xFF000000 | Theme.accent().middle);
                picture(there.get(i).file, left, y, wide, high);
                if (i != chosen && !over) Page.rect(left, y, wide, high, 0x55131316);
            }
            y += high + 10;
        }
        Page.text(there.get(chosen).words, x, y + 1, 17, Surface.QUIET);
    }

    private static void picture(String file, float x, float y, float width, float height) {
        int across = Math.round(width * Paint.s), down = Math.round(height * Paint.s), texture = ShaderPictures.texture(file, across, down);
        if (texture == 0) Page.rect(x, y, width, height, 0xFF1B1B1E);
        else Paint.texture(texture, Math.round(Paint.x(x)), Math.round(Paint.y(y)), across, down, 0, 0, 1, 1, 0xFFFFFFFF);
    }

    /** The button in the bar that goes to the settings, or back up to the words. right is where it ends. */
    static void jump(Scroll scroll, float settings, float right) {
        boolean below = scroll.at() > settings / 2;
        Page.small(below ? "About" : "Settings", right - 120, 183, 120, false, "mod.jump", button -> scroll.to(below ? 0 : settings));
    }
}
