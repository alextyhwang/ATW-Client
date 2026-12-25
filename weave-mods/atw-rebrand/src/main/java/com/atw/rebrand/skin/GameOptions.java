package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.render.Retina;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.GameSettings.Options;

/**
 * Minecraft's and OptiFine's options as rows. Every change goes through setOptionValue and setOptionFloatValue, as a click in their
 * own screens does, so that chunks and textures load again where they have to. OptiFine's options are known here by name only.
 */
final class GameOptions {
    /** Some options of a group under one heading. Without a word for the bar it has none there. */
    record Part(String group, String name, String word, List<String> options) {}

    private static Part part(String group, String name, String word, String options) { return new Part(group, name, word, List.of(options.split(" "))); }

    static final List<Part> PARTS = List.of(
            part(SettingsSide.GENERAL, "Minecraft", "Minecraft", "REDUCED_DEBUG_INFO SNOOPER_ENABLED"),
            part(SettingsSide.VIDEO, "Display", "Display", "FOV DYNAMIC_FOV FRAMERATE_LIMIT ENABLE_VSYNC GUI_SCALE USE_FULLSCREEN FULLSCREEN_MODE GAMMA VIEW_BOBBING ANAGLYPH"),
            part(SettingsSide.VIDEO, "Quality", "Quality", "GRAPHICS RENDER_DISTANCE AMBIENT_OCCLUSION AO_LEVEL MIPMAP_LEVELS MIPMAP_TYPE AF_LEVEL AA_LEVEL DYNAMIC_LIGHTS CLEAR_WATER BETTER_GRASS BETTER_SNOW "
                    + "RANDOM_ENTITIES CONNECTED_TEXTURES NATURAL_TEXTURES EMISSIVE_TEXTURES CUSTOM_FONTS CUSTOM_COLORS CUSTOM_SKY CUSTOM_ITEMS CUSTOM_ENTITY_MODELS CUSTOM_GUIS"),
            part(SettingsSide.VIDEO, "Details", "Details", "CLOUDS RENDER_CLOUDS CLOUD_HEIGHT TREES RAIN SKY STARS SUN_MOON FOG_FANCY FOG_START TRANSLUCENT_BLOCKS DROPPED_ITEMS ENTITY_SHADOWS SHOW_CAPES VIGNETTE "
                    + "HELD_ITEM_TOOLTIPS BLOCK_ALTERNATIVES ALTERNATE_BLOCKS SWAMP_COLORS SMOOTH_BIOMES"),
            part(SettingsSide.VIDEO, "Animations", "Animations", "PARTICLES ANIMATED_WATER ANIMATED_LAVA ANIMATED_FIRE ANIMATED_PORTAL ANIMATED_REDSTONE ANIMATED_EXPLOSION ANIMATED_FLAME ANIMATED_SMOKE ANIMATED_TERRAIN "
                    + "ANIMATED_TEXTURES VOID_PARTICLES WATER_PARTICLES RAIN_SPLASH PORTAL_PARTICLES POTION_PARTICLES FIREWORK_PARTICLES DRIPPING_WATER_LAVA"),
            part(SettingsSide.VIDEO, "Other", "Other", "SHOW_FPS LAGOMETER PROFILER ADVANCED_TOOLTIPS WEATHER TIME SCREENSHOT_SIZE SHOW_GL_ERRORS"),
            part(SettingsSide.PERFORMANCE, "OptiFine", "OptiFine", "FAST_RENDER FAST_MATH USE_VBO RENDER_REGIONS SMART_ANIMATIONS SMOOTH_FPS SMOOTH_WORLD CHUNK_UPDATES CHUNK_UPDATES_DYNAMIC LAZY_CHUNK_LOADING AUTOSAVE_TICKS"),
            part(SettingsSide.CONTROLS, "Mouse", null, "SENSITIVITY INVERT_MOUSE TOUCHSCREEN"),
            part(SettingsSide.CHAT, "Messages", null, "CHAT_VISIBILITY CHAT_COLOR CHAT_LINKS CHAT_LINKS_PROMPT"),
            part(SettingsSide.CHAT, "Look", null, "CHAT_OPACITY CHAT_SCALE CHAT_WIDTH CHAT_HEIGHT_FOCUSED CHAT_HEIGHT_UNFOCUSED"),
            part(SettingsSide.LANGUAGE, "Letters", null, "FORCE_UNICODE_FONT"),
            part(SettingsSide.ONLINE, "Realms", null, "REALMS_NOTIFICATIONS"));

