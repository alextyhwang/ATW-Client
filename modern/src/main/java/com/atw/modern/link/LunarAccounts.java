package com.atw.modern.link;

import com.atw.modern.Atw;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Switching accounts. Lunar's page asks Lunar's own launcher to renew an account before it switches,
 * and gives up without one. Our launcher has renewed them already (src/auth/othersessions.h), so this
 * takes the step after that: Lunar's account manager makes the account the session and saves the choice.
 * The manager is the one service with a method for (account, save); accounts keep their readable names.
 */
final class LunarAccounts {
    private LunarAccounts() {}

    /** False if Lunar has changed and this is no longer possible. */
    static boolean switchTo(String uuid) {
        String registry = System.getProperty("atw.lunar.registry");
        if (registry == null) return false;
        try {
            List<Object> services = new ArrayList<>();
            Class.forName(registry).getMethod("forEach", Consumer.class).invoke(null, (Consumer<Object>) services::add);
            for (Object service : services) {
                Method choose = service == null ? null : choose(service.getClass());
                if (choose == null) continue;
                Object account = account(service, choose.getParameterTypes()[0], uuid.replace("-", ""));
                if (account == null) return false;
                choose.invoke(service, account, true);
                Bridge.command("accounts");
                return true;
            }
        } catch (InvocationTargetException refused) {
            Atw.log("Lunar did not switch the account: " + refused.getCause().getClass().getName());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError changed) {
            Atw.log("Lunar's accounts are out of reach: " + changed.getClass().getName());
        }
        return false;
    }

    private static Method choose(Class<?> service) {
        Method found = null;
        for (Method m : service.getMethods()) {
            Class<?>[] takes = m.getParameterTypes();
            if (m.getReturnType() != void.class || takes.length != 2 || takes[1] != boolean.class || !isAccount(takes[0])) continue;
            if (found != null) return null;
            found = m;
        }
        return found;
    }

    private static boolean isAccount(Class<?> type) {
        try {
            return type.getMethod("getAccessToken").getReturnType() == String.class && type.getMethod("getUsername").getReturnType() == String.class && type.getMethod("provide") != null;
        } catch (NoSuchMethodException other) {
            return false;
        }
    }

    private static Object account(Object service, Class<?> type, String uuid) throws ReflectiveOperationException {
        for (Method m : service.getClass().getMethods()) {
            if (m.getParameterCount() != 0 || !Map.class.isAssignableFrom(m.getReturnType())) continue;
            for (Object each : ((Map<?, ?>) m.invoke(service)).values()) {
                if (!type.isInstance(each)) break;
                String about = String.valueOf(type.getMethod("provide").invoke(each));
                if (about.replace("-", "").contains("\"" + uuid + "\"") && type.getMethod("getAccessToken").invoke(each) != null) return each;
            }
        }
        return null;
    }
}
