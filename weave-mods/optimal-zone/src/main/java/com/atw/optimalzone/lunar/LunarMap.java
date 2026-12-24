package com.atw.optimalzone.lunar;

import static com.atw.optimalzone.lunar.LunarNames.*;

import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.map.MapMark;
import com.google.gson.JsonObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;

/**
 * Lunar's minimap mod as our map uses it: its switch, place, size and settings, and Lunar's waypoints. Everything is asked of Lunar's own
 * objects each time, so what a server switches or sets there holds here too.
 */
public final class LunarMap {
    /** Draws the map with its upper left corner at the given place. */
    public interface Painter { void paint(float left, float top, boolean preview); }

    /** What a profile holds about the minimap, before Lunar reads it. */
    public interface Reader { void read(JsonObject saved); }

    private static final Map<String, Object> SETTINGS = new HashMap<>();
    private static final Map<String, Method> METHODS = new HashMap<>();
    private static Object mod, waypointMod;
    private static Painter painter;
    private static Reader reader;
    private static BooleanSupplier works = () -> false;
    private static JsonObject read;

    private LunarMap() {}

    public static void use(Painter paint, Reader profiles, BooleanSupplier working) {
        painter = paint;
        reader = profiles;
        works = working;
    }

    // ---- What Lunar's class calls, see LunarMapHook

    public static void made(Object map) { mod = map; }

    /** Whether our map takes the place of Lunar's. */
    public static boolean live() { return painter != null && works.getAsBoolean(); }

    public static boolean draw(float left, float top, boolean preview) {
        if (!live()) return false;
        painter.paint(left, top, preview);
        return true;
    }

    public static void loading(JsonObject saved) {
        if (saved == null || reader == null) return;
        read = saved;
        try { reader.read(saved); }
        catch (RuntimeException unusual) { OptimalZoneMod.log("A profile's minimap stays as it is: " + unusual); }
    }

    // ---- The mod

    public static boolean linked() { return mod != null; }

    public static boolean on() { return Boolean.TRUE.equals(ask(mod, "isEnabled")); }

    public static void turn(boolean on) {
        if (mod == null) return;
        call(mod, "setEnabled", on);
        save();
    }

    /** A server decides about the switch. */
    public static boolean locked() { return ask(mod, LOCKED) instanceof Optional<?> by && by.isPresent(); }

    public static void size(float width, float height) { if (mod != null) call(mod, SET_SIZE, width, height); }

    /** Lunar writes its profile when its menu closes; this is for changes without one. */
    public static void save() { ask(ask(client(), ALL_MODS), SAVE); }

    /** What the profile says, once more with changes. */
    public static void load(JsonObject saved) { call(mod, "load", saved); }

    public static JsonObject read() { return read == null ? new JsonObject() : read; }

    private static Object client() { return mod == null ? null : field(mod, CLIENT); }

    // ---- Its settings, by Lunar's own ids