    private static final String TWITCH = "Twitch switched off what Minecraft 1.8.9 streams with, and its part for it is not in the 64-bit game";
    /** Options without a row, and why. */
    static final Map<String, String> LEFT_OUT = Map.ofEntries(
            Map.entry("SATURATION", "Nothing in the game reads it, and no screen of Minecraft has it"),
            Map.entry("FBO_ENABLE", "No screen of Minecraft has it, and the menus need it on"),
            Map.entry("STREAM_BYTES_PER_PIXEL", TWITCH), Map.entry("STREAM_VOLUME_MIC", TWITCH), Map.entry("STREAM_VOLUME_SYSTEM", TWITCH), Map.entry("STREAM_KBPS", TWITCH),
            Map.entry("STREAM_FPS", TWITCH), Map.entry("STREAM_COMPRESSION", TWITCH), Map.entry("STREAM_SEND_METADATA", TWITCH), Map.entry("STREAM_CHAT_ENABLED", TWITCH),
            Map.entry("STREAM_CHAT_USER_FILTER", TWITCH), Map.entry("STREAM_MIC_TOGGLE_BEHAVIOR", TWITCH));

    /**
     * OptiFine's options that are no slider: the field, its default and, for more than on and off, the values in the order a click
     * goes through them.
     */
    private static final String FIELDS = "DYNAMIC_FOV ofDynamicFov true|DYNAMIC_LIGHTS ofDynamicLights 3 3,1,2|CLEAR_WATER ofClearWater false|BETTER_GRASS ofBetterGrass 3 1,2,3|BETTER_SNOW ofBetterSnow false"
            + "|RANDOM_ENTITIES ofRandomEntities true|CONNECTED_TEXTURES ofConnectedTextures 2 1,2,3|NATURAL_TEXTURES ofNaturalTextures false|EMISSIVE_TEXTURES ofEmissiveTextures true|CUSTOM_FONTS ofCustomFonts true"
            + "|CUSTOM_COLORS ofCustomColors true|CUSTOM_SKY ofCustomSky true|CUSTOM_ITEMS ofCustomItems true|CUSTOM_ENTITY_MODELS ofCustomEntityModels true|CUSTOM_GUIS ofCustomGuis true|CLOUDS ofClouds 0 0,1,2,3"
            + "|TREES ofTrees 0 0,1,4,2|RAIN ofRain 0 0,1,2,3|SKY ofSky true|STARS ofStars true|SUN_MOON ofSunMoon true|FOG_FANCY ofFogType 1 1,2,3|FOG_START ofFogStart 8 2,4,6,8|TRANSLUCENT_BLOCKS ofTranslucentBlocks 0 0,1,2"
            + "|DROPPED_ITEMS ofDroppedItems 0 0,1,2|SHOW_CAPES ofShowCapes true|VIGNETTE ofVignette 0 0,1,2|HELD_ITEM_TOOLTIPS heldItemTooltips true|ALTERNATE_BLOCKS ofAlternateBlocks true|SWAMP_COLORS ofSwampColors true"
            + "|SMOOTH_BIOMES ofSmoothBiomes true|ANIMATED_WATER ofAnimatedWater 0 0,2|ANIMATED_LAVA ofAnimatedLava 0 0,2|ANIMATED_FIRE ofAnimatedFire true|ANIMATED_PORTAL ofAnimatedPortal true"
            + "|ANIMATED_REDSTONE ofAnimatedRedstone true|ANIMATED_EXPLOSION ofAnimatedExplosion true|ANIMATED_FLAME ofAnimatedFlame true|ANIMATED_SMOKE ofAnimatedSmoke true|ANIMATED_TERRAIN ofAnimatedTerrain true"
            + "|ANIMATED_TEXTURES ofAnimatedTextures true|VOID_PARTICLES ofVoidParticles true|WATER_PARTICLES ofWaterParticles true|RAIN_SPLASH ofRainSplash true|PORTAL_PARTICLES ofPortalParticles true"
            + "|POTION_PARTICLES ofPotionParticles true|FIREWORK_PARTICLES ofFireworkParticles true|DRIPPING_WATER_LAVA ofDrippingWaterLava true|SHOW_FPS ofShowFps false|LAGOMETER ofLagometer false|PROFILER ofProfiler false"
            + "|ADVANCED_TOOLTIPS advancedItemTooltips false|WEATHER ofWeather true|TIME ofTime 0 0,1,2|SCREENSHOT_SIZE ofScreenshotSize 1 1,2,3,4|SHOW_GL_ERRORS ofShowGlErrors true|FAST_RENDER ofFastRender false"
            + "|FAST_MATH ofFastMath false|RENDER_REGIONS ofRenderRegions false|SMART_ANIMATIONS ofSmartAnimations false|SMOOTH_FPS ofSmoothFps false|SMOOTH_WORLD ofSmoothWorld false|CHUNK_UPDATES ofChunkUpdates 1 1,2,3,4,5"
            + "|CHUNK_UPDATES_DYNAMIC ofChunkUpdatesDynamic false|LAZY_CHUNK_LOADING ofLazyChunkLoading false|AUTOSAVE_TICKS ofAutoSaveTicks 3600 900,1800,3600,7200,14400,28800";
    static final Map<String, String[]> OPTIFINE = new HashMap<>();
    static { for (String line : FIELDS.split("\\|")) OPTIFINE.put(line.substring(0, line.indexOf(' ')), line.split(" ")); }

