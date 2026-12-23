package com.atw.rebrand.look;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;

/**
 * Stands in for Minecraft's services on this computer. Every picture is drawn here.
 * mode: ok, 401, 403, 404, 429, 400, 500, slow, blank (changes answer with nothing), hang.
 * As a program: port, a file whose text is the mode, a folder for sample skins, and how many capes there are.
 */
public final class FakeMinecraft implements AutoCloseable {
    static final String TOKEN = "made-up-token-for-the-fake-server";
    record Seen(String method, String path, String authorization, String type, byte[] body) {}

    final List<Seen> seen = Collections.synchronizedList(new ArrayList<>());
    final Map<String, String> capes = new LinkedHashMap<>();
    private final Map<String, byte[]> pictures = new LinkedHashMap<>();
    private final HttpServer server;
    volatile String mode = "ok", retryAfter = "45", worn;
    volatile boolean slim;
    Path modeFile;

    FakeMinecraft(int port, int capeCount) throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
        server.setExecutor(Executors.newCachedThreadPool(job -> { Thread t = new Thread(job, "fake"); t.setDaemon(true); return t; }));
        server.createContext("/", this::answer);
        server.start();
        pictures.put("skin", png(skin(0x3E7BD6, 0x2B3550, false)));
        String[] names = {"Migrator", "Vanilla", "Common", "Home", "Menace", "Yearn", "Followers", "Purple heart", "Copper"};
        int[] colors = {0xB3372F, 0x3C8D40, 0x3F6FB5, 0xD0A13A, 0x6A3D9A, 0xD77FA1, 0x2C9C9A, 0x8A4FD0, 0xB46A3C};
        for (int i = 0; i < capeCount; i++) {
            capes.put("cape-" + i, names[i % names.length]);
            pictures.put("cape-" + i, png(cape(colors[i % colors.length])));
        }
        worn = capeCount == 0 ? null : "cape-0";
    }

    String address() { return "http://127.0.0.1:" + server.getAddress().getPort(); }

    @Override public void close() { server.stop(0); }

    long changes() { return seen.stream().filter(s -> !s.method.equals("GET")).count(); }

    private void answer(HttpExchange call) throws IOException {
        byte[] body = call.getRequestBody().readAllBytes();
        String path = call.getRequestURI().getPath(), method = call.getRequestMethod();
        seen.add(new Seen(method, call.getRequestURI().toString(), call.getRequestHeaders().getFirst("Authorization"), call.getRequestHeaders().getFirst("Content-Type"), body));
        if (modeFile != null) {
            if (Files.exists(modeFile)) mode = Files.readString(modeFile).trim();
            System.out.println(method + " " + path + " mode " + mode);
        }
        try {
            if (path.startsWith("/texture/")) { reply(call, pictures.containsKey(path.substring(9)) ? 200 : 404, pictures.getOrDefault(path.substring(9), new byte[0])); return; }
            if (mode.equals("hang")) { Thread.sleep(60_000); return; }
            if (mode.equals("slow")) Thread.sleep(6_000);
            if (mode.equals("429")) call.getResponseHeaders().set("Retry-After", retryAfter);
            // The error repeats the token on purpose: nothing of an answer may ever be shown or logged.
            if (mode.matches("\\d+")) { reply(call, Integer.parseInt(mode), ("{\"errorMessage\":\"" + call.getRequestHeaders().getFirst("Authorization") + "\"}").getBytes(StandardCharsets.UTF_8)); return; }
            if (!("Bearer " + TOKEN).equals(call.getRequestHeaders().getFirst("Authorization"))) { reply(call, 401, new byte[0]); return; }
            String route = method + " " + path, text = new String(body, StandardCharsets.ISO_8859_1);
            switch (route) {
                case "GET /minecraft/profile": break;
                case "POST /minecraft/profile/skins":
                    slim = text.contains("name=\"variant\"\r\n\r\nslim\r\n");
                    int from = text.indexOf("\r\n\r\n", text.indexOf("name=\"file\"")) + 4, to = text.lastIndexOf("\r\n--");
                    pictures.put("skin", java.util.Arrays.copyOfRange(body, from, to));
                    break;
                case "DELETE /minecraft/profile/skins/active": pictures.remove("skin"); break;
                case "PUT /minecraft/profile/capes/active":
                    String wanted = new com.google.gson.JsonParser().parse(text).getAsJsonObject().get("capeId").getAsString();
                    if (!capes.containsKey(wanted)) { reply(call, 400, "{\"errorMessage\":\"profile does not own cape\"}".getBytes(StandardCharsets.UTF_8)); return; }
                    worn = wanted;
                    break;
                case "DELETE /minecraft/profile/capes/active": worn = null; break;
                default: reply(call, 404, new byte[0]); return;
            }
            boolean blank = mode.equals("blank") && !method.equals("GET");
            reply(call, 200, blank ? new byte[0] : profile().getBytes(StandardCharsets.UTF_8));
        } catch (InterruptedException stopped) { Thread.currentThread().interrupt(); }
    }

    private String profile() {
        StringBuilder out = new StringBuilder("{\"id\":\"0123\",\"name\":\"Tester\",\"skins\":[");
        if (pictures.containsKey("skin")) out.append("{\"id\":\"s\",\"state\":\"ACTIVE\",\"url\":\"").append(address()).append("/texture/skin\",\"variant\":\"").append(slim ? "SLIM" : "CLASSIC").append("\"}");
        out.append("],\"capes\":[");
        String comma = "";
        for (Map.Entry<String, String> cape : capes.entrySet()) {
            out.append(comma).append("{\"id\":\"").append(cape.getKey()).append("\",\"state\":\"").append(cape.getKey().equals(worn) ? "ACTIVE" : "INACTIVE")
                    .append("\",\"url\":\"").append(address()).append("/texture/").append(cape.getKey()).append("\",\"alias\":\"").append(cape.getValue()).append("\"}");
            comma = ",";
        }
        return out.append("]}").toString();
    }

    private static void reply(HttpExchange call, int status, byte[] body) throws IOException {
        call.sendResponseHeaders(status, body.length == 0 ? -1 : body.length);
        if (body.length > 0) call.getResponseBody().write(body);
        call.close();
    }

    // ---- Pictures ----

    static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** A made-up person: every side of every part has its own shade, so a wrong side shows. */
    static BufferedImage skin(int shirt, int trousers, boolean slim) {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        int arm = slim ? 3 : 4;
        box(image, 0, 0, 8, 8, 8, 0xD9A47C);
        fill(image, 0, 0, 32, 10, 0x5A3825);
        fill(image, 24, 8, 8, 8, 0x5A3825);
        fill(image, 10, 12, 1, 1, 0xFFFFFF); fill(image, 11, 12, 1, 1, 0x2E4FA8); fill(image, 12, 12, 1, 1, 0xD9A47C);
        fill(image, 13, 12, 1, 1, 0x2E4FA8); fill(image, 14, 12, 1, 1, 0xFFFFFF); fill(image, 11, 14, 3, 1, 0x9C5F4A);
        box(image, 16, 16, 8, 12, 4, shirt);
        fill(image, 23, 20, 2, 12, 0xE8E8EE);
        box(image, 40, 16, arm, 12, 4, shirt);
        box(image, 32, 48, arm, 12, 4, shirt);
        // A red band on the player's own right arm tells the two sides apart.
        fill(image, 40, 26, 8 + 2 * arm, 2, 0xC63C3C);
        for (int x : new int[]{40, 32}) fill(image, x, x == 40 ? 29 : 61, 8 + 2 * arm, 3, 0xD9A47C);
        box(image, 0, 16, 4, 12, 4, trousers);
        box(image, 16, 48, 4, 12, 4, trousers);
        for (int[] at : new int[][]{{0, 29}, {16, 61}}) fill(image, at[0], at[1], 16, 3, 0x26262B);
        // A headband on the outer layer.
        fill(image, 32, 10, 32, 1, 0xF2C230);
        return image;
    }

    static BufferedImage cape(int color) {
        BufferedImage image = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        box(image, 0, 0, 10, 16, 1, color);
        // Light corner at the top left of the outside, a plain dark inside.
        fill(image, 2, 2, 3, 3, 0xFFFFFF);
        fill(image, 4, 8, 4, 6, 0xF2DE9B);
        fill(image, 12, 1, 10, 16, 0x202026);
        return image;
    }

    private static void box(BufferedImage image, int u, int v, int width, int height, int depth, int color) {
        fill(image, u + depth, v, width, depth, shade(color, 1.15f));
        fill(image, u + depth + width, v, width, depth, shade(color, 0.6f));
        fill(image, u, v + depth, depth, height, shade(color, 0.85f));
        fill(image, u + depth, v + depth, width, height, color);
        fill(image, u + depth + width, v + depth, depth, height, shade(color, 0.75f));
        fill(image, u + 2 * depth + width, v + depth, width, height, shade(color, 0.9f));
    }

    private static int shade(int color, float light) {
        int out = 0;
        for (int shift = 0; shift < 24; shift += 8) out |= Math.min(255, Math.round((color >> shift & 255) * light)) << shift;
        return out;
    }

    private static void fill(BufferedImage image, int x, int y, int width, int height, int color) {
        for (int j = y; j < y + height; j++) for (int i = x; i < x + width; i++) image.setRGB(i, j, 0xFF000000 | color);
    }

    public static void main(String[] args) throws Exception {
        FakeMinecraft fake = new FakeMinecraft(Integer.parseInt(args[0]), args.length > 3 ? Integer.parseInt(args[3]) : 9);
        fake.modeFile = Path.of(args[1]);
        Files.write(Path.of(args[2], "slim-skin.png"), png(skin(0x7A4FC2, 0x40464F, true)));
        Files.write(Path.of(args[2], "wide-skin.png"), png(skin(0x2F9E62, 0x5A4632, false)));
        Files.write(Path.of(args[2], "not-a-skin.png"), png(new BufferedImage(100, 80, BufferedImage.TYPE_INT_ARGB)));
        System.out.println("up " + fake.address());
        Thread.sleep(Long.MAX_VALUE);
    }
}
