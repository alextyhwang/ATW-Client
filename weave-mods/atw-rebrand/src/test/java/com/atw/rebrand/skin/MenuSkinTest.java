package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.atw.rebrand.hook.GameScreenHook;
import com.atw.rebrand.hook.GuiButtonHook;
import com.atw.rebrand.hook.LunarMenuHook;
import com.atw.rebrand.hook.LunarNames;
import com.atw.rebrand.hook.CloseHook;
import com.atw.rebrand.hook.SoundHook;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import net.weavemc.api.Hook;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

class MenuSkinTest {
    private static final String[] LUNAR_CLASSES = {LunarNames.TEXT_BUTTON, LunarNames.ICON_BUTTON, LunarNames.MAIN_MENU,
        LunarNames.MENU_BASE, LunarNames.GRAPHICS, LunarNames.FONT, LunarNames.TEXT_FIELD, LunarNames.HUD_SCREEN, LunarNames.LOGO,
        LunarNames.HEADER, LunarNames.ACCOUNT, LunarNames.LOADING, LunarNames.WINDOW, LunarNames.SLIDER,
        LunarNames.SWITCH_OPTION, LunarNames.ARROW, LunarNames.LOGIN, LunarNames.GAME_SIDE};

    @TempDir Path folder;

    @Test void gameAndLauncherShareTheSamePresets() throws IOException {
        String launcher = Files.readString(Path.of("../../src/gui/style/accent.cpp"));
        Matcher row = Pattern.compile("\\{QStringLiteral\\(\"(\\w+)\"\\), QStringLiteral\\(\"\\w+\"\\), "
                + "0xFF(\\w{6}), 0xFF(\\w{6}), 0xFF(\\w{6}), 0xFF(\\w{6})\\}").matcher(launcher);
        for (Theme.Accent accent : Theme.Accent.values()) {
            assertTrue(row.find(), accent.id());
            assertEquals(accent.id(), row.group(1));
            assertArrayEquals(new int[]{accent.top, accent.middle, accent.bottom, accent.edge},
                    new int[]{hex(row, 2), hex(row, 3), hex(row, 4), hex(row, 5)}, accent.id());
        }
        assertFalse(row.find(), "launcher has a preset the game lacks");
    }

    private static int hex(Matcher row, int group) { return Integer.parseInt(row.group(group), 16); }

    /** The launcher shows the same background squares; a different order would jump at the handover. */
    @Test void launcherAndGameRevealTheSameSquares() throws IOException {
        String launcher = Files.readString(Path.of("../../src/launch/launchshow.cpp"));
        for (String part : new String[]{"quint32(column) * 73856093u ^ quint32(row) * 19349663u", "h ^= h >> 13", "h *= 1274126177u", "h ^= h >> 16",
                "std::hypot(column + .5, (row + .5) * 1.3) / 12 + scatter(column, row) * .42", ".06 + tile.start / most * .86", "squares() - tile.start) / .075"})
            assertTrue(launcher.contains(part), part);
        assertEquals(Math.hypot(0.5, 0.65) / 12, Backdrop.order(0, 0), 1e-9);
        double lowest = 9, highest = 0;
        for (int row = -6; row < 6; row++) for (int column = -10; column < 10; column++) {
            lowest = Math.min(lowest, Backdrop.order(column, row));
            highest = Math.max(highest, Backdrop.order(column, row));
        }
        assertTrue(lowest > 0 && highest < 1.6, lowest + " to " + highest);
    }