    /** What a slider goes back to. */
    private static final Map<String, Float> USUAL = Map.ofEntries(Map.entry("FOV", 70f), Map.entry("GAMMA", 0f), Map.entry("SENSITIVITY", 0.5f), Map.entry("RENDER_DISTANCE", 8f), Map.entry("FRAMERATE_LIMIT", 260f),
            Map.entry("CHAT_OPACITY", 1f), Map.entry("CHAT_SCALE", 1f), Map.entry("CHAT_WIDTH", 1f), Map.entry("CHAT_HEIGHT_FOCUSED", 1f), Map.entry("CHAT_HEIGHT_UNFOCUSED", 0.44366196f), Map.entry("MIPMAP_LEVELS", 4f),
            Map.entry("MIPMAP_TYPE", 0f), Map.entry("AO_LEVEL", 1f), Map.entry("AF_LEVEL", 1f), Map.entry("AA_LEVEL", 0f), Map.entry("CLOUD_HEIGHT", 0f));
    /** These load chunks or textures again, so they change when the slider is let go. */
    static final Set<String> WAITS = Set.of("RENDER_DISTANCE", "AO_LEVEL", "MIPMAP_LEVELS", "MIPMAP_TYPE", "AF_LEVEL", "AA_LEVEL");
    /** What a slider's number is made of its value by: so many times it, and so much more. Minecraft's own words are made the same way. MIPMAP_TYPE has names instead. */
    static final Map<String, float[]> NUMBERS = Map.ofEntries(Map.entry("RENDER_DISTANCE", new float[]{1, 0}), Map.entry("AO_LEVEL", new float[]{100, 0}), Map.entry("MIPMAP_LEVELS", new float[]{1, 0}), Map.entry("AF_LEVEL", new float[]{1, 0}),
            Map.entry("AA_LEVEL", new float[]{1, 0}), Map.entry("FOV", new float[]{1, 0}), Map.entry("SENSITIVITY", new float[]{200, 0}), Map.entry("GAMMA", new float[]{100, 0}), Map.entry("FRAMERATE_LIMIT", new float[]{1, 0}),
            Map.entry("CHAT_OPACITY", new float[]{90, 10}), Map.entry("CHAT_SCALE", new float[]{100, 0}), Map.entry("CHAT_WIDTH", new float[]{280, 40}), Map.entry("CHAT_HEIGHT_FOCUSED", new float[]{160, 20}),
            Map.entry("CHAT_HEIGHT_UNFOCUSED", new float[]{160, 20}), Map.entry("CLOUD_HEIGHT", new float[]{100, 0}));
    /** Fewer frames than this are no game any more, and OptiFine's 0 is VSync. */
    private static final float FEWEST = 10;

