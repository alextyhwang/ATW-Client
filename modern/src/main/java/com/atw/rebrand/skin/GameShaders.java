package com.atw.rebrand.skin;

import com.atw.modern.game.Mc;
import java.io.File;
import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.client.gui.screens.Screen;

/** Iris, by reflection: its classes for choosing a pack have been the same since 1.16.5, but moved to another package. */
final class GameShaders implements ShaderEngine {
    /** Keys as this game counts them, for the shared pages. */
    static final int LEFT = 263, RIGHT = 262, UP = 265, DOWN = 264, ENTER = 257;
    private static Class<?> iris;
    private static boolean looked;

    private static Class<?> iris() {
        if (!looked) {
            looked = true;
            for (String name : new String[]{"net.irisshaders.iris.Iris", "net.coderbot.iris.Iris"}) try {
                iris = Class.forName(name);
                break;
            } catch (ClassNotFoundException | LinkageError other) {
                // The other package, or no Iris.
            }
        }
        return iris;
    }

    /** Asked for in every tick, and Java looks through all of a class for each. */
    private static final java.util.Map<String, Method> METHODS = new java.util.concurrent.ConcurrentHashMap<>();

    private static Method method(Class<?> in, String name, Class<?>... types) throws ReflectiveOperationException {
        String key = in.getName() + '.' + name + (types.length == 0 ? "" : types[0].getName());
        Method known = METHODS.get(key);
        if (known == null) METHODS.put(key, known = in.getMethod(name, types));
        return known;
    }

    private static Object ask(String name) throws ReflectiveOperationException { return method(iris(), name).invoke(null); }

    private static Object call(Object on, String name, Class<?> type, Object with) throws ReflectiveOperationException {
        Method method = type == null ? method(on.getClass(), name) : method(on.getClass(), name, type);
        return type == null ? method.invoke(on) : method.invoke(on, with);
    }

    /** Also while Iris only waits because the game is drawn with Metal: the page then offers OpenGL. */
    @Override public boolean present() { return iris() != null || renderer().equals("metal") && waits(); }

    /** The launcher holds Iris back beside a renderer it does not know. One the player switched off is on the list. */
    private boolean waits() {
        java.nio.file.Path mods = gameFolder().toPath().resolve("mods");
        try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.list(mods)) {
            java.nio.file.Path list = mods.resolve("atw-off.txt");
            java.util.List<String> off = java.nio.file.Files.exists(list) ? java.nio.file.Files.readAllLines(list) : java.util.List.of();
            return files.map(file -> file.getFileName().toString()).anyMatch(name -> name.startsWith("iris") && name.endsWith(".jar.disabled") && !off.contains(name.substring(0, name.length() - 9)));
        } catch (java.io.IOException unreadable) { return false; }
    }

    @Override public String version() { return MainMenu.version(); }

    @Override public File gameFolder() { return Mc.mc().gameDirectory.getAbsoluteFile().toPath().normalize().toFile(); }

    @Override public String renderer() {
        boolean mac = System.getProperty("os.name", "").startsWith("Mac");
        //#if MC >= 260200
        String name = com.mojang.blaze3d.systems.RenderSystem.getDevice().getDeviceInfo().backendName();
        if (name.equals("Vulkan")) return "vulkan";
        if (name.equals("Metal")) return "metal";
        //#endif
        return mac ? "apple" : "opengl";
    }

    @Override public String pack() {
        if (iris() == null) return "";
        try {
            Object config = ask("getIrisConfig");
            if (config == null || !(Boolean) call(config, "areShadersEnabled", null, null)) return "";
            return (String) ((Optional<?>) call(config, "getShaderPackName", null, null)).map(Object::toString).orElse("");
        } catch (ReflectiveOperationException changed) { return ""; }
    }

    @Override public void use(String pack) throws Exception {
        Object config = ask("getIrisConfig");
        if (!pack.isEmpty()) call(config, "setShaderPackName", String.class, pack);
        call(config, "setShadersEnabled", boolean.class, !pack.isEmpty());
        call(config, "save", null, null);
        ask("reload");
        // A file that is no shader pack leaves nothing behind but a line in the log.
        if (!pack.isEmpty() && ((Optional<?>) ask("getCurrentPack")).isEmpty()) throw new IllegalStateException("Iris did not load it");
    }

    @Override public boolean works() {
        try { return ((Optional<?>) ask("getCurrentPack")).isPresent() && !(Boolean) ask("isFallback"); }
        catch (ReflectiveOperationException changed) { return true; }
    }

    @Override public void wantRenderer(String name) {
        //#if MC >= 260200
        // A renderer that is a mod takes over where the choice is left to the game.
        Mc.mc().options.preferredGraphicsBackend().set(name.equals("vulkan") ? net.minecraft.client.PreferredGraphicsApi.VULKAN
                : name.equals("metal") ? net.minecraft.client.PreferredGraphicsApi.DEFAULT : net.minecraft.client.PreferredGraphicsApi.OPENGL);
        Mc.mc().options.save();
        //#endif
    }

    @Override public void openSettings() throws Exception {
        Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
        com.atw.modern.menu.Menus.openAsked((Screen) api.getMethod("openMainIrisScreenObj", Object.class).invoke(api.getMethod("getInstance").invoke(null), Mc.screen()));
    }

    @Override public boolean inWorld() { return Mc.mc().level != null && Mc.mc().player != null; }

    @Override public boolean playing() { return inWorld() && Mc.screen() == null && Mc.mc().isWindowActive(); }

    @Override public int fps() {
        //#if MC >= 11903
        return Mc.mc().getFps();
        //#else
        try { return Integer.parseInt(Mc.mc().fpsString.split(" ")[0]); }
        catch (RuntimeException unusual) { return 999; }
        //#endif
    }

    @Override public boolean leaving() { return !Mc.mc().isRunning(); }

    @Override public void showTry() { Mc.open(new TryScreen()); }

    @Override public void closeScreen() { Mc.open(null); }

    @Override public void say(String text) { Mc.say(text); }
}
