package com.atw.rebrand.look;

import com.google.gson.JsonArray;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

/**
 * {@link Look} for the launcher's Skin tab, which starts this in a small Java of its own. One JSON object
 * per line both ways, README.md lists them. The token comes in through standard input and never goes out.
 * Ends when the launcher closes the input.
 */
public final class LookService {
    private static final String END = "";

    private final PrintStream out;
    private final Look look;
    private final Map<String, SkinImage> skins = new HashMap<>();
    private final Set<String> sent = new HashSet<>();
    private volatile Account account = new Account("", "");
    private Look.State told;
    private String last;

    LookService(ProfileApi api, Path recentFolder, PrintStream out) {
        this.out = out;
        look = new Look(api, () -> account, recentFolder, change -> { });
    }

    /** The folder for recent skins, and for tests the address of a server on this computer. */
    public static void main(String[] args) throws Exception {
        // Only our own lines may go out there.
        PrintStream out = new PrintStream(System.out, false, StandardCharsets.UTF_8);
        System.setOut(System.err);
        ProfileApi api = args.length > 1 ? ProfileApi.test(args[1], 20) : ProfileApi.live();
        BlockingQueue<String> lines = new LinkedBlockingQueue<>();
        Thread reader = new Thread(() -> {
            try (BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                for (String line; (line = in.readLine()) != null; ) if (!line.isEmpty()) lines.add(line);
            } catch (IOException closed) { /* The same as the end. */ }
            lines.add(END);
        }, "ATW launcher");
        reader.setDaemon(true);
        reader.start();
        new LookService(api, Path.of(args[0]), out).run(lines);
        System.exit(0);
    }

    void run(BlockingQueue<String> lines) throws InterruptedException {
        send(model());
        while (true) {
            boolean moving = look.state() != told || told.busy() || look.pause() > 0;
            String line = lines.poll(moving ? 40 : 1000, TimeUnit.MILLISECONDS);
            if (END.equals(line)) break;
            if (line != null) obey(line);
            else if (!moving && !account.id.isEmpty()) look.open();
            tell();
        }
        // The launcher closed its page; a change that was already sent still gets its answer.
        for (int i = 0; i < 500 && look.state().busy(); i++) Thread.sleep(50);
    }

    private void obey(String line) {
        try {
            JsonObject order = new JsonParser().parse(line).getAsJsonObject();
            switch (order.get("do").getAsString()) {
                case "open" -> {
                    account = new Account(order.get("id").getAsString(), order.get("token").getAsString());
                    look.open();
                }
                case "again" -> look.again();
                case "file" -> look.openFile(Path.of(order.get("path").getAsString()));
                case "wear" -> {
                    SkinImage skin = skins.get(order.get("skin").getAsString());
                    if (skin != null) look.wear(skin.withArms(order.get("slim").getAsBoolean()));
                }
                case "cape" -> look.wearCape(order.get("cape").isJsonNull() ? null : order.get("cape").getAsString());
                default -> { }
            }
        } catch (RuntimeException unreadable) {
            // Never the line itself: it may hold the token.
            System.err.println("Order not understood: " + unreadable.getClass().getSimpleName());
        }
    }

    // ---- What the launcher draws ----

    private void tell() {
        Look.State now = told = look.state();
        JsonObject state = new JsonObject();
        state.addProperty("is", "state");
        state.addProperty("id", account.id);
        state.addProperty("busy", now.busy());
        state.addProperty("problem", now.problem() != null);
        state.addProperty("signIn", now.problem() == Problem.EXPIRED || now.problem() == Problem.SIGNED_OUT);
        state.addProperty("again", now.problem() != null && look.waiting() == 0);
        state.addProperty("result", now.done() != null);
        String text = look.message(now);
        state.addProperty("text", text == null ? "" : text);
        state.addProperty("ready", look.ready());
        Profile profile = now.profile();
        state.addProperty("loaded", profile != null);
        if (profile != null) state.addProperty("name", profile.name());
        state.add("worn", now.skin() == null ? JsonNull.INSTANCE : skin(now.skin()));
        state.add("opened", now.opened() == null ? JsonNull.INSTANCE : skin(now.opened()));
        state.add("stock", skin(SkinImage.DEFAULT));
        JsonArray recent = new JsonArray(), capes = new JsonArray();
        for (SkinImage each : now.recent()) recent.add(skin(each));
        state.add("recent", recent);
        if (profile != null) for (Profile.Cape each : profile.capes()) {
            JsonObject cape = new JsonObject();
            cape.addProperty("id", each.id());
            cape.addProperty("name", each.name());
            cape.addProperty("worn", each.worn());
            BufferedImage picture = now.capes().get(each.id());
            if (picture != null) {
                cape.addProperty("picture", "cape " + each.id());
                if (sent.add("cape " + each.id())) picture("cape " + each.id(), picture, SkinImage.outside(picture), null);
            }
            capes.add(cape);
        }
        state.add("capes", capes);
        String line = state.toString();
        if (!line.equals(last)) { last = line; send(state); }
    }