    /** The value for a number that was typed, between least and most. */
    static float typed(String option, double number, float least, float most) {
        float[] made = NUMBERS.get(option), stops = STOPS.get(option);
        float value = (float) ((number - made[1]) / made[0]);
        if (option.equals("FRAMERATE_LIMIT")) least = Math.max(least, FEWEST);
        value = Math.max(least, Math.min(most, value));
        // What only comes whole: chunks, levels, degrees and frames.
        if (made[0] == 1) value = Math.round(value);
        if (stops != null) {
            float near = stops[0];
            for (float stop : stops) if (Math.abs(stop - value) < Math.abs(near - value)) near = stop;
            value = near;
        }
        return value;
    }

    /** Only these values exist; OptiFine takes the next lower one for all others. */
    private static final Map<String, float[]> STOPS = Map.of("AF_LEVEL", new float[]{1, 2, 4, 8, 16}, "AA_LEVEL", new float[]{0, 2, 4, 6, 8, 12, 16});

    /** Where the game's own name says too little. */
    private static final Map<String, String> NAMES = Map.of("ALTERNATE_BLOCKS", "Alternate block models", "CHAT_VISIBILITY", "Show chat", "SHOW_GL_ERRORS", "Show OpenGL errors", "FULLSCREEN_MODE", "Fullscreen resolution");
    /** What the name does not say. Minecraft explains nothing itself. OptiFine has words for most of its own. */
    private static final Map<String, String> WORDS = Map.ofEntries(
            Map.entry("REDUCED_DEBUG_INFO", "The F3 screen leaves out your coordinates."),
            Map.entry("SNOOPER_ENABLED", "Sends Mojang facts about your computer. Mojang no longer collects them."),
            Map.entry("FOV", "How wide you see. 70 is normal."),
            Map.entry("ENABLE_VSYNC", "Draws as many frames as your screen can show. No torn pictures, but a slower mouse."),
            Map.entry("USE_FULLSCREEN", "F11 does the same."),
            Map.entry("FULLSCREEN_MODE", "Fewer pixels are faster and less sharp. Counts the next time you go to fullscreen."),
            Map.entry("RENDER_CLOUDS", "Fast clouds are flat."),
            Map.entry("BLOCK_ALTERNATIVES", "Turns blocks such as grass and stone different ways, so no pattern shows."),
            Map.entry("PARTICLES", "Fewer are faster."),
            Map.entry("CHAT_HEIGHT_FOCUSED", "While the chat is open."),
            Map.entry("CHAT_HEIGHT_UNFOCUSED", "While you play."),
            Map.entry("FORCE_UNICODE_FONT", "Thin, small letters."),
            Map.entry("REALMS_NOTIFICATIONS", "News and invitations on the main menu."),
            Map.entry("ANIMATED_TERRAIN", "All other blocks that move."), Map.entry("ANIMATED_TEXTURES", "Moving pictures of a resource pack."),
            Map.entry("VOID_PARTICLES", "Dark particles near the bottom of the world."));

    private static final Map<String, Field> OPENED = new HashMap<>();
    private static float smoothing = Float.NaN;

    private GameOptions() {}

    /** Lunar's switch, which keeps the desktop's resolution. */
    static java.util.function.BooleanSupplier borderless = () -> false;

