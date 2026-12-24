package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipFile;
import net.minecraft.client.settings.GameSettings.Options;
import net.minecraft.client.settings.KeyBinding;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;

/** The Settings tab has every option of the game: Minecraft's from its own class, OptiFine's by the names it adds there. */
class GameOptionsTest {
    private static final Set<String> SLIDERS = Set.of(("MIPMAP_TYPE CLOUD_HEIGHT AO_LEVEL FULLSCREEN_MODE AA_LEVEL AF_LEVEL").split(" "));
    private static final Set<String> OTHERS = Set.of(("FOG_FANCY FOG_START SMOOTH_FPS CLOUDS TREES RAIN ANIMATED_WATER ANIMATED_LAVA ANIMATED_FIRE ANIMATED_PORTAL LAGOMETER SHOW_FPS AUTOSAVE_TICKS "
            + "BETTER_GRASS ANIMATED_REDSTONE ANIMATED_EXPLOSION ANIMATED_FLAME ANIMATED_SMOKE WEATHER SKY STARS SUN_MOON VIGNETTE CHUNK_UPDATES "
            + "CHUNK_UPDATES_DYNAMIC TIME CLEAR_WATER SMOOTH_WORLD VOID_PARTICLES WATER_PARTICLES RAIN_SPLASH PORTAL_PARTICLES POTION_PARTICLES FIREWORK_PARTICLES "
            + "PROFILER DRIPPING_WATER_LAVA BETTER_SNOW ANIMATED_TERRAIN SWAMP_COLORS RANDOM_ENTITIES SMOOTH_BIOMES CUSTOM_FONTS CUSTOM_COLORS SHOW_CAPES "
            + "CONNECTED_TEXTURES CUSTOM_ITEMS ANIMATED_TEXTURES NATURAL_TEXTURES EMISSIVE_TEXTURES HELD_ITEM_TOOLTIPS DROPPED_ITEMS LAZY_CHUNK_LOADING CUSTOM_SKY "
            + "FAST_MATH FAST_RENDER TRANSLUCENT_BLOCKS DYNAMIC_FOV DYNAMIC_LIGHTS ALTERNATE_BLOCKS CUSTOM_ENTITY_MODELS ADVANCED_TOOLTIPS SCREENSHOT_SIZE "
            + "CUSTOM_GUIS RENDER_REGIONS SHOW_GL_ERRORS SMART_ANIMATIONS").split(" "));

    private static Set<String> placed() {
        Set<String> placed = new HashSet<>();
        for (GameOptions.Part part : GameOptions.PARTS) for (String name : part.options()) assertTrue(placed.add(name), name + " is there twice");
        return placed;
    }

    private static Set<String> all() {
        Set<String> all = new TreeSet<>(SLIDERS);
        all.addAll(OTHERS);
        for (Options option : Options.values()) all.add(option.name());
        return all;
    }

    @Test void everyOptionIsInAGroupOrLeftOutForAReason() {
        Set<String> placed = placed();
        for (String name : all()) {
            assertTrue(placed.contains(name) != GameOptions.LEFT_OUT.containsKey(name), name + " needs a group or a reason, not both");
            if (GameOptions.LEFT_OUT.containsKey(name)) assertTrue(GameOptions.LEFT_OUT.get(name).length() > 20, name);
        }
    }

    @Test void nothingIsMisspelled() {
        Set<String> all = all();
        for (String name : placed()) assertTrue(all.contains(name), name);
        for (String name : GameOptions.LEFT_OUT.keySet()) assertTrue(all.contains(name), name);
        for (String name : GameOptions.WAITS) assertTrue(all.contains(name), name);
        for (GameOptions.Part part : GameOptions.PARTS) assertTrue(SettingsSide.ALL.contains(part.group()), part.group());
        for (Map.Entry<String, String[]> moved : GameRows.MOVED.entrySet()) assertTrue(SettingsSide.ALL.contains(moved.getValue()[0]), moved.getKey());
    }

    /** Whatever is no slider is a switch or a choice, for which its field has to be known. */
    @Test void optiFinesSwitchesAndChoicesHaveTheirField() {
        assertEquals(new TreeSet<>(OTHERS), new TreeSet<>(GameOptions.OPTIFINE.keySet()));
        for (Map.Entry<String, String[]> known : GameOptions.OPTIFINE.entrySet()) {
            String[] line = known.getValue();
            if (line.length == 3) assertTrue(line[2].equals("true") || line[2].equals("false"), known.getKey());
            else assertTrue(Arrays.asList(line[3].split(",")).contains(line[2]), known.getKey() + ": the default is one of the values");
        }
    }

    @Test void theRealOptiFineHasTheseOptionsAndFields() throws Exception {
        String jar = System.getProperty("atw.optifineJar", "");
        Assumptions.assumeFalse(jar.isEmpty(), "set ATW_OPTIFINE_JAR to a game with OptiFine in it to check the real class");
        try (ZipFile zip = new ZipFile(jar)) {
            Set<String> real = new TreeSet<>(), fields = new HashSet<>();
            read(zip, "net/minecraft/client/settings/GameSettings$Options").fields.stream().filter(field -> (field.access & Opcodes.ACC_ENUM) != 0).forEach(field -> real.add(field.name));
            read(zip, "net/minecraft/client/settings/GameSettings").fields.stream().filter(field -> (field.access & Opcodes.ACC_PUBLIC) != 0).forEach(field -> fields.add(field.name));
            assertEquals(all(), real);
            for (String[] line : GameOptions.OPTIFINE.values()) assertTrue(fields.contains(line[1]), line[1]);
        }
    }

    private static ClassNode read(ZipFile zip, String name) throws java.io.IOException {
        ClassNode node = new ClassNode();
        new ClassReader(zip.getInputStream(zip.getEntry(name + ".class")).readAllBytes()).accept(node, ClassReader.SKIP_CODE);
        return node;
    }

    @Test void sentencesOfOptiFineAreJoinedAgain() {
        assertEquals("Off - no fog, fastest\nFast - faster fog\nThe fancy fog is available only if it is supported by the graphic card.",
                GameOptions.joined(List.of("Fog", "  OFF - no fog, fastest", "  Fast - faster fog", "The fancy fog is available only if it is supported by the ", "graphic card."), "Fog"));
        assertEquals("", GameOptions.joined(List.of(), "Sky"));
    }

    @Test void keysAreCalledWhatPeopleCallThem() {
        assertEquals("Left click", GameRows.named(-100));
        assertEquals("Right click", GameRows.named(-99));
        assertEquals("Mouse button 4", GameRows.named(-97));
        assertEquals("Not set", GameRows.named(0));
        assertEquals("\u00c4", GameRows.named(256 + '\u00e4'));
        assertEquals("Left Shift", GameRows.named(42));
    }

    @Test void keysOfModsComeAfterTheGamesOwn() {
        List<KeyBinding> keys = new ArrayList<>();
        for (String[] each : new String[][]{{"key.zoom", "A mod"}, {"key.chat", "key.categories.multiplayer"}, {"key.jump", "key.categories.movement"}, {"key.shot", "key.categories.misc"}}) keys.add(new KeyBinding(each[0], 0, each[1]));
        List<String> order = new ArrayList<>();
        for (KeyBinding key : GameRows.sorted(keys.toArray(new KeyBinding[0]))) order.add(key.getKeyDescription());
        assertEquals(List.of("key.jump", "key.chat", "key.shot", "key.zoom"), order);
    }
}