    @Test void menuSoundsHaveTheirFiles() throws IOException {
        com.google.gson.JsonObject sounds = new com.google.gson.JsonParser().parse(Files.readString(Path.of("src/main/resources/atw-rebrand/sounds.json"))).getAsJsonObject();
        for (String name : new String[]{"techno", "ready"}) {
            assertEquals("master", sounds.getAsJsonObject(name).get("category").getAsString());
            byte[] file = Files.readAllBytes(Path.of("../../res/sounds", sounds.getAsJsonObject(name).getAsJsonArray("sounds").get(0).getAsString() + ".ogg"));
            assertEquals("OggS", new String(file, 0, 4, java.nio.charset.StandardCharsets.US_ASCII), name);
            assertTrue(new com.atw.rebrand.BrandingResources().resourceExists(new net.minecraft.util.ResourceLocation("atw", "sounds/" + name + ".ogg")), name);
        }
        Theme.useFile(folder.resolve("config/theme.json"));
        assertTrue(Theme.sounds(), "on unless turned off");
        Files.createDirectories(folder.resolve("config"));
        Files.writeString(folder.resolve("config/theme.json"), "{\"sounds\":false}");
        Theme.useFile(folder.resolve("config/theme.json"));
        assertFalse(Theme.sounds());
        assertEquals(Theme.Accent.BLUE, Theme.accent());
    }

    @Test void themeFileIsSharedAndDamageIsHarmless() throws IOException {
        Path file = folder.resolve("config/theme.json");
        Theme.useFile(file);
        assertEquals(Theme.Accent.BLUE, Theme.accent());
        Files.createDirectories(file.getParent());
        Files.writeString(file, "{\"accent\":\"green\",\"keep\":7}");
        assertTrue(Theme.choose(Theme.Accent.PURPLE));
        String saved = Files.readString(file);
        assertTrue(saved.contains("\"purple\"") && saved.contains("\"keep\":7"), saved);
        try (var left = Files.list(file.getParent())) { assertEquals(1, left.count(), "no temporary file remains"); }
        Theme.useFile(file);
        assertEquals(Theme.Accent.PURPLE, Theme.accent());
        Files.writeString(file, "{broken");
        Theme.useFile(file);
        assertEquals(Theme.Accent.BLUE, Theme.accent());
    }

    @Test void labelsUseOneSentenceCase() {
        assertEquals("Multiplayer", Surface.sentenceCase("MULTIPLAYER"));
        assertEquals("Edit HUD layout", Surface.sentenceCase("EDIT HUD LAYOUT"));
        assertEquals("ATW Options", Surface.sentenceCase("ATW Options"));
        assertEquals("Apply to all", Surface.sentenceCase("applyToAll"));
        assertEquals("EDIT HUD", Surface.unspaced("E D I T   H U D"));
        assertEquals("Raw input", Surface.unspaced("Raw input"));
        assertEquals("Raw mouse input", Surface.quiet("Raw Mouse Input"));
        assertEquals("Show FPS on Hypixel", Surface.quiet("Show FPS On Hypixel"));
    }

    @Test void keysReadLikeKeys() {
        assertEquals("Right Shift", OptionsPage.keys("RSHIFT"));
        assertEquals("Shift + Tab", OptionsPage.keys("SHIFT + TAB"));
        assertEquals("F5", OptionsPage.keys("F5"));
        assertEquals("M", OptionsPage.keys("M"));
        assertEquals("Not set", OptionsPage.keys("NONE"));
    }

    @Test void pixelFaceStaysOnWholePixelsAndRefusesWhatItCannotDraw() {
        assertTrue(Type.canDraw("Multiplayer"));
        assertTrue(Type.canDraw("Méthode Ångström ß"), "Western Europe");
        assertFalse(Type.canDraw("Привет"));
        assertFalse(Type.canDraw("多人游戏"));
        assertEquals(8, Type.small(17 * MenuText.GAME_SCALE), "Lunar's switches at GUI scale Small");
        // Every size, also an odd multiple of eight, has the same stem everywhere and no soft pixels.
        for (int size : new int[]{16, 24, 32, 40, 48}) {
            BufferedImage text = Type.raster("Multiplayer", size);
            int ink = 0;
            for (int y = 0; y < text.getHeight(); y++) for (int x = 0; x < text.getWidth(); x++) {
                int alpha = text.getRGB(x, y) >>> 24;
                assertTrue(alpha == 0 || alpha == 255, size + " has a soft pixel");
                if (alpha == 255) ink++;
            }
            assertTrue(ink > size * size, size + " is drawn");
            assertEquals(Type.width("Multiplayer", 16) * size / 16, Type.width("Multiplayer", size), 1, "words take the same share of a page at every size");
        }
    }