    static GameSettings settings() { return Minecraft.getMinecraft().gameSettings; }

    // ---- Which rows there are ----

    /** Everything the group has under this heading in this game, the heading first. Empty when there is nothing. */
    static List<GameRow> rows(Part part) {
        Map<String, Options> all = new LinkedHashMap<>();
        for (Options option : Options.values()) all.put(option.name(), option);
        List<GameRow> rows = new ArrayList<>();
        for (String name : part.options) {
            // OptiFine's own row for the clouds has one value more.
            if (all.containsKey(name) && !(name.equals("RENDER_CLOUDS") && all.containsKey("CLOUDS")) && !(name.equals("FULLSCREEN_MODE") && Screens.MAC)) rows.add(row(all.get(name)));
        }
        if (part.name.equals("Other") && part.group.equals(SettingsSide.VIDEO)) for (Options option : unplaced()) rows.add(row(option));
        if (!rows.isEmpty()) rows.add(0, GameRow.heading(part.name, part.word));
        return rows;
    }

    /** What another OptiFine may bring that nothing here knows. It gets its row with the others. */
    private static List<Options> unplaced() {
        Set<String> placed = new HashSet<>(LEFT_OUT.keySet());
        for (Part part : PARTS) placed.addAll(part.options);
        List<Options> left = new ArrayList<>();
        for (Options option : Options.values()) if (!placed.contains(option.name())) left.add(option);
        return left;
    }

    private static GameRow row(Options option) {
        GameRow row = option.name().equals("FULLSCREEN_MODE") ? new Resolution(option) : option.getEnumFloat() ? new Slider(option) : option.getEnumBoolean() ? new Flag(option)
                : option == Options.GUI_SCALE ? new Scale(option) : cycle(option) == null && OPTIFINE.containsKey(option.name()) ? new Mark(option) : new Choice(option);
        return row.called(option.getEnumString()).says(explained(option));
    }

    static String name(Options option) { return NAMES.getOrDefault(option.name(), words(option.getEnumString())); }

    /** A text of the game's in sentence case: "Use Item/Place Block" as "Use item/place block". */
    static String words(String key) { return Surface.quiet(plain(key).replace("/", " / ")).replace(" / ", "/"); }

    /** A resource pack can change the game's words, and then often colors them. */
    static String plain(String key) { return I18n.format(key).replaceAll("\u00a7.", ""); }

    /** What the game writes on its button, without the name in front. */
    private static String shown(Options option) {
        String all = settings().getKeyBinding(option).replaceAll("\u00a7.", ""), name = plain(option.getEnumString()) + ": ";
        String value = all.startsWith(name) ? all.substring(name.length()) : all;
        return value.equals(value.toUpperCase(Locale.ROOT)) && value.matches("[A-Z ]{2,}") ? Surface.sentenceCase(value) : Surface.quiet(value);
    }

