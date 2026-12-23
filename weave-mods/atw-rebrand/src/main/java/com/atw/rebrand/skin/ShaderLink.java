package com.atw.rebrand.skin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import javax.imageio.ImageIO;

/**
 * The Shaders page's engine: "atw-launch --shaders" knows the looks, words them, downloads packs and writes their
 * settings (src/core/shaders/shaderservice.h). What the game has to do itself comes as {@link Task}s.
 */
final class ShaderLink extends LauncherLink {
    /** One line or tile. */
    static final class Row {
        final String kind, key, name, line, note, picture;
        final boolean active;
        final double progress;

        Row(JsonObject from) {
            kind = string(from, "kind"); key = string(from, "key"); name = string(from, "name"); line = string(from, "line"); note = string(from, "note"); picture = string(from, "picture");
            active = is(from, "active");
            progress = from.has("progress") ? from.get("progress").getAsDouble() : -1;
        }

        boolean tile() { return kind.equals("off") || kind.equals("look"); }
    }

    /** A question with one button; no button means there is none. */
    record Offer(String text, String button, int action, int level) {}

    record State(List<Row> rows, String status, boolean levels, int level, String folder, Offer offer) {}

    /** Load a pack (renderer is null), or draw with another renderer from the next start on. */
    record Task(String pack, boolean later, String renderer) {}

    final ConcurrentLinkedQueue<Task> tasks = new ConcurrentLinkedQueue<>();
    private final Map<String, BufferedImage> pictures = new ConcurrentHashMap<>();
    private volatile State state;

    ShaderLink() { super("--shaders", "shaders"); }

    State state() { return state; }

    BufferedImage picture(String file) { return pictures.get(file); }

    void open(ShaderEngine engine) {
        JsonObject order = order("open");
        order.addProperty("version", engine.version());
        order.addProperty("game", engine.gameFolder().getAbsolutePath());
        order.addProperty("renderer", engine.renderer());
        order.addProperty("pack", engine.pack());
        begin(order);
    }

    void use(String key) { JsonObject order = order("use"); order.addProperty("key", key); send(order); }

    void level(int level) { JsonObject order = order("level"); order.addProperty("level", level); send(order); }

    void take(Offer offer) { JsonObject order = order("take"); order.addProperty("action", offer.action); order.addProperty("level", offer.level); send(order); }

    /** Also reaches a page that is not open: it shows why the next time. */
    void failed(ShaderEngine engine, String pack) { open(engine); JsonObject order = order("failed"); order.addProperty("pack", pack); send(order); }

    void fps(int fps) { JsonObject order = order("fps"); order.addProperty("fps", fps); send(order); }

    @Override void take(JsonObject message) throws IOException {
        switch (string(message, "is")) {
            case "load": tasks.add(new Task(string(message, "pack"), is(message, "later"), null)); return;
            case "renderer": tasks.add(new Task(null, true, string(message, "name"))); return;
            case "state": break;
            default: return;
        }
        List<Row> rows = new ArrayList<>();
        for (JsonElement each : message.getAsJsonArray("rows")) {
            Row row = new Row(each.getAsJsonObject());
            rows.add(row);
            // Read here, so that the page never waits for a file.
            if (!row.picture.isEmpty() && !pictures.containsKey(row.picture)) try {
                BufferedImage picture = ImageIO.read(new File(row.picture));
                if (picture != null) pictures.put(row.picture, picture);
            } catch (IOException missing) {
                // The tile shows a color instead.
            }
        }
        JsonObject offer = message.getAsJsonObject("offer");
        state = new State(rows, string(message, "status"), is(message, "levels"), message.get("level").getAsInt(), string(message, "folder"),
                new Offer(string(offer, "text"), string(offer, "button"), offer.get("action").getAsInt(), offer.get("level").getAsInt()));
    }
}