    private static Object setting(Object of, String id) {
        return SETTINGS.computeIfAbsent((of == mod ? "" : "waypoints.") + id, key -> {
            for (Class<?> c = of.getClass(); c != Object.class; c = c.getSuperclass())
                for (Field field : c.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers()) || !field.getType().getName().startsWith("com.moonsworth.lunar.client.")) continue;
                    try {
                        field.setAccessible(true);
                        Object value = field.get(of);
                        if (value != null && method(value.getClass(), "isDefault") != null && id.equals(call(value, "getId"))) return value;
                    } catch (IllegalAccessException closed) { /* Not one of the settings then. */ }
                }
            throw new IllegalStateException("Lunar's minimap has no " + id);
        });
    }

    public static Object get(String id) { return mod == null ? null : call(setting(mod, id), "get"); }

    public static boolean flag(String id, boolean otherwise) { return get(id) instanceof Boolean on ? on : otherwise; }

    public static boolean round() { return get("mapShape") instanceof Enum<?> shape && shape.name().equals("CIRCLE"); }

    /** ARGB, or 0 while it is the one Lunar starts with. */
    public static int color(String id) {
        Object setting = mod == null ? null : setting(mod, id);
        return setting == null || Boolean.TRUE.equals(call(setting, "isDefault")) || !(call(setting, "get") instanceof Integer color) ? 0 : color;
    }

    public static void set(String id, Object value) {
        if (mod == null) return;
        if (value instanceof Integer) call(setting(mod, id), SET, value);
        else call(setting(mod, id), READ, value.toString());
        save();
    }

    public static void reset(String id) {
        if (mod == null) return;
        call(setting(mod, id), "reset");
        save();
    }

    // ---- Waypoints

    private static Object waypoints() {
        if (waypointMod == null && ask(ask(client(), ALL_MODS), ITEMS) instanceof Collection<?> mods)
            for (Object each : mods) if ("WAYPOINTS".equals(ask(each, "getId"))) waypointMod = each;
        return waypointMod;
    }

    public static boolean waypointsOn() { return Boolean.TRUE.equals(ask(waypoints(), "isEnabled")); }

    /** Those Lunar shows in this world and dimension on this server; none while its Waypoints mod is off. */
    public static void read(List<MapMark> into) {
        into.clear();
        if (!waypointsOn() || !(ask(ask(client(), WAYPOINTS), ITEMS) instanceof Collection<?> all)) return;
        for (Object each : all) {
            if (!Boolean.TRUE.equals(call(each, "isVisible")) || !Boolean.TRUE.equals(call(each, HERE))) continue;
            Object place = call(each, PLACE);
            into.add(new MapMark(each, (String) call(each, "getName"), (Integer) call(call(each, COLOR), "get"),
                    (Double) call(place, "bridge$xCoord"), (Double) call(place, "bridge$yCoord"), (Double) call(place, "bridge$zCoord")));
        }
    }

    /** Lunar's window for a new waypoint at this place. Afterwards the screen that is open now comes back. */
    public static void add(double x, double y, double z) {
        // A waypoint nobody could see would be no use.
        if (!waypointsOn()) call(waypoints(), "setEnabled", true);
        if (waypointsOn()) editor(x, y, z);
    }

    public static void edit(MapMark mark) { editor(mark.of); }

    private static void editor(Object... of) {
        try {
            ClassLoader loader = mod.getClass().getClassLoader();
            for (Constructor<?> make : Class.forName(EDITOR.replace('/', '.'), true, loader).getDeclaredConstructors()) {
                Class<?>[] takes = make.getParameterTypes();
                if (takes.length != 1 + of.length || !takes[0].isInstance(Minecraft.getMinecraft().currentScreen) || of.length == 1 && !takes[1].isInstance(of[0])) continue;
                Object[] with = new Object[takes.length];
                with[0] = Minecraft.getMinecraft().currentScreen;
                System.arraycopy(of, 0, with, 1, of.length);
                make.setAccessible(true);
                Object screen = make.newInstance(with), maker = Class.forName(SCREENS.replace('/', '.'), true, loader).getMethod(SCREEN_MAKER).invoke(null);
                Minecraft.getMinecraft().displayGuiScreen((GuiScreen) call(maker, MAKE_SCREEN, screen));
                return;
            }
            throw new IllegalStateException("no such window");
        } catch (ReflectiveOperationException | ClassCastException changed) { throw new IllegalStateException("Lunar's waypoint window did not open", changed); }
    }

    /** M shows and hides Lunar's waypoints unless the player has chosen another key. Our big map had that key first. */
    public static void freeKey(String name) {
        Object toggle = waypoints() == null ? null : setting(waypoints(), "toggleWaypoints");
        if (toggle == null || !Boolean.TRUE.equals(call(toggle, "isDefault")) || !String.valueOf(call(toggle, "get")).equals(name)) return;
        call(toggle, READ, "KEY_NONE");
        save();
    }

    // ---- Reflection

    private static Object field(Object of, String name) {
        for (Class<?> c = of.getClass(); c != null; c = c.getSuperclass()) try {
            Field field = c.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(of);
        } catch (NoSuchFieldException above) { /* Declared further up. */ }
        catch (IllegalAccessException closed) { break; }
        throw new IllegalStateException("No field " + name);
    }

    /** The question without its answer where there is nobody to ask. */
    private static Object ask(Object of, String name) { return of == null ? null : call(of, name); }

    private static Object call(Object of, String name, Object... with) {
        Method method = method(of.getClass(), name, with);
        if (method == null) throw new IllegalStateException("No method " + name + " in " + of.getClass());
        try { return method.invoke(of, with); }
        catch (IllegalAccessException closed) { throw new IllegalStateException(closed); }
        catch (InvocationTargetException failed) { throw new IllegalStateException(name + " failed", failed.getCause()); }
    }

    private static Method method(Class<?> type, String name, Object... with) {
        StringBuilder key = new StringBuilder(type.getName()).append('.').append(name);
        for (Object each : with) key.append(',').append(each.getClass().getName());
        if (METHODS.containsKey(key.toString())) return METHODS.get(key.toString());
        Method found = null;
        for (Method each : type.getMethods()) {
            // A bridge method says Object where the real one says what it is.
            if (!each.getName().equals(name) || !fits(each.getParameterTypes(), with) || found != null && each.isBridge()) continue;
            found = each;
        }
        if (found != null) found.setAccessible(true);
        METHODS.put(key.toString(), found);
        return found;
    }

    private static boolean fits(Class<?>[] takes, Object[] with) {
        if (takes.length != with.length) return false;
        for (int i = 0; i < takes.length; i++) {
            Class<?> type = takes[i] == float.class ? Float.class : takes[i] == boolean.class ? Boolean.class : takes[i] == double.class ? Double.class : takes[i] == int.class ? Integer.class : takes[i];
            if (!type.isInstance(with[i])) return false;
        }
        return true;
    }
}