    @Test void aBoldNameIsClearlyStrongerAndNoLonger() {
        for (int size : new int[]{16, 24, 32, 40, 48}) {
            BufferedImage plain = Type.raster("Minimap Hill", size), bold = Type.raster("Minimap Hill", size, true);
            int cell = size / Type.GRID, more = Type.stronger(size);
            assertTrue(more >= 1 && more * 2 <= cell, size + ": half a cell at most, so that the gaps stay open");
            assertEquals(plain.getWidth() + more, bold.getWidth(), size + ": only the last stroke sticks out, into the gap after it");
            for (int y = 0; y < plain.getHeight(); y++) for (int x = 0; x < bold.getWidth(); x++) {
                boolean ink = false;
                for (int step = 0; step <= more; step++) ink |= x - step >= 0 && x - step < plain.getWidth() && plain.getRGB(x - step, y) >>> 24 == 255;
                assertEquals(ink ? 255 : 0, bold.getRGB(x, y) >>> 24, size + " at " + x + ", " + y);
            }
        }
    }

    @Test void gameLabelsUseTheGuiScaleAndShrinkOnlyInWholeSteps() {
        assertEquals(1, GameText.scale(100, 146, 1));
        assertEquals(3, GameText.scale(120, 146 * 3, 3));
        assertEquals(2, GameText.scale(200, 146 * 3, 3), "too wide at the GUI scale");
        assertEquals(1, GameText.scale(900, 146 * 3, 3), "never below one real pixel");
    }

    @Test void textColorsStayReadableAndDistinct() {
        int face = 0x3D3E45;
        assertTrue(contrast(Surface.TEXT, face) > 8.5, "normal " + contrast(Surface.TEXT, face));
        assertTrue(contrast(Surface.OFF, Paint.brighten(face, 0.62f)) > 4.5, "disabled");
        assertTrue(contrast(Surface.QUIET, face) > 5, "secondary");
        for (Theme.Accent accent : Theme.Accent.values()) assertTrue(contrast(Surface.ON_ACCENT, accent.middle) > 3.5, accent.id());
        assertEquals(Surface.LIT, Paint.mix(Surface.TEXT, Surface.LIT, 1));
        assertTrue(contrast(Surface.TEXT, face) > 1.5 * contrast(Surface.OFF, face), "disabled looks disabled");
    }

