package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;

/**
 * The launcher's pack finder, asked by {@link PacksPage}: "atw-launch --packs" finds the packs on this
 * computer, sorts and words them and puts chosen ones into the game's folder (src/core/packs/packservice.h).
 * It runs while the page is in use. Nothing here waits on the game's thread.
 */
final class PackLink {
    /** Part of a name in one color; -1 is the row's own. */
    record Span(String text, int color, boolean bold) {}

    /** One line of the list. Only packs have more than a text. */
    static final class Row {
        final String kind, text, version, note, about, tip, key, installed, icon;
        final List<Span> name = new ArrayList<>();
        final boolean warn, usable, active, first, last;
        /** Stable while the row is on the page, for the fades of its buttons. */
        final Object use = new Object(), up = new Object(), down = new Object(), remove = new Object();

        Row(JsonObject from) {
            kind = string(from, "kind"); text = string(from, "text"); version = string(from, "version"); note = string(from, "note");
            about = string(from, "description").replace('\n', ' '); tip = string(from, "tip"); key = string(from, "key");
            installed = string(from, "installed"); icon = string(from, "icon");
            warn = is(from, "warn"); usable = is(from, "usable"); active = is(from, "active"); first = is(from, "first"); last = is(from, "last");
            if (from.has("name")) for (JsonElement each : from.getAsJsonArray("name")) {
                JsonObject span = each.getAsJsonObject();
                name.add(new Span(string(span, "text"), span.get("color").getAsInt(), is(span, "bold")));
            }
        }

        boolean pack() { return kind.equals("pack"); }

        String plain() {
            StringBuilder out = new StringBuilder();
            for (Span span : name) out.append(span.text);
            return out.toString();
        }
    }

    record State(List<Row> rows, List<String> packs, List<String> incompatible, String hint, String status, boolean busy) {}

    private static final long UNUSED_NANOS = 20_000_000_000L;

    private final Map<String, BufferedImage> icons = new ConcurrentHashMap<>();
    private final ExecutorService writer = Executors.newSingleThreadExecutor(job -> thread(job, "ATW packs"));
    private volatile Process process;
    private volatile State state;
    private volatile boolean failed;
    private volatile long used;

    private static Thread thread(Runnable job, String name) {
        Thread thread = new Thread(job, name);
        thread.setDaemon(true);
        return thread;
    }

    /** user.home is the package's data/home. */
    static Path program() {
        String explicit = System.getProperty("atw.launcher");
        if (explicit != null) return Paths.get(explicit);
        Path root = Paths.get(System.getProperty("user.home"), "..", "..").normalize();
        String os = System.getProperty("os.name", "");
        return root.resolve(os.startsWith("Mac") ? "atw-launch.app/Contents/MacOS/atw-launch" : os.startsWith("Windows") ? "atw-launch.exe" : "atw-launch");
    }

    State state() { return state; }

    boolean failed() { return failed; }

    BufferedImage icon(String id) { return icons.get(id); }

    boolean running() { return process != null; }

    /** Call while the page is on screen; without it the finder ends after a while. */
    void inUse() { used = System.nanoTime(); }

    /** Starts the finder if needed and looks through the folders. packs is the list the game uses, the last one on top. */
    void open(File gameFolder, List<String> packs, List<String> incompatible) {
        inUse();
        failed = false;
        JsonObject order = order("open");
        order.addProperty("game", gameFolder.getAbsolutePath());
        order.add("packs", list(packs));
        order.add("incompatible", list(incompatible));
        writer.execute(() -> { if (process == null) start(); write(order); });
    }

    void find(String text) { JsonObject order = order("find"); order.addProperty("text", text); send(order); }

    void use(Row row) { JsonObject order = order("use"); order.addProperty("key", row.key); send(order); }

    void remove(Row row) { JsonObject order = order("remove"); order.addProperty("name", row.installed); send(order); }

    void move(Row row, int up) {
        JsonObject order = order("move");
        order.addProperty("name", row.installed);
        order.addProperty("up", up);
        send(order);
    }

    private static JsonObject order(String what) { JsonObject order = new JsonObject(); order.addProperty("do", what); return order; }

    private static JsonArray list(List<String> names) {
        JsonArray out = new JsonArray();
        for (String name : names) out.add(new JsonPrimitive(name));
        return out;
    }

    private void send(JsonObject order) { writer.execute(() -> write(order)); }

    // ---- On the writer's thread ----

    private void start() {
        try {
            Path program = program();
            if (!Files.isRegularFile(program)) throw new IOException("atw-launch is missing");
            Process started = new ProcessBuilder(program.toString(), "--packs").directory(new File(System.getProperty("user.home")))
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            process = started;
            thread(() -> read(started), "ATW pack list").start();
            thread(() -> watch(started), "ATW pack timer").start();
        } catch (IOException | RuntimeException error) { fail(error); }
    }

    private void write(JsonObject order) {
        Process to = process;
        if (to == null) return;
        try {
            OutputStream out = to.getOutputStream();
            out.write((order + "\n").getBytes(StandardCharsets.UTF_8));
            out.flush();
        } catch (IOException closed) { fail(closed); }
    }

    private void fail(Exception error) {
        ATWRebrand.log("Pack list unavailable: " + error.getMessage());
        failed = true;
        end(process);
    }

    private void end(Process which) {
        if (which == null) return;
        // It ends itself when its input closes, after finishing a pack it is adding.
        try { which.getOutputStream().close(); } catch (IOException gone) { }
        if (process == which) process = null;
    }

    // ---- On threads of their own ----

    private void read(Process from) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(from.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) take(line);
        } catch (IOException closed) {
            // Handled like any other end.
        } catch (RuntimeException unreadable) {
            ATWRebrand.log("Pack list not understood: " + unreadable);
            failed = true;
        }
        if (process == from) { failed = true; writer.execute(() -> end(from)); }
    }

    void take(String line) throws IOException {
        JsonObject message = new JsonParser().parse(line).getAsJsonObject();
        if (string(message, "is").equals("icon")) {
            BufferedImage picture = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(string(message, "png"))));
            if (picture != null) icons.put(string(message, "icon"), picture);
            return;
        }
        List<Row> rows = new ArrayList<>();
        for (JsonElement each : message.getAsJsonArray("rows")) rows.add(new Row(each.getAsJsonObject()));
        state = new State(rows, strings(message, "packs"), strings(message, "incompatible"), string(message, "hint"), string(message, "status"), is(message, "busy"));
    }

    private void watch(Process which) {
        while (process == which) {
            try { Thread.sleep(2_000); } catch (InterruptedException stopped) { return; }
            if (System.nanoTime() - used > UNUSED_NANOS) writer.execute(() -> end(which));
        }
    }

    private static String string(JsonObject from, String name) { return from.has(name) ? from.get(name).getAsString() : ""; }

    private static boolean is(JsonObject from, String name) { return from.has(name) && from.get(name).getAsBoolean(); }

    private static List<String> strings(JsonObject from, String name) {
        List<String> out = new ArrayList<>();
        for (JsonElement each : from.getAsJsonArray(name)) out.add(each.getAsString());
        return List.copyOf(out);
    }
}
