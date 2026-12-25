package com.atw.modern;

import com.atw.modern.feature.Selftest;
import com.atw.modern.game.Mc;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;

/**
 * One thing of ours that can go wrong without taking the rest along. A part that keeps failing switches itself off, says so
 * once and is tried again at the next start. After three such starts in a row it stays off until the player turns it on.
 */
public enum Part {
    MINIMAP("Minimap"), PATHS("Projectile paths"), ZONE("Optimal zone"), ALERTS("Base alerts"), OUTLINES("Outlines"),
    LEVEL_HEAD("Level Head"), SAFE_WALK("Safe Walk"), TEXTURES("Custom item textures"), MARKS("Client badges");

    private static final int ERRORS = 5, STARTS = 3;
    private static final long WITHIN = 10_000_000_000L, GOOD = 120_000_000_000L;
    private static final Path FILE = Paths.get(System.getProperty("user.home"), ".weave", "atw-broken.json");
    /** Starts in a row in which a part failed for good, by its name. */
    private static Map<String, Integer> before;

    /** As the player reads it. */
    public final String title;
    private final Set<String> told = new HashSet<>();
    private final long[] errors = new long[ERRORS];
    private int next;
    private long since;
    private boolean off, checked, unsaid;

    Part(String title) {
        this.title = title;
    }

    public void run(Runnable work) {
        if (broken()) return;
        try {
            if (Selftest.fails.test(this)) throw new IllegalStateException("made to fail");
            work.run();
            fine();
        } catch (Throwable t) {
            failed(t);
        }
    }

    /** For a question the game asks. False when the part is off or fails. */
    public boolean ask(BooleanSupplier question) {
        if (broken()) return false;
        try {
            if (Selftest.fails.test(this)) throw new IllegalStateException("made to fail");
            boolean answer = question.getAsBoolean();
            fine();
            return answer;
        } catch (Throwable t) {
            failed(t);
            return false;
        }
    }

    public boolean broken() {
        if (!checked) {
            checked = true;
            off = before().getOrDefault(name(), 0) >= STARTS;
        }
        return off;
    }

    /** The player wants to try it again. */
    public void retry() {
        checked = true;
        off = unsaid = false;
        since = 0;
        java.util.Arrays.fill(errors, 0);
        told.clear();
        remember(0);
    }

    public void failed(Throwable t) {
        if (told.add(t.getClass().getName())) {
            Atw.log(title + " failed: " + t);
            t.printStackTrace();
        }
        long now = System.nanoTime();
        errors[next] = now;
        next = (next + 1) % ERRORS;
        long oldest = errors[next];      // of the last five, this one included
        since = now;
        if (off || oldest == 0 || now - oldest > WITHIN) return;
        checked = off = unsaid = true;
        int starts = before().getOrDefault(name(), 0) + 1;
        remember(starts);
        Atw.log(title + " is off now" + (starts >= STARTS ? " until it is turned on again" : " until the next start"));
    }

    /** Two good minutes make up for earlier starts. */
    public void fine() {
        if (since == -1) return;
        long now = System.nanoTime();
        if (since == 0) since = now;
        else if (now - since > GOOD) {
            since = -1;
            if (before().containsKey(name())) remember(0);
        }
    }

    /** In the chat, when there is one to write into. */
    static void tell() {
        for (Part part : values()) if (part.unsaid) {
            part.unsaid = false;
            boolean stays = before().getOrDefault(part.name(), 0) >= STARTS;
            Mc.say("\u00a7b" + part.title + " \u00a7fstopped working and is off" + (stays ? "." : " for now.") + " \u00a77Turn it on again on the Mods page.");
        }
    }

    private static synchronized Map<String, Integer> before() {
        if (before != null) return before;
        before = new TreeMap<>();
        try {
            if (Files.isRegularFile(FILE)) {
                Map<String, Integer> read = new Gson().fromJson(new String(Files.readAllBytes(FILE), StandardCharsets.UTF_8), new TypeToken<Map<String, Integer>>() {}.getType());
                if (read != null) before.putAll(read);
            }
        } catch (Exception unreadable) {
            Atw.log("Parts that failed before are unknown: " + unreadable.getMessage());
        }
        return before;
    }

    private synchronized void remember(int starts) {
        Map<String, Integer> all = before();
        if (starts == 0 ? all.remove(name()) == null : Integer.valueOf(starts).equals(all.put(name(), starts))) return;
        try {
            Files.createDirectories(FILE.getParent());
            Files.write(FILE, new Gson().toJson(all).getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException e) {
            Atw.log("A failed part was not remembered: " + e.getMessage());
        }
    }
}
