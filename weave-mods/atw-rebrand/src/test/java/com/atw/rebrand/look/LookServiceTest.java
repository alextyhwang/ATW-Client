package com.atw.rebrand.look;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Predicate;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the launcher sees when it uses the game's skin page engine. */
class LookServiceTest {
    @TempDir Path folder;
    private final LinkedBlockingQueue<String> orders = new LinkedBlockingQueue<>();
    private final ByteArrayOutputStream answers = new ByteArrayOutputStream();
    private FakeMinecraft fake;
    private Thread service;

    @BeforeEach void start() throws IOException {
        fake = new FakeMinecraft(0, 3);
        LookService look = new LookService(ProfileApi.test(fake.address(), 2), folder, new PrintStream(answers, true, StandardCharsets.UTF_8));
        service = new Thread(() -> { try { look.run(orders); } catch (InterruptedException stopped) { } });
        service.start();
    }

    @AfterEach void stop() throws InterruptedException {
        orders.add("");
        service.join(3_000);
        assertFalse(service.isAlive(), "ends with the launcher");
        fake.close();
        String text = answers.toString(StandardCharsets.UTF_8);
        assertFalse(text.contains(FakeMinecraft.TOKEN), "the token never comes back");
        assertTrue(text.chars().allMatch(c -> c == '\n' || c >= 32 && c < 127), "plain text on any system");
    }

    private void open() { orders.add("{\"do\":\"open\",\"id\":\"0123\",\"token\":\"" + FakeMinecraft.TOKEN + "\"}"); }

    private List<JsonObject> said(String kind) {
        String text = answers.toString(StandardCharsets.UTF_8);
        return Arrays.stream(text.substring(0, text.lastIndexOf('\n') + 1).split("\n")).filter(line -> !line.isEmpty())
                .map(line -> new JsonParser().parse(line).getAsJsonObject()).filter(line -> line.get("is").getAsString().equals(kind)).toList();
    }

    private JsonObject until(Predicate<JsonObject> wanted) throws InterruptedException {
        for (int i = 0; i < 800; i++) {
            List<JsonObject> states = said("state");
            if (!states.isEmpty() && wanted.test(states.get(states.size() - 1))) return states.get(states.size() - 1);
            Thread.sleep(10);
        }
        throw new AssertionError("Last: " + said("state"));
    }

    private JsonObject loaded() throws InterruptedException { return until(state -> state.get("loaded").getAsBoolean() && !state.get("busy").getAsBoolean()); }

    private static String worn(JsonObject state) {
        for (JsonElement each : state.getAsJsonArray("capes")) if (each.getAsJsonObject().get("worn").getAsBoolean()) return each.getAsJsonObject().get("id").getAsString();
        return null;
    }

    /** How many skins of the player's own are in the list. Steve and Alex may come from a class path with the game on it. */
    private static int own(JsonObject state) {
        int count = 0;
        for (JsonElement each : state.getAsJsonArray("skins")) if (!each.getAsJsonObject().has("name")) count++;
        return count;
    }

    @Test void showsWhatTheGameWouldShow() throws Exception {
        open();
        JsonObject state = loaded();
        assertEquals("Tester", state.get("name").getAsString());
        assertEquals("", state.get("text").getAsString(), "nothing to say");
        assertEquals("cape-0", worn(state));
        assertEquals(1, own(state));
        assertEquals(0, fake.changes());
        String skin = state.getAsJsonObject("worn").get("picture").getAsString();
        List<JsonObject> pictures = said("picture");
        assertEquals(1, pictures.stream().filter(p -> p.get("picture").getAsString().equals(skin)).count(), "each picture goes out once");
        for (JsonObject each : pictures) if (each.get("picture").getAsString().equals("cape cape-1")) {
            BufferedImage front = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(each.get("front").getAsString())));
            assertEquals(10, front.getWidth());
            assertEquals(0xFFFFFFFF, front.getRGB(1, 1), "the light corner of the outside");
        }
        JsonObject model = said("model").get(0);
        assertEquals(36 * 23, model.getAsJsonArray("slimOuter").size());
        assertEquals(6 * 23, model.getAsJsonArray("cape").size());
    }

    @Test void wearsAChosenFileAndACape() throws Exception {
        open();
        loaded();
        Path file = folder.resolve("new.png");
        Files.write(file, FakeMinecraft.png(FakeMinecraft.skin(0x884422, 0x222222, true)));
        orders.add("{\"do\":\"file\",\"path\":\"" + file.toString().replace("\\", "\\\\") + "\"}");
        JsonObject opened = until(state -> !state.get("opened").isJsonNull()).getAsJsonObject("opened");
        assertTrue(opened.get("slim").getAsBoolean());
        assertEquals(0, fake.changes(), "only a preview so far");
        orders.add("{\"do\":\"wear\",\"skin\":\"" + opened.get("skin").getAsString() + "\",\"slim\":false}");
        JsonObject state = until(now -> now.get("result").getAsBoolean() && now.get("opened").isJsonNull());
        assertTrue(state.get("text").getAsString().startsWith("Skin changed."));
        assertFalse(state.getAsJsonObject("worn").get("slim").getAsBoolean());
        assertFalse(state.get("ready").getAsBoolean(), "not faster than the service allows");
        until(now -> now.get("ready").getAsBoolean());
        orders.add("{\"do\":\"cape\",\"cape\":\"cape-2\"}");
        until(now -> "cape-2".equals(worn(now)));
        assertEquals(2, fake.changes());
        assertTrue(Files.exists(folder.resolve("config/skins/changed")), "tells the game");
    }

    @Test void nonsenseIsIgnored() throws Exception {
        for (String line : new String[]{"nonsense", "{}", "{\"do\":\"wear\",\"skin\":\"unknown\",\"slim\":true}", "{\"do\":\"cape\"}", "[]"}) orders.add(line);
        open();
        assertNotNull(loaded());
        assertEquals(0, fake.changes());
    }

    @Test void theStockSkinFollowsTheGamesRule() {
        assertFalse(LookService.slim("00000000000000000000000000000000"));
        assertTrue(LookService.slim("00000000000000000000000000000001"));
        assertFalse(LookService.slim("short"));
    }
}