    private JsonObject skin(SkinImage skin) {
        JsonObject out = new JsonObject();
        SkinImage drawn = skin;
        if (skin == SkinImage.DEFAULT) {
            drawn = stock();
            // Which of the two it is depends on the account.
            out.addProperty("picture", "stock " + (drawn != null && drawn.slim));
        } else out.addProperty("picture", skin.id);
        out.addProperty("skin", skin.id);
        out.addProperty("slim", drawn != null && drawn.slim);
        skins.put(skin.id, skin);
        if (drawn != null && sent.add(out.get("picture").getAsString()))
            picture(out.get("picture").getAsString(), drawn.picture, drawn.withArms(false).front(), drawn.withArms(true).front());
        return out;
    }

    private SkinImage steve, alex;

    /** Minecraft's own skin for this account, from the game's files on the class path. Null without them. */
    private SkinImage stock() {
        boolean slim = slim(account.id);
        SkinImage known = slim ? alex : steve;
        if (known != null) return known;
        try (InputStream in = LookService.class.getResourceAsStream("/assets/minecraft/textures/entity/" + (slim ? "alex" : "steve") + ".png")) {
            if (in == null) return null;
            known = SkinImage.read(in.readAllBytes()).withArms(slim);
        } catch (IOException unreadable) { return null; }
        if (slim) alex = known;
        else steve = known;
        return known;
    }

    /** The game's rule for players without a skin of their own. */
    static boolean slim(String id) {
        try {
            long high = Long.parseUnsignedLong(id.substring(0, 16), 16), low = Long.parseUnsignedLong(id.substring(16, 32), 16);
            return (new java.util.UUID(high, low).hashCode() & 1) == 1;
        } catch (RuntimeException unusual) { return false; }
    }

    private void picture(String name, BufferedImage whole, BufferedImage front, BufferedImage slim) {
        JsonObject out = new JsonObject();
        out.addProperty("is", "picture");
        out.addProperty("picture", name);
        out.addProperty("whole", png(whole));
        out.addProperty("front", png(front));
        if (slim != null) out.addProperty("slim", png(slim));
        send(out);
    }

    private static String png(BufferedImage image) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try { ImageIO.write(image, "png", bytes); }
        catch (IOException impossible) { throw new IllegalStateException(impossible); }
        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    /** The player's shape, so that the launcher has none of its own. Per corner x, y, z, u, v; per side also where it faces. */
    private static JsonObject model() {
        JsonObject out = new JsonObject();
        out.addProperty("is", "model");
        out.addProperty("tall", Body.TALL);
        out.add("classic", sides(Body.player(false, false)));
        out.add("classicOuter", sides(Body.player(false, true)));
        out.add("slim", sides(Body.player(true, false)));
        out.add("slimOuter", sides(Body.player(true, true)));
        out.add("cape", sides(Body.cape()));
        return out;
    }

    private static JsonArray sides(List<Body.Side> sides) {
        JsonArray out = new JsonArray();
        for (Body.Side side : sides) {
            for (float value : new float[]{side.nx(), side.ny(), side.nz()}) out.add(new com.google.gson.JsonPrimitive(value));
            for (float[] corner : side.corners()) for (float value : corner) out.add(new com.google.gson.JsonPrimitive(value));
        }
        return out;
    }

    private void send(JsonObject message) {
        // Plain ASCII, whatever the system's code page is.
        StringBuilder text = new StringBuilder();
        for (char c : message.toString().toCharArray()) {
            if (c < 127) text.append(c);
            else text.append(String.format("\\u%04x", (int) c));
        }
        out.print(text.append('\n'));
        out.flush();
    }
}
