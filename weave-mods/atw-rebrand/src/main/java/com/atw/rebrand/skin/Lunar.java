package com.atw.rebrand.skin;

import com.atw.rebrand.hook.LunarNames;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Reflection on Lunar's obfuscated classes, with lookups cached. Bounds are Lunar GUI units. */
final class Lunar {
    interface Click { boolean at(float x, float y, int button); }

    private static final Map<String, Field> FIELDS = new HashMap<>();
    private static final Map<String, Method> METHODS = new HashMap<>();
    private static final Map<String, Class<?>> TYPES = new HashMap<>();
    private static final Map<String, Field[]> PARTS = new HashMap<>();

    private Lunar() {}

    static boolean is(Object target, String internalName) {
        String name = internalName.replace('/', '.');
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) if (c.getName().equals(name)) return true;
        return false;
    }

    /** A Lunar class by name, from whichever loader Lunar itself lives in. */
    static Class<?> type(Object neighbor, String internalName) {
        return TYPES.computeIfAbsent(internalName, name -> {
            try { return Class.forName(name.replace('/', '.'), true, neighbor.getClass().getClassLoader()); }
            catch (ClassNotFoundException error) { throw new IllegalStateException(error); }
        });
    }

    static Object create(Class<?> type, Object... arguments) {
        for (Constructor<?> constructor : type.getDeclaredConstructors()) if (fit(constructor.getParameterTypes(), arguments)) try {
            constructor.setAccessible(true);
            return constructor.newInstance(arguments);
        } catch (InstantiationException | IllegalAccessException error) { throw new IllegalStateException(error); }
        catch (InvocationTargetException error) { throw new IllegalStateException(error.getCause()); }
        throw new IllegalStateException("No constructor for " + type);
    }

    /** The parts of a component that have the given type, in the order Lunar declares them. */
    static Object part(Object component, String internalName, int index) {
        Class<?> wanted = type(component, internalName);
        Field[] found = PARTS.computeIfAbsent(component.getClass().getName() + '<' + internalName, ignored -> {
            List<Field> fields = new ArrayList<>();
            for (Class<?> c = component.getClass(); c != null; c = c.getSuperclass())
                for (Field field : c.getDeclaredFields()) if (field.getType() == wanted) { field.setAccessible(true); fields.add(field); }
            return fields.toArray(new Field[0]);
        });
        try { return index < found.length ? found[index].get(component) : null; }
        catch (IllegalAccessException error) { throw new IllegalStateException(error); }
    }

    static Class<?> named(Class<?> type, String internalName) {
        String name = internalName.replace('/', '.');
        for (Class<?> c = type; c != null; c = c.getSuperclass()) if (c.getName().equals(name)) return c;
        throw new IllegalStateException(type + " is not " + name);
    }

    @SuppressWarnings("unchecked")
    static <T> T get(Object target, String name) {
        try { return (T) field(target.getClass(), name).get(target); }
        catch (IllegalAccessException error) { throw new IllegalStateException(error); }
    }

    static void set(Object target, String name, Object value) {
        try { field(target.getClass(), name).set(target, value); }
        catch (IllegalAccessException error) { throw new IllegalStateException(error); }
    }

    private static Field field(Class<?> type, String name) {
        return FIELDS.computeIfAbsent(type.getName() + '.' + name, ignored -> {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) try {
                Field found = c.getDeclaredField(name);
                found.setAccessible(true);
                return found;
            } catch (NoSuchFieldException next) { }
            throw new IllegalStateException("No field " + name);
        });
    }

    /** Finds the method by name, argument count and argument fit, including private ones. */
    @SuppressWarnings("unchecked")
    static <T> T call(Object target, String name, Object... arguments) {
        Class<?> type = target instanceof Class ? (Class<?>) target : target.getClass();
        StringBuilder key = new StringBuilder(type.getName()).append('.').append(name);
        for (Object argument : arguments) key.append(',').append(argument == null ? "null" : argument.getClass().getName());
        Method method = METHODS.computeIfAbsent(key.toString(), ignored -> {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) for (Method m : c.getDeclaredMethods()) if (fits(m, name, arguments)) return open(m);
            for (Method m : type.getMethods()) if (fits(m, name, arguments)) return open(m);
            throw new IllegalStateException("No method " + name + " in " + type);
        });
        try { return (T) method.invoke(target instanceof Class ? null : target, arguments); }
        catch (IllegalAccessException error) { throw new IllegalStateException(error); }
        catch (InvocationTargetException error) { throw new IllegalStateException(error.getCause()); }
    }

    private static Method open(Method method) { method.setAccessible(true); return method; }

    private static boolean fits(Method method, String name, Object[] arguments) {
        return method.getName().equals(name) && fit(method.getParameterTypes(), arguments);
    }

    private static boolean fit(Class<?>[] types, Object[] arguments) {
        if (types.length != arguments.length) return false;
        for (int i = 0; i < types.length; i++) {
            Object value = arguments[i];
            Class<?> type = types[i] == float.class ? Float.class : types[i] == int.class ? Integer.class : types[i] == boolean.class ? Boolean.class : types[i] == long.class ? Long.class : types[i];
            if (value == null ? types[i].isPrimitive() : !type.isInstance(value)) return false;
        }
        return true;
    }

    static void bounds(Object component, float x, float y, float width, float height) {
        call(component, LunarNames.SET_BOUNDS, x, y, width, height);
    }

    static float x(Object component) { return get(component, "x"); }

    static float y(Object component) { return get(component, "y"); }

    static float width(Object component) { return get(component, "width"); }

    static float height(Object component) { return get(component, "height"); }

    static void show(Object component, BooleanSupplier when) {
        if (component != null) call(component, LunarNames.TOOLTIP, when);
    }

    static void hide(Object component) { show(component, () -> false); }

    static void tooltip(Object component, String text) {
        if (component != null) call(component, LunarNames.TOOLTIP, text, new Object[0]);
    }

    /** What a click on the component does now, or null. */
    static Click click(Object component) {
        Object handler = get(component, LunarNames.CLICK);
        return handler == null ? null : (x, y, button) -> Lunar.<Boolean>call(handler, "accept", x, y, button);
    }

    /** True once {@link #onClick} has been used on it. */
    static boolean clickIsOurs(Object component) {
        Object handler = get(component, LunarNames.CLICK);
        return handler != null && Proxy.isProxyClass(handler.getClass());
    }

    static void onClick(Object component, Click click) { handler(component, LunarNames.SET_CLICK, click); }

    static void onRelease(Object component, Click click) { handler(component, LunarNames.SET_RELEASE, click); }

    private static void handler(Object component, String setter, Click click) {
        Class<?> base = named(component.getClass(), LunarNames.COMPONENT);
        for (Method method : base.getDeclaredMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (!method.getName().equals(setter) || types.length != 1 || !types[0].isInterface() || types[0] == BooleanSupplier.class) continue;
            Object handler = Proxy.newProxyInstance(types[0].getClassLoader(), types, (self, called, args) ->
                    called.getDeclaringClass() != Object.class ? click.at((float) args[0], (float) args[1], (int) args[2])
                            : called.getName().equals("equals") ? (Object) (self == args[0])
                            : called.getName().equals("hashCode") ? (Object) System.identityHashCode(self) : "ATW click");
            try { method.invoke(component, handler); return; }
            catch (ReflectiveOperationException error) { throw new IllegalStateException(error); }
        }
        throw new IllegalStateException("No click handler in " + base + " " + Arrays.toString(base.getDeclaredMethods()));
    }
}
