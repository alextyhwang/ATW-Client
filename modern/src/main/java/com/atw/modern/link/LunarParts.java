package com.atw.modern.link;

import com.google.gson.JsonPrimitive;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The switch and the settings inside one of Lunar's mods. Lunar scrambles most names, but not those
 * that belong to these two: setEnabled and isEnabled on the switch, getId, getChildren, get, isDefault
 * and reset on a setting. So they are looked for by those names among the parts of the mod.
 */
final class LunarParts {
    private static final int DEEPEST = 4, MOST = 3000;
    private static final Map<Class<?>, Field[]> FIELDS = new HashMap<>();
    private final Map<String, Object> settings = new HashMap<>();
    /** Mods held by this one, such as the four kinds of crosshair. Lunar's registry does not list them. */
    final Map<String, Object> inner = new HashMap<>();
    private Object knob;
    final Object mod;

    private record Step(Object thing, int depth) {}

    LunarParts(Object mod) {
        this.mod = mod;
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Step> left = new ArrayDeque<>();
        left.add(new Step(mod, 0));
        while (!left.isEmpty() && seen.size() < MOST) {
            Step step = left.poll();
            Object thing = step.thing;
            if (thing == null || !seen.add(thing)) continue;
            if (thing instanceof Map<?, ?> || thing instanceof Collection<?>) {
                try {
                    for (Object value : thing instanceof Map<?, ?> ? ((Map<?, ?>) thing).values() : (Collection<?>) thing) left.add(new Step(value, step.depth));
                } catch (RuntimeException closed) {
                    // Some of Lunar's lists only open for Lunar.
                }
                continue;
            }
            if (thing.getClass().isArray()) {
                if (!thing.getClass().getComponentType().isPrimitive()) for (int i = 0; i < Array.getLength(thing); i++) left.add(new Step(Array.get(thing, i), step.depth));
                continue;
            }
            Class<?> type = thing.getClass();
            if (thing != mod && has(type, "updateEnabled")) { // another mod
                try {
                    if (has(type, "getId") && call(thing, "getId") instanceof String id) inner.putIfAbsent(id, thing);
                } catch (ReflectiveOperationException | RuntimeException unusual) {
                    // Changed through the page then.
                }
                continue;
            }
            if (setting(type)) {
                keep(thing);
                continue;
            }
            if (knob == null && has(type, "setEnabled", boolean.class) && has(type, "isEnabled")) knob = thing;
            if (step.depth >= DEEPEST || !type.getName().startsWith("com.moonsworth.lunar.client.")) continue;
            for (Field field : fields(type)) if (field.getType() != String.class) try {
                left.add(new Step(field.get(thing), step.depth + 1));
            } catch (IllegalAccessException closed) {
                // Not needed then.
            }
        }
    }

