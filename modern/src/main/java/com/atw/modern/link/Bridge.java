package com.atw.modern.link;

import com.atw.modern.Atw;
import com.atw.modern.menu.Menus;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.Appender;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import org.apache.logging.log4j.core.filter.AbstractFilterable;

/**
 * The line to Lunar's menu, which is a web page. modern/ui/atw.js is its other end. The page speaks
 * through its console, which Lunar writes to the game's log; we answer in a file beside the page.
 */
public final class Bridge {
    private static final String MARK = "ATW>";
    private static final Gson GSON = new Gson();
    private static final ConcurrentLinkedQueue<String> HEARD = new ConcurrentLinkedQueue<>();
    private static final List<JsonObject> COMMANDS = new ArrayList<>();
    private static final String SESSION = UUID.randomUUID().toString();
    private static final Path FILE = file();
    private static boolean started, ready, unwritten;
    private static int count;
    private static final StringBuilder pending = new StringBuilder();
    public static List<Person> people = List.of();
    public static String current = "";
    private static boolean busy;

    public record Person(String uuid, String name, boolean valid) {}

    private Bridge() {}

    private static Path file() {
        String folder = System.getProperty("atw.ui");
        return folder == null ? null : Paths.get(folder, "atw-state.json");
    }

    /** Every tick, on the game's thread. */
    public static void tick() {
        if (FILE == null) return;
        if (!started) {
            started = true;
            listen();
            write();
        }
        for (String line; (line = HEARD.poll()) != null;) {
            String heard = line;
            Atw.guard("Menu link", () -> hear(heard));
        }
        LunarMods.tick();
        if (unwritten) write();
    }

    private static void listen() {
        // Only this constructor exists in every log4j the versions ship.
        @SuppressWarnings("deprecation")
        AbstractAppender ear = new AbstractAppender("ATW", null, null) {
            @Override
            public void append(LogEvent event) {
                String text = event.getMessage().getFormattedMessage();
                int at = text == null ? -1 : text.indexOf(MARK);
                if (at >= 0) HEARD.add(text.substring(at + MARK.length()));
            }
        };
        ear.start();
        var root = ((LoggerContext) LogManager.getContext(false)).getConfiguration().getRootLogger();
        // The page's lines are for us; the log files stay readable.
        for (Appender each : root.getAppenders().values()) if (each instanceof AbstractFilterable) ((AbstractFilterable) each).addFilter(new AbstractFilter() {
            @Override
            public Result filter(LogEvent event) {
                String text = event.getMessage().getFormattedMessage();
                return text != null && text.contains(MARK) ? Result.DENY : Result.NEUTRAL;
            }
        });
        root.addAppender(ear, null, null);
    }

    /** A message comes in pieces: number, piece, pieces, text. */
    private static void hear(String line) {
        String[] part = line.split("\\|", 5);
        int index = Integer.parseInt(part[1]), pieces = Integer.parseInt(part[2]);
        if (index == 0) pending.setLength(0);
        pending.append(part[3]);
        if (index + 1 < pieces) return;
        JsonObject said = new JsonParser().parse(new String(Base64.getDecoder().decode(pending.toString()), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonElement value = said.get("value");
        switch (said.get("what").getAsString()) {
            case "ready":
                ready = true;
                command("options", "controls", "fresh");
                Atw.log("Lunar's menu lists the ATW mods");
                break;
            case "route":
                Menus.route(value.getAsString());
                break;
            case "accounts":
                accounts(value.getAsJsonObject());
                break;
            case "mods":
                LunarMods.heardMods(value.getAsJsonArray());
                break;
            case "options":
                LunarMods.heardOptions(value.getAsJsonObject());
                break;
            default:
                Atw.log("menu page: " + value);
        }
    }

    private static String text(JsonObject o, String name) {
        return o.has(name) && !o.get(name).isJsonNull() ? o.get(name).getAsString() : "";
    }

    private static void accounts(JsonObject from) {
        List<Person> found = new ArrayList<>();
        if (from.has("accounts")) for (JsonElement e : from.getAsJsonArray("accounts")) {
            JsonObject a = e.getAsJsonObject();
            // Lunar's "invalid" also means that its own launcher is not there. What counts is the token.
            found.add(new Person(text(a, "uuid"), text(a, "username"), a.has("validSession") && a.get("validSession").getAsBoolean()));
        }
        people = found;
        current = from.has("selectedAccount") && from.get("selectedAccount").isJsonObject() ? text(from.getAsJsonObject("selectedAccount"), "uuid") : "";
        busy = from.has("loggingIn") && from.get("loggingIn").getAsBoolean() || from.has("addingAccount") && from.get("addingAccount").getAsBoolean();
    }

    static void command(String what, String... args) {
        JsonObject c = new JsonObject();
        c.addProperty("n", ++count);
        c.addProperty("do", what);
        JsonArray list = new JsonArray();
        for (String a : args) list.add(new com.google.gson.JsonPrimitive(a));
        c.add("args", list);
        COMMANDS.add(c);
        while (COMMANDS.size() > 40) COMMANDS.remove(0);
        write();
    }

    private static void write() {
        if (FILE == null) return;
        JsonObject state = new JsonObject();
        JsonArray commands = new JsonArray();
        COMMANDS.forEach(commands::add);
        state.add("commands", commands);
        state.addProperty("session", SESSION);
        state.addProperty("n", ++count);
        try {
            Path part = FILE.resolveSibling("atw-state.part");
            Files.write(part, GSON.toJson(state).getBytes(StandardCharsets.UTF_8));
            Files.move(part, FILE, StandardCopyOption.REPLACE_EXISTING);
            unwritten = false;
        } catch (java.io.IOException busyFile) {
            // The page is reading it; the next tick tries again.
            unwritten = true;
        }
    }

    // ---- What our menus ask for

    /** Lunar's own editor and menus, for what ours leave to it. */
    public static void openLunar() {
        if (!ready) Atw.log("Lunar's menu has not answered yet");
        Menus.openLunar();
    }

    public static boolean ready() { return ready; }

    /** Whether the middle of Lunar's HUD editor stays empty for ours (com.atw.start.Patch). */
    public static void middle(boolean ours) { System.setProperty("atw.lunar.middle", String.valueOf(!ours)); }

    /** Presses one of the buttons of Lunar's home page. The page drops presses that reach it too late. */
    public static void click(String button) {
        command("click", button, String.valueOf(System.currentTimeMillis()));
    }

    public static void switchTo(Person person) {
        if (!LunarAccounts.switchTo(person.uuid())) command("invoke", "accounts", "selectAccount", person.uuid());
    }

    public static void addAccount() {
        if (!LunarAccounts.add()) command("invoke", "accounts", "addAccount");
    }

    public static boolean signingIn() {
        return busy || LunarAccounts.adding();
    }

    public static void remove(Person person) {
        command("invoke", "accounts", "removeAccount", person.uuid());
    }
}
