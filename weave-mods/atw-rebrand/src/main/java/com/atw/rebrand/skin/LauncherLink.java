package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A page's engine in the launcher: "atw-launch OPTION" answers over its standard input and output, one JSON object per
 * line. It runs while the page is in use. Nothing here waits on the game's thread.
 */
abstract class LauncherLink {
    private static final long UNUSED_NANOS = 20_000_000_000L;

    private final String option, name;
    private final ExecutorService writer;
    private volatile Process process;
    private volatile boolean failed;
    private volatile long used;

    LauncherLink(String option, String name) {
        this.option = option;
        this.name = name;
        writer = Executors.newSingleThreadExecutor(job -> thread(job, "ATW " + name));
    }

    /** One answer, on a thread of its own. */
    abstract void take(JsonObject message) throws IOException;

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

    boolean failed() { return failed; }

    boolean running() { return process != null; }

    /** Call while the page is on screen; without it the program ends after a while. */
    void inUse() { used = System.nanoTime(); }

    static JsonObject order(String what) { JsonObject order = new JsonObject(); order.addProperty("do", what); return order; }

    /** Starts the program if needed. */
    void begin(JsonObject order) {
        inUse();
        failed = false;
        writer.execute(() -> { if (process == null) start(); write(order); });
    }

    void send(JsonObject order) { writer.execute(() -> write(order)); }

    // ---- On the writer's thread ----

    private void start() {
        try {
            Path program = program();
            if (!Files.isRegularFile(program)) throw new IOException("atw-launch is missing");
            Process started = new ProcessBuilder(program.toString(), option).directory(new File(System.getProperty("user.home")))
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            process = started;
            thread(() -> read(started), "ATW " + name + " list").start();
            thread(() -> watch(started), "ATW " + name + " timer").start();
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
        ATWRebrand.log("The list of " + name + " is unavailable: " + error.getMessage());
        failed = true;
        end(process);
    }

    private void end(Process which) {
        if (which == null) return;
        // It ends itself when its input closes, after finishing what it is doing.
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
            ATWRebrand.log("The list of " + name + " was not understood: " + unreadable);
            failed = true;
        }
        if (process == from) { failed = true; writer.execute(() -> end(from)); }
    }

    void take(String line) throws IOException { take(new JsonParser().parse(line).getAsJsonObject()); }

    private void watch(Process which) {
        while (process == which) {
            try { Thread.sleep(2_000); } catch (InterruptedException stopped) { return; }
            if (System.nanoTime() - used > UNUSED_NANOS) writer.execute(() -> end(which));
        }
    }

    static String string(JsonObject from, String name) { return from.has(name) ? from.get(name).getAsString() : ""; }

    static boolean is(JsonObject from, String name) { return from.has(name) && from.get(name).getAsBoolean(); }
}
