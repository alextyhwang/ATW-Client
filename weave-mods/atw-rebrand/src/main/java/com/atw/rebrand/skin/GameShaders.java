package com.atw.rebrand.skin;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.ChatComponentText;
import org.lwjgl.opengl.Display;

/** OptiFine's shaders, by reflection: its names are not those of the game. */
final class GameShaders implements ShaderEngine {
    /** Keys as this game counts them, for the shared pages. */
    static final int LEFT = 203, RIGHT = 205, UP = 200, DOWN = 208, ENTER = 28;
    private static final boolean ZINK = "zink".equals(System.getenv("GALLIUM_DRIVER"));
    /** OptiFine refuses shaders while one of these is on. What they were stays in this file until Off, for the launcher too. */
    private static final Map<String, Object> IN_THE_WAY = new TreeMap<>(Map.of("ofFastRender", false, "ofAaLevel", 0, "ofAfLevel", 1));
    private static final String CLASS = "net.optifine.shaders.Shaders";
    private static Class<?> shaders;
    private static boolean looked;
    /** OptiFine builds a pack with the next frame that shows the world, not when it is chosen. */
    private static final long NEXT_FRAME = 2_000_000_000L;
    private static long used;

    private static Class<?> shaders() {
        if (!looked) {
            looked = true;
            try { shaders = Class.forName(CLASS); }
            catch (ClassNotFoundException | LinkageError none) { shaders = null; }
        }
        return shaders;
    }

    private static Object call(String name, Object... with) throws Exception {
        for (Method method : shaders().getDeclaredMethods()) if (method.getName().equals(name) && method.getParameterCount() == with.length && fits(method, with)) {
            method.setAccessible(true);
            return method.invoke(null, with);
        }
        throw new NoSuchMethodException(name);
    }

    private static boolean fits(Method method, Object[] with) {
        for (int i = 0; i < with.length; i++) if (!method.getParameterTypes()[i].isInstance(with[i])) return false;
        return true;
    }

    private static Object field(String name) throws Exception {
        Field field = shaders().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(null);
    }

    @Override public boolean present() { return shaders() != null; }

    @Override public String version() { return "1.8.9"; }

    @Override public File gameFolder() { return Minecraft.getMinecraft().mcDataDir.getAbsoluteFile().toPath().normalize().toFile(); }

    @Override public String renderer() { return ZINK ? "zink" : System.getProperty("os.name", "").startsWith("Mac") ? "apple" : "opengl"; }

    @Override public String pack() {
        try {
            String name = ((Properties) field("shadersConfig")).getProperty("shaderPack", "OFF");
            return name.equals("OFF") || name.equals("(internal)") ? "" : name;
        } catch (Exception | LinkageError changed) { return ""; }
    }

    @Override public void use(String pack) throws Exception {
        settle(!pack.isEmpty(), pack().isEmpty());
        // What a click in OptiFine's own list does.
        call("setShaderPack", pack.isEmpty() ? "OFF" : pack);
        call("uninit");
        call("storeConfig");
        used = System.nanoTime();
        if (!pack.isEmpty() && !Boolean.TRUE.equals(field("shaderPackLoaded"))) throw new IllegalStateException("OptiFine did not load it");
    }

    /** Our own Metal draws no packs. The launcher sees the choice and takes Apple's OpenGL for the next start. */
    @Override public boolean later(String pack) throws Exception {
        if (!Boolean.getBoolean("atw.gl.on")) return false;
        settle(!pack.isEmpty(), pack().isEmpty());
        ((Properties) field("shadersConfig")).setProperty("shaderPack", pack.isEmpty() ? "OFF" : pack);
        call("storeConfig");
        if (!pack.isEmpty()) say("Shaders are on from the next start.");
        return true;
    }

    /** Fast render and the like go off for shaders and come back with Off (ShaderFiles::use does the same in the launcher). */
    private void settle(boolean on, boolean wasOff) throws Exception {
        Object settings = Minecraft.getMinecraft().gameSettings;
        Path file = gameFolder().toPath().resolve("atw-optifine-before.properties");
        Properties before = new Properties();
        if (Files.isRegularFile(file)) try (var in = Files.newBufferedReader(file, StandardCharsets.ISO_8859_1)) { before.load(in); }
        // Drawing the world at twice the size costs four times as much. Whoever wants it can turn it on again for the look.
        Field size = shaders().getField("configRenderResMul");
        String then = before.getProperty("renderResMul");
        boolean big = on && wasOff && size.getFloat(null) > 1, changed = big || !on && then != null;
        if (big) before.setProperty("renderResMul", Float.toString(size.getFloat(null)));
        if (changed) size.setFloat(null, on ? 1 : Float.parseFloat(then));
        for (Map.Entry<String, Object> each : IN_THE_WAY.entrySet()) {
            Field field = settings.getClass().getField(each.getKey());
            Object now = field.get(settings), wanted = each.getValue();
            if (on && !now.equals(wanted)) before.setProperty(each.getKey(), now.toString());
            else if (!on && before.containsKey(each.getKey())) wanted = wanted instanceof Boolean ? (Object) Boolean.valueOf(before.getProperty(each.getKey())) : Integer.valueOf(before.getProperty(each.getKey()));
            else continue;
            field.set(settings, wanted);
            changed = true;
        }
        if (!changed) return;
        if (on) try (var out = Files.newBufferedWriter(file, StandardCharsets.ISO_8859_1)) { before.store(out, null); }
        else Files.deleteIfExists(file);
        Minecraft.getMinecraft().gameSettings.saveOptions();
    }

    @Override public boolean works() {
        try {
            if (!Boolean.TRUE.equals(field("shaderPackLoaded"))) return false;
            return Boolean.TRUE.equals(field("isShaderPackInitialized")) ? !broken() : System.nanoTime() - used < NEXT_FRAME;
        }
        catch (Exception | LinkageError changed) { return false; }
    }

    /** OptiFine goes on with a stage that failed to compile and says so only in the log. The one everything needs tells. */
    private static boolean broken() throws Exception {
        Object program = call("getProgram", "gbuffers_textured");
        if (program == null) return false;
        Method id = program.getClass().getMethod("getId");
        return (Integer) id.invoke(program) == 0;
    }

    @Override public void wantRenderer(String name) { }

    @Override public void openSettings() throws Exception {
        Minecraft game = Minecraft.getMinecraft();
        for (Constructor<?> make : Class.forName("net.optifine.shaders.gui.GuiShaders").getConstructors())
            if (make.getParameterCount() == 2) { game.displayGuiScreen((GuiScreen) make.newInstance(game.currentScreen, game.gameSettings)); return; }
        throw new NoSuchMethodException("GuiShaders");
    }

    @Override public boolean inWorld() { return Minecraft.getMinecraft().theWorld != null && Minecraft.getMinecraft().thePlayer != null; }

    @Override public boolean playing() { return inWorld() && Minecraft.getMinecraft().currentScreen == null && Display.isActive(); }

    @Override public int fps() { return Minecraft.getDebugFPS(); }

    @Override public boolean leaving() {
        try {
            Field running = Minecraft.class.getDeclaredField("running");
            running.setAccessible(true);
            return !running.getBoolean(Minecraft.getMinecraft());
        } catch (ReflectiveOperationException unknown) { return false; }
    }

    @Override public void showTry() { Minecraft.getMinecraft().displayGuiScreen(new TryScreen()); }

    @Override public void closeScreen() { Minecraft.getMinecraft().displayGuiScreen(null); }

    @Override public void say(String text) { if (inWorld()) Minecraft.getMinecraft().thePlayer.addChatMessage(new ChatComponentText(text)); }
}
