package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The launcher reads the same file: src/config/accentsetting.cpp. */
class MetalSwitchTest {
    @Test void isOffUntilSomebodyTurnsItOnAndKeepsTheOtherChoices(@TempDir Path folder) throws Exception {
        Path file = folder.resolve("theme.json");
        Files.writeString(file, "{\"accent\":\"red\",\"sounds\":false,\"joinHypixel\":true}");
        Theme.useFile(file);
        assertFalse(Theme.metal());
        assertTrue(Theme.metal(true));
        assertTrue(Theme.metal());
        String saved = Files.readString(file);
        for (String kept : new String[]{"\"accent\":\"red\"", "\"sounds\":false", "\"joinHypixel\":true", "\"metal\":true"}) assertTrue(saved.contains(kept), saved);
        // What the launcher wrote is seen by the game.
        Files.writeString(file, "{\"metal\":true}");
        Theme.useFile(file);
        assertTrue(Theme.metal());
        Files.writeString(file, "{\"accent\":\"blue\"}");
        Theme.useFile(file);
        assertFalse(Theme.metal());
    }
}
