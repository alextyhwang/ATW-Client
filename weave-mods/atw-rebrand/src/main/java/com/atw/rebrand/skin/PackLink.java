package com.atw.rebrand.skin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;

/**
 * The launcher's pack finder, asked by {@link PacksPage}: "atw-launch --packs" finds the packs on this
 * computer, sorts and words them and puts chosen ones into the game's folder (src/core/packs/packservice.h).
 */
final class PackLink extends LauncherLink {
    /** Part of a name in one color; -1 is the row's own. */
    record Span(String text, int color) {}

    /** One line of the list. Only packs have more than a text. */
    static final class Row {
        /** what: what the pack is for, in a word or two. */
        final String kind, text, version, what, note, about, key, installed, icon, id, path, warning;
        /** Its file, without the codes for colors, which are letters here, and the rows of spaces that sort it first. */
        final String file;
        final List<Span> name = new ArrayList<>();
        final boolean warn, usable, active, first, last;
        /** Stable while the row is on the page, for the fades of its buttons. */
        final Object use = new Object(), up = new Object(), down = new Object(), remove = new Object(), sideUp = new Object(), sideDown = new Object();

        Row(JsonObject from) {
            kind = string(from, "kind"); text = string(from, "text"); version = string(from, "version"); what = string(from, "what"); note = string(from, "note");
            about = string(from, "description").replace('\n', ' '); key = string(from, "key");
            installed = string(from, "installed"); icon = string(from, "icon");
            id = string(from, "id"); path = string(from, "path"); warning = string(from, "warning");
            file = path.substring(path.lastIndexOf('/') + 1).replaceAll("\u00a7.", "").replaceAll(" +", " ").trim();
            warn = is(from, "warn"); usable = is(from, "usable"); active = is(from, "active"); first = is(from, "first"); last = is(from, "last");
            if (from.has("name")) for (JsonElement each : from.getAsJsonArray("name")) {
                JsonObject span = each.getAsJsonObject();
                name.add(new Span(string(span, "text"), span.get("color").getAsInt()));
            }
        }

        boolean pack() { return kind.equals("pack"); }

        String plain() {
            StringBuilder out = new StringBuilder();
            for (Span span : name) out.append(span.text);
            return out.toString();
        }
    }

    record State(List<Row> rows, List<String> packs, List<String> incompatible, String hint, String status, boolean busy, boolean looking) {}

    private final Map<String, BufferedImage> icons = new ConcurrentHashMap<>();
    private volatile State state;
    /** The pack that is open: the file asked about last, and the answer. */
    private volatile String lookedAt = "";
    private volatile PackLooks.Look look;
    private volatile String sized = "", size = "";

    PackLink() { super("--packs", "packs"); }

    State state() { return state; }

    BufferedImage icon(String id) { return icons.get(id); }

    /** Starts the finder if needed and looks through the folders. packs is the list the game uses, the last one on top. */
    void open(File gameFolder, List<String> packs, List<String> incompatible) {
        JsonObject order = order("open");
        order.addProperty("game", gameFolder.getAbsolutePath());
        order.add("packs", list(packs));
        order.add("incompatible", list(incompatible));
        begin(order);
    }

    void find(String text) { JsonObject order = order("find"); order.addProperty("text", text); send(order); }

    void use(Row row) { JsonObject order = order("use"); order.addProperty("key", row.key); send(order); }

    /** The system's file window, and what is chosen there is in use. */
    void add() { send(order("add")); }

    void remove(Row row) { JsonObject order = order("remove"); order.addProperty("name", row.installed); send(order); }

    void move(Row row, int up) {
        JsonObject order = order("move");
        order.addProperty("name", row.installed);
        order.addProperty("up", up);
        send(order);
    }

    void look(String path) { lookedAt = path; JsonObject order = order("look"); order.addProperty("path", path); send(order); }

    /** What the pack asked for last looks like, or null while it is read. */
    PackLooks.Look look() { return look; }

    /** How large the pack at this path is, or nothing while it is counted. */
    String size(String path) { return sized.equals(path) ? size : ""; }

    private static JsonArray list(List<String> names) {
        JsonArray out = new JsonArray();
        for (String name : names) out.add(new JsonPrimitive(name));
        return out;
    }

    @Override void take(JsonObject message) throws IOException {
        if (string(message, "is").equals("icon")) {
            BufferedImage picture = picture(string(message, "png"));
            if (picture != null) icons.put(string(message, "icon"), picture);
            return;
        }
        if (string(message, "is").equals("look")) {
            // A small pack can overtake a large one that was asked about before it.
            if (string(message, "path").equals(lookedAt)) look = new PackLooks.Look(string(message, "path"), picture(string(message, "png")), pictures(message, "items"), pictures(message, "blocks"), picture(string(message, "wide")));
            return;
        }
        if (string(message, "is").equals("size")) {
            if (!string(message, "path").equals(lookedAt)) return;
            size = string(message, "text");
            sized = string(message, "path");
            return;
        }
        List<Row> rows = new ArrayList<>();
        for (JsonElement each : message.getAsJsonArray("rows")) rows.add(new Row(each.getAsJsonObject()));
        state = new State(rows, strings(message, "packs"), strings(message, "incompatible"), string(message, "hint"), string(message, "status"), is(message, "busy"), is(message, "looking"));
    }

    private static BufferedImage picture(String png) throws IOException { return png.isEmpty() ? null : ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(png))); }

    private static List<BufferedImage> pictures(JsonObject from, String name) throws IOException {
        List<BufferedImage> out = new ArrayList<>();
        for (String png : strings(from, name)) {
            BufferedImage picture = picture(png);
            if (picture != null) out.add(picture);
        }
        return List.copyOf(out);
    }

    private static List<String> strings(JsonObject from, String name) {
        List<String> out = new ArrayList<>();
        for (JsonElement each : from.getAsJsonArray(name)) out.add(each.getAsString());
        return List.copyOf(out);
    }
}
