package com.atw.modern.link;

import com.atw.modern.Atw;
import com.atw.modern.Config;
import com.atw.modern.Part;
import com.atw.modern.game.Mc;
import com.atw.optimalzone.map.MapMark;
import com.google.gson.JsonObject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.List;
import java.util.function.Function;

/**
 * Lunar's minimap mod as our map uses it: its switch, place, size and settings, and Lunar's waypoints. com.atw.start.Patch lets Lunar's
 * class ask the function we leave here instead of drawing. Everything is asked of Lunar's own objects each time, so what a server
 * switches or sets there holds here too. Lunar's names change with every build, so all but the plain ones are found by their shape.
 */
public final class LunarMap {
    public static final String ID = "MINIMAP";
    private static final String NAME = "atw.map";
    /** How many frames or how long the map stays without a word from Lunar: longer than any hitch, too short to notice when Lunar hides its HUD. */
    private static final int FRAMES = 30;
    private static final long WHILE = 400_000_000L;
    private static final Function<Object[], Object> HEAR = LunarMap::hear;

    private static boolean installed, failed;
    private static Object item;
    /** In real pixels, and how many of them one map pixel has. */
    private static float left, top, pixels;
    private static boolean editor, joined;
    private static long heard;
    private static int frames;
    /** What the map takes up, in map pixels. */
    public static float width = 128, height = 128;
    private static Waypoints waypoints;

    private LunarMap() {}

    /** Whether this Lunar has our changes, so that there is one minimap. */
    public static boolean linked() { return !failed && Boolean.getBoolean(NAME + ".lunar"); }

    /** Every tick. While our map is broken, Lunar's own is back. */
    public static void tick() {
        if (!linked()) return;
        boolean works = !Part.MINIMAP.broken();
        if (works != installed) {
            installed = works;
            if (works) System.getProperties().put(NAME, HEAR);
            else {
                System.getProperties().remove(NAME);
                again();
            }
        }
        if (!works || joined) return;
        if (Config.get().mapJoined) { joined = true; return; }
        LunarParts parts = LunarMods.direct(ID);
        if (parts == null) return;
        // With ours off and Lunar's never touched, both stay off. The rest waits for the first frame, which knows the sizes.
        if (Config.get().minimap || parts.touched()) return;
        turn(false);
        done();
    }

    private static void done() {
        joined = Config.get().mapJoined = true;
        Config.get().save();
    }

    /** Lunar's map starts from nothing: it has collected no chunk while ours worked. */
    private static void again() {
        LunarParts parts = LunarMods.direct(ID);
        if (parts != null) for (Field field : fields(parts.mod.getClass())) try {
            Object value = field.get(parts.mod);
            if (value == null || method(value.getClass(), "setup") == null || method(value.getClass(), "clear") == null) continue;
            method(value.getClass(), "setup").invoke(value);
            method(value.getClass(), "reset").invoke(value);
        } catch (ReflectiveOperationException | RuntimeException closed) {
            // It fills up as the player walks.
        }
    }

    /** From Lunar's class in every frame: its item, left, top, whether this is the HUD editor, and how wide the screen is in the units of those. Never throws. */
    private static Object hear(Object[] now) {
        try {
            item = now[0];
            float unit = Mc.mc().getWindow().getWidth() / ((Double) now[4]).floatValue(), scale = number(item, "getScale");
            if (!joined) join(unit);
            left = (Float) now[1] * scale * unit;
            top = (Float) now[2] * scale * unit;
            // Lunar's units are as large in every window. Ours grow with it, so that the map takes up as much of a small one as of a large one.
            float usual = Atw.minimap.usualPixels(), larger = usual / unit;
            pixels = scale * usual;
            editor = (Boolean) now[3];
            heard = System.nanoTime();
            frames = 0;
            return new float[] {width * larger, height * larger};
        } catch (ReflectiveOperationException | RuntimeException changed) {
            Atw.log("Lunar's minimap is another one than expected, so both stay apart: " + changed);
            failed = true;
            System.getProperties().remove(NAME);
            again();
            return null;
        }
    }