    private static double contrast(int one, int two) {
        double a = luminance(one), b = luminance(two);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(int rgb) {
        double sum = 0;
        double[] weight = {0.2126, 0.7152, 0.0722};
        for (int i = 0; i < 3; i++) {
            double part = (rgb >> 16 - 8 * i & 255) / 255.0;
            sum += weight[i] * (part <= 0.03928 ? part / 12.92 : Math.pow((part + 0.055) / 1.055, 2.4));
        }
        return sum;
    }

    @Test void theNameHasOneSpacingAtEverySize() throws IOException {
        for (int square = 1; square < 9; square++) {
            // 75 squares wide and 10 tall, as the one in the Mods menu.
            assertEquals(75, Wordmark.across("ATW CLIENT", square) / (float) square, square == 1 ? 2 : 1.1f, "square " + square);
            assertTrue(Wordmark.gap(square) >= square && Wordmark.gap(square) <= square * 1.5f, "letters are this close: " + Wordmark.gap(square) + " for " + square);
        }
        // The launcher and the logo files draw the same one.
        String launcher = Files.readString(Path.of("../../src/launch/launchshow.cpp")), logos = Files.readString(Path.of("../../scripts/generate_branding.py")), kit = Files.readString(Path.of("../../branding/tools/build_kit.py"));
        for (String part : new String[]{"qRound(square * 4 / 3.f)", "qRound(square * 14 / 3.f)", "qRound(square * 2.25f)"}) assertTrue(launcher.contains(part), part);
        assertTrue(logos.contains("int(cell * 4 / 3 + .5), int(cell * 14 / 3 + .5)"));
        assertTrue(kit.contains("cell, gap, word, pad = 12, 16, 56, 6"));
    }

    @Test void titleFillsItsWidthAndOnlyTheNameTakesTheAccent() {
        for (int square : new int[]{1, 2, 3}) for (int unit : new int[]{2, 3, 4}) {
            BufferedImage title = Wordmark.paint("ATW CLIENT", square, unit, 20, Theme.Accent.GREEN);
            int width = Wordmark.across("ATW CLIENT", square) * unit, first = width, last = 0, middle = 20 + square * unit / 2 + 2;
            for (int x = 0; x < width; x++) if (light(title.getRGB(20 + x, middle)) > 90) { first = Math.min(first, x); last = Math.max(last, x); }
            assertTrue(first <= 1 && last >= width - 3, width + ": " + first + " to " + last);
        }
        BufferedImage menu = Wordmark.paint("GAME MENU", 2, 2, 20, null);
        for (int y = 0; y < menu.getHeight(); y++) for (int x = 0; x < menu.getWidth(); x++) {
            int color = menu.getRGB(x, y);
            if (color >>> 24 == 255) assertTrue(Math.abs((color >> 16 & 255) - (color >> 8 & 255)) < 20, "grey only");
        }
    }

    private static int light(int argb) { return argb >>> 24 < 255 ? 0 : (argb >> 8 & 255); }

    @Test void everyIconIsSquareAndEveryModIconIsPacked() {
        for (Icon icon : Icon.values()) {
            int most = (int) (java.util.EnumSet.of(Icon.TROPHY, Icon.CHART, Icon.GLOBE).contains(icon) ? Icon.LARGE : Icon.BOX) / 2;
            assertTrue(icon.rows.length <= most && icon.rows.length % 2 == 0, icon.name());
            for (String row : icon.rows) assertTrue(row.length() == icon.rows[0].length() && row.length() <= most && row.length() % 2 == 0, icon.name());
        }
        for (String needed : new String[]{"missing", "avatar", "grass", "crosshair", "fps", "keystrokes"})
            assertNotNull(getClass().getResource("/atw-rebrand/icons/" + needed + ".png"), needed);
        // Public checkouts have no menu pictures (res/menu/CREDITS.txt).
        Assumptions.assumeTrue(java.nio.file.Files.exists(java.nio.file.Path.of("../../res/menu/home.jpg")), "no menu pictures");
        for (String picture : new String[]{"home", "dim", "loading"})
            assertNotNull(getClass().getResource("/atw-rebrand/menu/" + picture + ".jpg"), picture);
    }

    @Test void lunarColorsKeepTheirMeaningAndPlayerColorsStay() {
        assertEquals(MenuShapes.Tone.ACCENT, MenuShapes.Tone.of(0xAF29D67A), "enabled");
        assertEquals(MenuShapes.Tone.NEUTRAL, MenuShapes.Tone.of(0xAFDE2152), "disabled");
        assertEquals(MenuShapes.Tone.ACCENT, MenuShapes.Tone.of(0xFF5788D2), "edit HUD");
        assertEquals(MenuShapes.Tone.NEUTRAL, MenuShapes.Tone.of(0x805788D2), "filter not selected");
        assertEquals(MenuShapes.Tone.GREY, MenuShapes.Tone.of(0xB21A1818), "window");
        assertEquals(MenuShapes.Tone.GREY, MenuShapes.Tone.of(0xFF09FBFB), "a player's cyan");
    }

    @Test void softShadowsFadeOutwards() {
        assertTrue(Paint.covered(50, 0, 100, 5) > 0.99f);
        assertEquals(0.5f, Paint.covered(0, 0, 100, 5), 0.01f);
        assertTrue(Paint.covered(-15, 0, 100, 5) < 0.01f);
    }

    @Test void unknownLunarClassesAreLeftAlone() {
        for (String name : LUNAR_CLASSES) {
            ClassNode node = new ClassNode();
            node.name = name;
            node.superName = "java/lang/Object";
            MethodNode init = new MethodNode(Opcodes.ACC_PUBLIC, "init", "()V", null, null);
            init.instructions.add(new InsnNode(Opcodes.RETURN));
            node.methods.add(init);
            new LunarMenuHook().transform(node, mock(Hook.AssemblerConfig.class));
            assertEquals(1, init.instructions.size(), name);
        }
    }

    @Test void pinnedLunarClassesAcceptTheHooks() throws Exception {
        String jar = System.getProperty("atw.lunarJar", "");
        Assumptions.assumeFalse(jar.isEmpty(), "set ATW_LUNAR_JAR to check the pinned jar");
        try (ZipFile zip = new ZipFile(jar); ZipFile game = new ZipFile(Path.of(jar).resolveSibling("legacy-0.1.0-SNAPSHOT-all.jar").toFile())) {
            for (String name : LUNAR_CLASSES)
                verify(name.equals(LunarNames.GAME_SIDE) ? game : zip, name, new LunarMenuHook(), "com/atw/rebrand/skin/");
        }
    }

    @Test void realMinecraftButtonAcceptsTheHook() throws Exception {
        String jar = System.getProperty("atw.namedJar", "");
        Assumptions.assumeFalse(jar.isEmpty(), "set ATW_NAMED_JAR to check the real class");
        try (ZipFile zip = new ZipFile(jar)) {
            verify(zip, "net/minecraft/client/gui/GuiButton", new GuiButtonHook(), "com/atw/rebrand/skin/GameButtons");
            for (String slider : new String[]{"GuiOptionSlider", "GuiScreenOptionsSounds$Button", "GuiSlider"})
                verify(zip, "net/minecraft/client/gui/" + slider, new GuiButtonHook(), "com/atw/rebrand/skin/GameButtons");
            verify(zip, CloseHook.GAME, new CloseHook(), "com/atw/rebrand/skin/Reveal");
            verify(zip, SoundHook.HANDLER, new SoundHook(), "com/atw/rebrand/skin/Sounds");
            verify(zip, "net/minecraft/client/gui/GuiIngameMenu", new GameScreenHook(), "com/atw/rebrand/skin/PauseMenu");
            verify(zip, "net/minecraft/client/gui/GuiSlot", new GameScreenHook(), "com/atw/rebrand/skin/GameButtons");
            verify(zip, "net/minecraft/client/gui/GuiOptions", new GameScreenHook(), "com/atw/rebrand/skin/GameButtons");
        }
    }

    private static void verify(ZipFile zip, String name, Hook hook, String expected) throws Exception {
        ClassNode node = new ClassNode();
        new ClassReader(zip.getInputStream(zip.getEntry(name + ".class")).readAllBytes()).accept(node, ClassReader.SKIP_FRAMES);
        hook.transform(node, mock(Hook.AssemblerConfig.class));
        int calls = 0;
        for (MethodNode method : node.methods) {
            method.maxStack += 16;
            new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
            for (AbstractInsnNode insn : method.instructions.toArray())
                if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.startsWith(expected)) calls++;
        }
        assertTrue(calls >= 1, name + " was not restyled");
    }

    /** The title's shadow is made of averages. Nobody may see that it is not the exact curve. */
    @Test void shadowIsAsSoftAsTheExactOne() {
        int width = 400, height = 120;
        float[] shape = new float[width * height];
        for (int y = 40; y < 80; y++) for (int x = 60; x < 340; x++) if (x / 20 % 3 != 0) shape[y * width + x] = 1;
        for (float soft : new float[] {5, 9, 13.5f, 18}) for (boolean across : new boolean[] {true, false}) {
            float[] quick = Wordmark.blur(shape, width, height, soft, across);
            float worst = 0;
            for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) {
                double value = 0, all = 0;
                for (int i = -80; i <= 80; i++) {
                    double part = Math.exp(-i * i / (2.0 * soft * soft));
                    int px = across ? x + i : x, py = across ? y : y + i;
                    all += part;
                    if (px >= 0 && py >= 0 && px < width && py < height) value += part * shape[py * width + px];
                }
                worst = Math.max(worst, (float) Math.abs(value / all - quick[y * width + x]));
            }
            assertTrue(worst < 0.035f, "deviation " + soft + ": " + worst);
        }
    }
}