    static Field[] fields(Class<?> type) {
        return FIELDS.computeIfAbsent(type, t -> {
            java.util.List<Field> out = new java.util.ArrayList<>();
            for (Class<?> c = t; c != null && c != Object.class; c = c.getSuperclass()) for (Field field : c.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.getType().isPrimitive()) continue;
                try {
                    field.setAccessible(true);
                    out.add(field);
                } catch (RuntimeException closed) {
                    // A module that does not open itself holds nothing of Lunar's.
                }
            }
            return out.toArray(new Field[0]);
        });
    }

    private static boolean has(Class<?> type, String name, Class<?>... takes) {
        try {
            type.getMethod(name, takes);
            return true;
        } catch (NoSuchMethodException no) {
            return false;
        }
    }

    private static boolean setting(Class<?> type) {
        return has(type, "getId") && has(type, "getChildren") && has(type, "getDefaultValue") && has(type, "isDefault") && has(type, "reset");
    }

    private void keep(Object setting) {
        try {
            String id = (String) call(setting, "getId");
            if (settings.putIfAbsent(id, setting) != null) return;
            for (Object child : (Collection<?>) call(setting, "getChildren")) keep(child);
        } catch (ReflectiveOperationException | RuntimeException unusual) {
            // Shown, but only changed through the page.
        }
    }

    /** The minimap asks several times a second, and looking a method up takes longer than calling it. */
    private static final java.util.Map<Class<?>, java.util.Map<String, Method>> METHODS = new java.util.concurrent.ConcurrentHashMap<>();

    private static Object call(Object target, String name) throws ReflectiveOperationException {
        java.util.Map<String, Method> known = METHODS.computeIfAbsent(target.getClass(), ignored -> new java.util.concurrent.ConcurrentHashMap<>());
        Method method = known.get(name);
        if (method == null) {
            method = target.getClass().getMethod(name);
            method.setAccessible(true);
            known.put(name, method);
        }
        return method.invoke(target);
    }

    Object value(String id) {
        Object setting = settings.get(id);
        try {
            return setting == null ? null : call(setting, "get");
        } catch (ReflectiveOperationException | RuntimeException unusual) {
            return null;
        }
    }

    /** Whether this setting is as Lunar starts with it. */
    boolean usual(String id) {
        Object setting = settings.get(id);
        try {
            return setting == null || (Boolean) call(setting, "isDefault");
        } catch (ReflectiveOperationException | RuntimeException unusual) {
            return true;
        }
    }

    /** Whether the player has ever changed one of its settings. */
    boolean touched() {
        for (String id : settings.keySet()) if (!usual(id)) return true;
        return false;
    }

    boolean switchable() {
        return knob != null;
    }

    boolean on() throws ReflectiveOperationException {
        return (Boolean) call(knob, "isEnabled");
    }

    void turn(boolean on, Object mod) throws ReflectiveOperationException {
        Method method = knob.getClass().getMethod("setEnabled", boolean.class);
        method.setAccessible(true);
        method.invoke(knob, on);
        call(mod, "updateEnabled");
    }

    /** False when Lunar has no such setting here. text is what the page would send. */
    boolean set(String id, String text) {
        Object setting = settings.get(id);
        if (setting == null) return false;
        try {
            Object was = call(setting, "get");
            if (text.startsWith("#") && was instanceof Integer) text = String.valueOf((int) Long.parseLong(text.substring(1), 16));
            Object next = was instanceof Boolean ? (Object) Boolean.valueOf(text) : was instanceof Integer ? (Object) (int) Math.round(Double.parseDouble(text))
                    : was instanceof Float ? (Object) Float.valueOf(text) : was instanceof Double ? (Object) Double.valueOf(text) : was instanceof Long ? (Object) Math.round(Double.parseDouble(text)) : was instanceof String ? text : was instanceof Enum<?> chosen ? named(chosen, text) : null;
            if (next == null) return false;
            for (Method method : setting.getClass().getMethods()) if (method.getName().equals("update") && method.getParameterCount() == 1) {
                method.setAccessible(true);
                method.invoke(setting, next);
                return next.equals(call(setting, "get"));
            }
        } catch (ReflectiveOperationException | RuntimeException refused) {
            com.atw.modern.Atw.log("Lunar kept " + id + " as it was: " + (refused.getCause() == null ? refused : refused.getCause()));
        }
        return false;
    }

    /** One of the choices, by the id Lunar's page and its files use. */
    private static Object named(Enum<?> one, String id) throws ReflectiveOperationException {
        for (Object each : one.getDeclaringClass().getEnumConstants()) if (has(each.getClass(), "id") && id.equalsIgnoreCase((String) call(each, "id"))) return each;
        return null;
    }

    /** What Lunar has now, over what its page last said: the page's copy of mod settings is often old. */
    void refresh(LunarMods.Option option) {
        Object setting = settings.get(option.id);
        if (setting != null) try {
            Object value = call(setting, "get");
            if (value instanceof Boolean) option.value = new JsonPrimitive((Boolean) value);
            else if (value instanceof Integer && option.type.equals("color_picker")) option.value = new JsonPrimitive(String.format("#%08x", (Integer) value));
            else if (value instanceof Number) option.value = new JsonPrimitive((Number) value);
            else if (value instanceof String) option.value = new JsonPrimitive((String) value);
            else if (value instanceof Enum<?> && option.type.equals("keybind")) option.value = new JsonPrimitive(((Enum<?>) value).name().replace("KEY_", ""));
            else if (value instanceof Enum<?>) for (LunarMods.Choice choice : option.choices) if (choice.id.equalsIgnoreCase(value.toString()) || choice.id.replace("_", "").equalsIgnoreCase(((Enum<?>) value).name().replace("_", ""))) option.value = new JsonPrimitive(choice.id);
            option.plain = (Boolean) call(setting, "isDefault");
            option.hidden = (Boolean) call(setting, "isHidden");
        } catch (ReflectiveOperationException | RuntimeException unusual) {
            // The page's word stands.
        }
        for (LunarMods.Option child : option.children) refresh(child);
    }

    boolean reset(String id) {
        try {
            if (!settings.containsKey(id)) return false;
            call(settings.get(id), "reset");
            return true;
        } catch (ReflectiveOperationException | RuntimeException refused) {
            return false;
        }
    }

    @Override
    public String toString() {
        StringBuilder out = new StringBuilder("switch " + switchable());
        for (Map.Entry<String, Object> each : settings.entrySet()) try {
            Object value = call(each.getValue(), "get");
            out.append("; ").append(each.getKey()).append(" = ").append(value == null ? "null" : value.getClass().getSimpleName() + " " + value).append(" / ").append(call(each.getValue(), "getValueAsString"));
        } catch (ReflectiveOperationException | RuntimeException unusual) {
            out.append("; ").append(each.getKey()).append(" ? ").append(unusual);
        }
        return out.toString();
    }
}