    /** Once: there were two maps, and the one the player had on keeps its place and size. With both on, ours counts, because it lay over the other. */
    private static void join(float unit) throws ReflectiveOperationException {
        Config c = Config.get();
        LunarParts parts = LunarMods.direct(ID);
        if (parts == null) return;
        if (c.minimap) {
            parts.set("scale", "1");
            parts.set("mapShape", c.mapRound ? "circle" : "square");
            parts.set("rotateWithPlayer", String.valueOf(c.mapTurns));
            // Lunar counts from the nearest corner, in its own units, and keeps two of them free there.
            float ours = Atw.minimap.usualPixels(), size = 128, wide = Mc.mc().getWindow().getWidth() / ours, high = Mc.mc().getWindow().getHeight() / ours, free = 2;
            float x = c.place().left(wide, size), y = c.place().top(high, size, com.atw.optimalzone.map.MapArt.MARGIN);
            boolean right = x + size / 2 > wide / 2, low = y + size / 2 > high / 2;
            JsonObject place = new JsonObject();
            place.addProperty("position", (low ? "bottom" : "top") + (right ? "Right" : "Left"));
            // In real pixels the distance to that edge stays what it was.
            place.addProperty("x", (right ? x + size - wide : x) * ours / unit + (right ? free : -free));
            place.addProperty("y", (low ? y + size - high : y) * ours / unit + (low ? free : -free));
            method(item.getClass(), "load", place).invoke(item, place);
        } else if (parts.value("mapWidth") instanceof Integer wide && parts.value("scale") instanceof Float scale) {
            // Lunar's had a width of its own; ours only has the scale. In this window the map stays as large as it was.
            parts.set("scale", String.valueOf(Math.max(0.5F, Math.min(1.5F, scale * wide / 8 * unit / Atw.minimap.usualPixels()))));
        }
        Atw.log("Lunar's minimap and ours are one now");
        done();
    }

    // ---- The switch, the place and the settings

    public static boolean on() {
        LunarParts parts = LunarMods.direct(ID);
        try {
            return parts != null && parts.on();
        } catch (ReflectiveOperationException gone) {
            return false;
        }
    }

    public static void turn(boolean on) {
        try {
            LunarParts parts = LunarMods.direct(ID);
            if (parts != null) parts.turn(on, parts.mod);
        } catch (ReflectiveOperationException refused) {
            Atw.log("Lunar kept its minimap as it was: " + refused.getCause());
        }
    }

    /** Once per frame: whether Lunar shows its minimap now, wherever it is. Under F3 it stops, unless its HUD is to stay there; then so does ours, without waiting. */
    public static boolean shows() { return item != null && (++frames < (Mc.debugging() ? 3 : FRAMES) || !Mc.debugging() && System.nanoTime() - heard < WHILE); }

    public static boolean editing() { return editor; }

    /** For tests. */
    public static String where() { return "linked=" + linked() + " on=" + on() + " left=" + left + " top=" + top + " pixels=" + pixels + " frames=" + frames + " since=" + (System.nanoTime() - heard) / 1000000 + "ms " + LunarMods.describe(ID); }

    public static float left() { return left; }

    public static float top() { return top; }

    public static float pixels() { return pixels; }

    public static boolean flag(String id, boolean otherwise) { return value(id) instanceof Boolean on ? on : otherwise; }

    public static boolean is(String id, String name) { return value(id) instanceof Enum<?> chosen && chosen.name().equals(name); }

    /** ARGB, or 0 while it is the one Lunar starts with. */
    public static int color(String id) {
        LunarParts parts = LunarMods.direct(ID);
        return parts != null && !parts.usual(id) && parts.value(id) instanceof Integer color ? color : 0;
    }

    private static Object value(String id) {
        LunarParts parts = LunarMods.direct(ID);
        return parts == null ? null : parts.value(id);
    }

    public static void set(String id, String value) {
        LunarParts parts = LunarMods.direct(ID);
        if (parts != null) parts.set(id, value);
    }

    /** "Day 3, 12:40", as Lunar writes it with the player's own choices, or null. */
    public static String clock() {
        LunarParts parts = LunarMods.direct(ID);
        if (parts != null) for (Field field : fields(parts.mod.getClass())) if (field.getType() == String.class) try {
            return (String) field.get(parts.mod);
        } catch (IllegalAccessException closed) {
            return null;
        }
        return null;
    }

    // ---- Waypoints

    /** Those Lunar shows in this world and dimension on this server; none while its Waypoints mod is off. */
    public static void read(List<MapMark> into) {
        into.clear();
        Waypoints from = waypoints();
        if (from != null) from.read(into);
    }

    public static boolean canAdd() { return waypoints() != null; }

    /** Lunar's page for a new waypoint at this place. */
    public static void add(double x, double y, double z) {
        LunarParts mod = LunarMods.direct("WAYPOINTS");
        try {
            // A waypoint nobody could see would be no use.
            if (mod != null && !mod.on()) mod.turn(true, mod.mod);
            waypoints().add.invoke(null, x, y, z);
        } catch (ReflectiveOperationException | RuntimeException changed) {
            Atw.log("Lunar's page for waypoints did not open: " + changed);
        }
    }

    public static void edit(MapMark mark) {
        try {
            waypoints().edit.invoke(mark.of);
        } catch (ReflectiveOperationException | RuntimeException changed) {
            Atw.log("Lunar's page for this waypoint did not open: " + changed);
        }
    }