    private static String explained(Options option) {
        String ours = WORDS.get(option.name());
        if (ours != null) return ours;
        List<String> lines = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            String key = option.getEnumString() + ".tooltip." + i, line = I18n.format(key);
            if (line.equals(key)) break;
            lines.add(line);
        }
        return joined(lines, I18n.format(option.getEnumString()));
    }

    /** OptiFine cuts its sentences to the width of its own box. The values, which begin with a space, keep a line each. */
    static String joined(List<String> lines, String name) {
        StringBuilder out = new StringBuilder();
        boolean open = false;
        for (String line : lines) {
            boolean value = line.startsWith(" ") || line.startsWith("*");
            String words = line.trim().replaceAll("  +", " ").replaceFirst("^OFF\\b", "Off").replaceFirst("^ON\\b", "On");
            // The first line often only repeats the name.
            if (words.isEmpty() || out.length() == 0 && words.equalsIgnoreCase(name)) continue;
            if (out.length() > 0) out.append(open && !value && !Character.isUpperCase(words.charAt(0)) ? ' ' : '\n');
            out.append(words);
            open = !value && !words.endsWith(".");
        }
        return out.toString();
    }

    // ---- Reading and writing ----

    private static Field field(String name) {
        return OPENED.computeIfAbsent(name, ignored -> {
            try { return GameSettings.class.getField(name); }
            catch (NoSuchFieldException other) { throw new IllegalStateException("No setting " + name); }
        });
    }

    private static Object get(String field) {
        try { return field(field).get(settings()); }
        catch (IllegalAccessException error) { throw new IllegalStateException(error); }
    }

    /** The values of an option with more than two states, or null. */
    private static int[] cycle(Options option) {
        String[] known = OPTIFINE.get(option.name());
        if (known == null || known.length < 4 || known[1].startsWith("ofAnimated")) return null;
        String[] parts = known[3].split(",");
        int[] values = new int[parts.length];
        for (int i = 0; i < parts.length; i++) values[i] = Integer.parseInt(parts[i]);
        return values;
    }

    /** The start of the fog is the only one with a fraction; it counts in tenths here. */
    private static int number(String field) {
        Object now = get(field);
        return now instanceof Float part ? Math.round(part * 10) : (Integer) now;
    }

    private static void number(String name, int value) {
        try {
            Field field = field(name);
            if (field.getType() == float.class) field.setFloat(settings(), value / 10f);
            else field.setInt(settings(), value);
        } catch (IllegalAccessException error) { throw new IllegalStateException(error); }
    }

    /** The scale of Minecraft's own screens or the size of their letters changed: Lunar's screen around this page counts in it too. */
    static void measureAgain() {
        Minecraft game = Minecraft.getMinecraft();
        ScaledResolution size = new ScaledResolution(game);
        if (game.currentScreen != null) game.currentScreen.setWorldAndResolution(game, size.getScaledWidth(), size.getScaledHeight());
    }

    /** What OptiFine calls by a name of its own. */
    static void optifine(String method, Object... with) {
        try {
            for (java.lang.reflect.Method each : GameSettings.class.getMethods())
                if (each.getName().equals(method) && each.getParameterCount() == with.length) { each.invoke(settings(), with); settings().saveOptions(); return; }
            ATWRebrand.log("OptiFine has no " + method);
        } catch (ReflectiveOperationException error) { ATWRebrand.log("OptiFine refused " + method + ": " + error.getCause()); }
    }

    static boolean optifine() { return option("CLOUDS") != null; }

    /** The name of the row of an option, or null when this game does not have it. */
    static String named(String option) { return option(option) == null ? null : name(option(option)); }

    private static Options option(String name) {
        for (Options option : Options.values()) if (option.name().equals(name)) return option;
        return null;
    }

    // ---- The kinds ----

    /** On and off, as Minecraft keeps it. */
    private static final class Flag extends GameRow {
        private final Options option;

        Flag(Options option) {
            super(Kind.SWITCH, GameOptions.name(option));
            this.option = option;
        }

        @Override boolean on() { return settings().getOptionOrdinalValue(option); }

        @Override void flip() {
            settings().setOptionValue(option, 1);
            if (option == Options.FORCE_UNICODE_FONT) measureAgain();
        }
    }

    /** On and off in a field of OptiFine's. */
    private static final class Mark extends GameRow {
        private final Options option;
        private final String field;

        Mark(Options option) {
            super(Kind.SWITCH, GameOptions.name(option));
            this.option = option;
            field = OPTIFINE.get(option.name())[1];
        }

        // Water and lava count 0 on, 2 off.
        @Override boolean on() { return get(field) instanceof Boolean on ? on : number(field) != 2; }

        @Override void flip() { settings().setOptionValue(option, 1); }
    }

    /** Minecraft offers three sizes and OptiFine five, whatever the window. Here are those that fit it. */
    private static final class Scale extends GameRow {
        Scale(Options option) { super(Kind.CHOICE, GameOptions.name(option)); }

        private static List<Integer> sizes() {
            Minecraft game = Minecraft.getMinecraft();
            return GuiScale.sizes(Retina.points(game.displayWidth), Retina.points(game.displayHeight), game.isUnicode());
        }

        @Override String value() { return GuiScale.size(sizes(), settings().guiScale); }

        @Override void step(int by) { use(GuiScale.next(sizes(), settings().guiScale, by)); }

        private static void use(int size) {
            settings().guiScale = size;
            settings().saveOptions();
            measureAgain();
            GuiScale.changed();
        }

        @Override boolean plain() { return settings().guiScale == 0; }

        @Override void reset() { use(0); }
    }

    /** OptiFine counts the resolutions of the screen, and 0 is what the desktop has. */
    private static final class Resolution extends GameRow {
        private final Options option;
        private final List<String> names;

        Resolution(Options option) {
            super(Kind.CHOICE, GameOptions.name(option));
            this.option = option;
            names = Screens.resolutions();
        }

        private int now() {
            int now = Math.round(settings().getOptionFloatValue(option));
            return now < names.size() ? now : 0;
        }

        private void use(int next) {
            settings().setOptionFloatValue(option, next);
            settings().saveOptions();
        }

        @Override String value() { return names.get(now()); }

        @Override void step(int by) { use(Math.floorMod(now() + by, names.size())); }

        @Override boolean enabled() { return names.size() > 1 && settings().fullScreen && !borderless.getAsBoolean(); }

        @Override String note() { return !settings().fullScreen ? "Only in fullscreen" : borderless.getAsBoolean() ? "Not when borderless" : ""; }

        @Override boolean plain() { return now() == 0; }

        @Override void reset() { use(0); }
    }

    private static final class Choice extends GameRow {
        private final Options option;
        private final int[] values;

        Choice(Options option) {
            super(Kind.CHOICE, GameOptions.name(option));
            this.option = option;
            values = cycle(option);
        }

        @Override String value() {
            // OptiFine shows a part of the way to the end of what you see.
            return option.name().equals("FOG_START") ? number(OPTIFINE.get("FOG_START")[1]) * 10 + "%" : shown(option);
        }

        @Override void step(int by) {
            // Minecraft adds the number and starts again after the last value.
            if (values == null) { settings().setOptionValue(option, option == Options.GRAPHICS || by > 0 ? 1 : 2); return; }
            int at = at();
            for (int tries = 1; tries < values.length; tries++) {
                int wanted = Math.floorMod(at + by * tries, values.length);
                go(wanted);
                // The better fog, for one, is skipped where the graphics card lacks it.
                if (at() == wanted) return;
            }
        }

        private int at() {
            int now = number(OPTIFINE.get(option.name())[1]), best = 0;
            for (int i = 0; i < values.length; i++) if (Math.abs(values[i] - now) < Math.abs(values[best] - now)) best = i;
            return best;
        }

        /** OptiFine only knows the next one, so it is put on the one before. One step means loading everything once, not several times. */
        private void go(int to) {
            number(OPTIFINE.get(option.name())[1], values[Math.floorMod(to - 1, values.length)]);
            settings().setOptionValue(option, 1);
        }

        private int usual() {
            int wanted = Integer.parseInt(OPTIFINE.get(option.name())[2]);
            for (int i = 0; i < values.length; i++) if (values[i] == wanted) return i;
            return 0;
        }

        @Override boolean plain() {
            GameSettings now = settings();
            return values != null ? at() == usual() : option == Options.GRAPHICS ? now.fancyGraphics : option == Options.AMBIENT_OCCLUSION ? now.ambientOcclusion == 2 : option == Options.PARTICLES ? now.particleSetting == 0
                    : option == Options.RENDER_CLOUDS ? now.clouds == 2 : option != Options.CHAT_VISIBILITY || now.chatVisibility.getChatVisibility() == 0;
        }

        @Override void reset() {
            if (values != null) { go(usual()); return; }
            GameSettings now = settings();
            int by = option == Options.AMBIENT_OCCLUSION ? 2 - now.ambientOcclusion : option == Options.PARTICLES ? 3 - now.particleSetting : option == Options.RENDER_CLOUDS ? 2 - now.clouds
                    : option == Options.CHAT_VISIBILITY ? 3 - now.chatVisibility.getChatVisibility() : 1;
            now.setOptionValue(option, by);
        }
    }

    private static final class Slider extends GameRow {
        private final Options option;
        private final float[] stops;
        /** Not in use yet, because the slider is still held. */
        private float waiting = Float.NaN;

        Slider(Options option) {
            super(Kind.SLIDER, GameOptions.name(option));
            this.option = option;
            stops = STOPS.get(option.name());
        }

        private float now() { return Float.isNaN(waiting) ? settings().getOptionFloatValue(option) : waiting; }

        @Override double share() {
            float now = now();
            if (stops == null) return option.normalizeValue(now);
            int at = 0;
            for (int i = 0; i < stops.length; i++) if (now >= stops[i]) at = i;
            return at / (stops.length - 1.0);
        }

        @Override void share(double to, boolean done) {
            float wanted = stops != null ? stops[(int) Math.round(to * (stops.length - 1))] : option.denormalizeValue((float) to);
            if (!done && WAITS.contains(option.name())) { waiting = wanted; return; }
            waiting = Float.NaN;
            if (wanted != settings().getOptionFloatValue(option)) use(wanted);
            if (done) settings().saveOptions();
        }

        private void use(float value) {
            // Before the game has the new value, for the note.
            if (option.name().equals("AA_LEVEL") && Float.isNaN(smoothing)) smoothing = settings().getOptionFloatValue(option);settings().setOptionFloatValue(option, value);
        }

        @Override String digits() {
            float[] made = NUMBERS.get(option.name());
            if (made == null) return null;
            String said = Numbers.said(value());
            return said != null ? said : option == Options.FRAMERATE_LIMIT ? "" : String.valueOf(Math.round(now() * made[0] + made[1]));
        }

        @Override void type(double number) {
            waiting = Float.NaN;
            float value = typed(option.name(), number, stops != null ? stops[0] : option.denormalizeValue(0), stops != null ? stops[stops.length - 1] : option.denormalizeValue(1));
            if (value != settings().getOptionFloatValue(option)) use(value);
            settings().saveOptions();
        }

        @Override String value() {
            float now = now();
            int whole = Math.round(now);
            switch (option.name()) {
                case "RENDER_DISTANCE": return whole + " chunks";
                case "AO_LEVEL": return whole == 0 && now < 0.005f ? "Off" : Math.round(now * 100) + "%";
                case "MIPMAP_LEVELS": return whole == 0 ? "Off" : whole == 4 ? "Maximum" : String.valueOf(whole);
                case "MIPMAP_TYPE": return I18n.format("of.options.mipmap." + new String[]{"nearest", "linear", "bilinear", "trilinear"}[Math.max(0, Math.min(3, whole))]);
                case "AF_LEVEL": return whole <= 1 ? "Off" : whole + "x";
                case "AA_LEVEL": return whole == 0 ? "Off" : whole + "x";
                case "FOV": return String.valueOf(whole);
                case "SENSITIVITY": return Math.round(now * 200) + "%";
                case "GAMMA": return Math.round(now * 100) + "%";
                case "FRAMERATE_LIMIT": return shown(option).replace(" fps", " FPS").replace("Vsync", "VSync");
                default: return shown(option);
            }
        }

        @Override boolean plain() {
            Float usual = USUAL.get(option.name());
            // More frames than the slider has are as good as no limit.
            return usual == null || Math.abs(usual - now()) < 0.001f || option == Options.FRAMERATE_LIMIT && now() > usual;
        }

        @Override void reset() {
            waiting = Float.NaN;
            use(USUAL.get(option.name()));
            settings().saveOptions();
        }

        @Override String note() { return option.name().equals("AA_LEVEL") && !Float.isNaN(smoothing) && smoothing != settings().getOptionFloatValue(option) ? "After a restart" : ""; }
    }
}
