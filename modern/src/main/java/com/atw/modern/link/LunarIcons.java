package com.atw.modern.link;

import com.atw.modern.Atw;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Set;
import java.util.UUID;

/**
 * Whom Lunar has an icon for: it tells every game which players around are on Lunar, and one thing in its registry answers for all of them.
 * That one is known by its shape: a method that says yes or no for a player, one that says how wide the icons are, and one that takes a set of players.
 * Lunar's own icon stays off, because ours has its place.
 */
public final class LunarIcons {
    private static MethodHandle has;
    private static boolean looked;

    private LunarIcons() {}

    /** On the game's thread. */
    public static boolean has(UUID player) {
        try {
            return has != null && (boolean) has.invoke(player);
        } catch (Throwable changed) {
            has = null;
            Atw.log("Lunar no longer says who is on Lunar: " + changed);
            return false;
        }
    }

    public static void tick() {
        if (looked || !Bridge.ready()) return;
        looked = true;
        for (String icon : new String[] {"nametagLogo", "tabLogo"}) Bridge.command("invoke", "settings", "update", "GENERAL", icon, "false", "");
        try {
            LunarMods.services(service -> {
                Method found = service == null || has != null ? null : question(service.getClass());
                if (found != null) try {
                    found.setAccessible(true);
                    has = MethodHandles.lookup().unreflect(found).bindTo(service);
                } catch (IllegalAccessException | RuntimeException closed) {
                    // Then nobody has Lunar's mark.
                }
            });
        } catch (ReflectiveOperationException | LinkageError | RuntimeException changed) {
            Atw.log("Lunar's registry is another one: " + changed);
        }
        if (has == null) Atw.log("Lunar does not say here who is on Lunar");
    }

    static Method question(Class<?> type) {
        Method question = null;
        boolean width = false, asks = false;
        for (Method method : type.getDeclaredMethods()) {
            if (Modifier.isStatic(method.getModifiers()) || !Modifier.isPublic(method.getModifiers()) || method.getParameterCount() != 1) continue;
            Class<?> takes = method.getParameterTypes()[0], gives = method.getReturnType();
            if (takes == UUID.class && gives == boolean.class) question = method;
            width |= takes == UUID.class && gives == int.class;
            asks |= takes == Set.class && gives == void.class;
        }
        return width && asks ? question : null;
    }
}