    private static Waypoints waypoints() {
        if (waypoints != null || failed) return waypoints;
        LunarParts parts = LunarMods.direct(ID);
        if (parts == null) return null;
        try {
            for (Field field : fields(parts.mod.getClass())) if (field.get(parts.mod) instanceof List<?> list)
                for (Object maker : list) if (maker != null && maker.getClass().getGenericSuperclass() instanceof ParameterizedType of) {
                    Type[] what = of.getActualTypeArguments();
                    if (what.length == 1 && what[0] instanceof Class<?> kind && method(kind, "shouldRender") != null && method(kind, "remove") != null) return waypoints = new Waypoints(maker, kind);
                }
            throw new NoSuchMethodException("nothing lists them");
        } catch (ReflectiveOperationException | RuntimeException changed) {
            Atw.log("The map has no waypoints, because this Lunar keeps them elsewhere: " + changed);
            waypoints = Waypoints.NONE;
        }
        return waypoints;
    }

    /**
     * What puts Lunar's waypoints on its own minimap, already sorted by world, dimension, server and whether they are shown. kind is one
     * waypoint as that map sees it, and the interface around it can open Lunar's page for a new one.
     */
    private static final class Waypoints {
        static final Waypoints NONE = new Waypoints();
        private Object maker;
        private Method list, content, name, place, color, get, x, y, z, edit, add;
        private Constructor<?> middle;

        private Waypoints() {}

        Waypoints(Object maker, Class<?> kind) throws ReflectiveOperationException {
            this.maker = maker;
            for (Method m : maker.getClass().getMethods()) if (m.getParameterCount() == 3 && m.getReturnType() == List.class) list = open(m);
            middle = list.getParameterTypes()[2].getConstructor(int.class, int.class);
            name = open(kind.getMethod("getName"));
            for (Method m : kind.getMethods()) {
                if (m.getParameterCount() != 0 || Modifier.isStatic(m.getModifiers())) continue;
                Class<?> back = m.getReturnType();
                if (back == void.class && !m.getName().equals("remove")) edit = open(m);
                if (back.isPrimitive() || back == String.class) continue;
                if (method(back, "bridge$xCoord") != null) place = open(m);
                else if (method(back, "get") != null) color = open(m);
            }
            get = method(color.getReturnType(), "get");
            x = method(place.getReturnType(), "bridge$xCoord");
            y = method(place.getReturnType(), "bridge$yCoord");
            z = method(place.getReturnType(), "bridge$zCoord");
            Class<?> all = Class.forName(kind.getName().substring(0, kind.getName().lastIndexOf('$')), false, kind.getClassLoader());
            for (Method m : all.getDeclaredMethods()) if (Modifier.isStatic(m.getModifiers()) && java.util.Arrays.equals(m.getParameterTypes(), new Class<?>[] {double.class, double.class, double.class})) add = open(m);
            if (edit == null || add == null) throw new NoSuchMethodException("its pages");
        }

        void read(List<MapMark> into) {
            if (maker == null) return;
            try {
                // How far away they are does not matter: the edge of the map shows those too.
                for (Object mark : (List<?>) list.invoke(maker, Mc.mc().player, Float.MAX_VALUE, middle.newInstance(0, 0))) {
                    if (content == null) content = method(mark.getClass(), "getContent");
                    Object of = content.invoke(mark), at = place.invoke(of);
                    into.add(new MapMark(of, (String) name.invoke(of), (Integer) get.invoke(color.invoke(of)), ((Number) x.invoke(at)).doubleValue(), ((Number) y.invoke(at)).doubleValue(), ((Number) z.invoke(at)).doubleValue()));
                }
            } catch (ReflectiveOperationException | RuntimeException changed) {
                Atw.log("The map has no waypoints from now on: " + changed + (changed.getCause() == null ? "" : ", " + changed.getCause()));
                maker = null;
            }
        }
    }

    // ---- Reflection

    private static Field[] fields(Class<?> type) { return LunarParts.fields(type); }

    private static Method open(Method method) {
        method.setAccessible(true);
        return method;
    }

    private static Method method(Class<?> type, String name, Object... with) {
        for (Method each : type.getMethods()) {
            if (!each.getName().equals(name) || each.getParameterCount() != with.length || with.length == 1 && !each.getParameterTypes()[0].isInstance(with[0])) continue;
            try {
                return open(each);
            } catch (RuntimeException closed) {
                return null;
            }
        }
        return null;
    }

    private static float number(Object of, String name) throws ReflectiveOperationException {
        Method method = method(of.getClass(), name);
        if (method == null) throw new NoSuchMethodException(name);
        return ((Number) method.invoke(of)).floatValue();
    }
}
