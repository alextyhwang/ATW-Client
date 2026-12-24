package com.atw.rebrand.skin;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;

/** The pictures behind the menus as files. Uses no class of the game, because it runs before the mods are in. */
public final class Pictures {
    private static final Map<String, CompletableFuture<BufferedImage>> AHEAD = new ConcurrentHashMap<>();

    private Pictures() {}

    /** Reads the two the start needs while the game is busy with other things. */
    public static void ahead() {
        for (String name : new String[] {"loading", "home"}) AHEAD.computeIfAbsent(name, key -> CompletableFuture.supplyAsync(() -> {
            try { return read(key); }
            catch (IOException | RuntimeException | LinkageError again) { return null; }    // take() says what is wrong
        }));
    }

    /** Our lettering has a soft shadow, and Java is slow at whatever it does for the first time. Java's own fonts would gain too, but its windows would then start before the game's, for two seconds more. */
    public static void warm() { CompletableFuture.runAsync(Wordmark::warm); }

    /** Null when there is no such picture. */
    static BufferedImage take(String name) throws IOException {
        CompletableFuture<BufferedImage> ahead = AHEAD.remove(name);
        BufferedImage picture = ahead == null ? null : ahead.join();
        return picture != null ? picture : read(name);
    }

    private static BufferedImage read(String name) throws IOException {
        Path own = Theme.folder().resolve("background.png");
        if (name.equals("home") && Files.isRegularFile(own)) return ImageIO.read(own.toFile());
        // The launcher names the picture of this Minecraft version, .../scenes/1.21.4, the same one it shows itself.
        String scene = System.getProperty("atw.scene", "");
        if (!scene.isEmpty()) {
            Path file = Path.of(scene + (name.equals("home") ? "" : "-" + name) + ".jpg");
            if (Files.isRegularFile(file)) return ImageIO.read(file.toFile());
        }
        try (InputStream in = Pictures.class.getResourceAsStream("/atw-rebrand/menu/" + name + ".jpg")) { return in == null ? null : ImageIO.read(in); }
    }
}
