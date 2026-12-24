package io.github.nilsen84.nohitdelay;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/** Whether the pause after a missed click is gone, kept in .weave/atw-no-hit-delay.txt. */
public final class NoHitDelay {
    private static final int MINECRAFTS = 10;
    private static volatile boolean on = !"off".equals(saved());

    private NoHitDelay() {}

    /** Called by Minecraft after every missed click. */
    public static int ticks() { return on ? 0 : MINECRAFTS; }

    static boolean on() { return on; }

    static void turn(boolean wanted) {
        on = wanted;
        try {
            Path file = file(), part = file.resolveSibling(file.getFileName() + ".tmp");
            Files.createDirectories(file.getParent());
            Files.write(part, (wanted ? "on" : "off").getBytes(StandardCharsets.UTF_8));
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (Exception failed) {
            System.out.println("[No Hit Delay] Could not save: " + failed.getClass().getSimpleName());
        }
    }

    static String saved() {
        try { return new String(Files.readAllBytes(file()), StandardCharsets.UTF_8).trim(); }
        catch (Exception never) { return "on"; }
    }

    private static Path file() { return Paths.get(System.getProperty("user.home"), ".weave", "atw-no-hit-delay.txt"); }
}
