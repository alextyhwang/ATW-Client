package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

public class AtwModTest {
    @TempDir Path folder;
    private static boolean on = true;
    private static Object zoom = "Near";

    /** Stands in for a mod in another jar. */
    public static final class Sample {
        public static Map<String, Object> describe() {
            return Map.of("id", "sample", "name", "Sample", "about", "A mod.", "get", (Supplier<Object>) () -> on, "set", (Consumer<Object>) value -> on = (Boolean) value, "settings", List.of(
                    Map.of("type", "group", "name", "Map"),
                    Map.of("type", "choice", "name", "Zoom", "text", "How close.", "choices", List.of("Near", "Far"), "default", "Near", "get", (Supplier<Object>) () -> zoom, "set", (Consumer<Object>) value -> zoom = value),
                    Map.of("type", "hologram", "name", "From a newer mod"),
                    Map.of("type", "fold", "name", "Advanced"),
                    Map.of("type", "secret", "name", "Key", "text", "A code.", "get", (Supplier<Object>) () -> { throw new IllegalStateException("broken"); },
                            "set", (Consumer<Object>) value -> { throw new IllegalArgumentException("Not a key"); }),
                    Map.of("type", "button", "name", "Crash", "text", "", "label", "Go", "press", (Supplier<Object>) () -> { throw new IllegalStateException("typed text"); })));
        }
    }

    public static final class NotStarted { public static Map<String, Object> describe() { return null; } }

    /** Two mods in one jar, one of them the page behind a card of Lunar's. */
    public static final class Several {
        public static List<Map<String, Object>> describe() {
            return List.of(Map.of("id", "one", "name", "One", "about", ""), Map.of("id", "map", "name", "Map", "about", "", "lunar", "minimap", "credit", "By two.", "settings", List.of(
                    Map.of("type", "color", "name", "Line", "text", "", "choices", List.of(1, 2), "get", (Supplier<Object>) () -> 2))));
        }
    }

    @Test void oneJarCanHoldSeveralMods() throws Exception {
        List<AtwMod> mods = find(Several.class.getName());
        assertEquals(List.of("ATW Menu", "Map", "One"), mods.stream().map(mod -> mod.name).toList());
        AtwMod map = mods.get(1);
        assertEquals("minimap", map.lunar);
        assertEquals("By two.", map.credit);
        assertEquals("", mods.get(2).lunar);
        assertEquals(List.of(1, 2), map.settings.get(0).colors());
    }

    private List<AtwMod> find(String... classes) throws Exception {
        URL[] places = new URL[classes.length];
        for (int i = 0; i < classes.length; i++) {
            Path list = folder.resolve(i + "/" + AtwMod.LIST);
            Files.createDirectories(list.getParent());
            Files.writeString(list, classes[i] + "\n");
            places[i] = folder.resolve(i + "").toUri().toURL();
        }
        try (URLClassLoader loader = new URLClassLoader(places, getClass().getClassLoader())) { return AtwMod.find(loader); }
    }

    @Test void missingOlderAndBrokenModsSimplyHaveNoCard() throws Exception {
        List<AtwMod> mods = find("no.such.Mod", NotStarted.class.getName(), AtwModTest.class.getName(), Sample.class.getName());
        assertEquals(List.of("Sample", "ATW Menu"), mods.stream().map(mod -> mod.name).toList(), "the ones with a switch come first");
        assertTrue(mods.get(0).switchable());
        assertFalse(mods.get(1).switchable());
        assertTrue(mods.get(1).on(), "always");
    }

    @Test void settingsApplyAndOneFailureStaysInItsRow() throws Exception {
        AtwMod mod = find(Sample.class.getName()).get(0);
        assertEquals(5, mod.settings.size(), "an unknown kind is skipped");
        mod.turn(false);
        assertFalse(mod.on());
        mod.turn(true);
        AtwMod.Setting choice = mod.settings.get(1), key = mod.settings.get(3), crash = mod.settings.get(4);
        assertFalse(choice.resettable());
        choice.set("Far");
        assertEquals("Far", zoom);
        assertTrue(choice.resettable());
        choice.reset();
        assertEquals("Near", choice.get());
        assertNull(key.get());
        key.set("secret words");
        assertEquals("Not a key", key.note());
        crash.press();
        assertEquals("That did not work", crash.note());
        crash.forget();
        assertEquals("", crash.note());
    }

    @Test void searchFindsSettingsAndOpensTheirHeading() throws Exception {
        AtwMod mod = find(Sample.class.getName()).get(0);
        assertEquals("Zoom", mod.find(Search.of("how close")).name);
        assertNull(mod.find(Search.of("advanced")), "a heading is not a setting");
        Set<AtwMod.Setting> unfolded = new HashSet<>();
        assertEquals(List.of("Map", "Zoom", "Advanced"), names(AtwModPage.rows(mod, Search.of(""), unfolded)));
        assertEquals(List.of("Advanced", "Key"), names(AtwModPage.rows(mod, Search.of("code"), unfolded)));
        unfolded.add(mod.settings.get(2));
        assertEquals(5, AtwModPage.rows(mod, Search.of(""), unfolded).size());
    }

    private static List<String> names(List<AtwMod.Setting> rows) { return rows.stream().map(row -> row.name).toList(); }

    @Test void ownCardSharesTheLaunchersFile() throws Exception {
        Path file = folder.resolve("config/theme.json");
        Theme.useFile(file);
        AtwMod menu = new AtwMod(RebrandSettings.describe());
        menu.settings.get(0).set(Theme.Accent.RED);
        menu.settings.get(1).set(false);
        assertTrue(Files.readString(file).contains("\"red\"") && Files.readString(file).contains("\"sounds\":false"));
        Theme.useFile(file);
        assertEquals(Theme.Accent.RED, menu.settings.get(0).get());
        assertEquals(false, menu.settings.get(1).get());
        assertNotNull(getClass().getResource("/atw-rebrand/icons/" + menu.id + ".png"));
    }
}
