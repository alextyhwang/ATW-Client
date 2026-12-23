package com.atw.modern.link;

import com.atw.modern.Atw;
import com.atw.modern.game.Mc;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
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
    private static volatile boolean adding;

    private LunarAccounts() {}

    static boolean adding() {
        return adding;
    }

    /**
     * Adding needs Lunar's launcher too, so ours signs in and writes the account into Lunar's file.
     * Lunar's manager then reads that file again, as at the start: it keeps the accounts it has.
     */
    static boolean add() {
        String launcher = System.getProperty("atw.launcher");
        if (launcher == null || System.getProperty("atw.lunar.registry") == null) return false;
        if (adding) return true;
        adding = true;
        Thread thread = new Thread(() -> {
            try {
                Process asked = new ProcessBuilder(launcher, "--sign-in", "--from-game").redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
                if (asked.waitFor() == 0) Mc.mc().execute(LunarAccounts::readAgain);
            } catch (Exception | LinkageError unavailable) {
                Atw.log("The sign-in window could not be opened: " + unavailable.getClass().getSimpleName());
            } finally {
                adding = false;
            }
        }, "ATW sign-in");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    private static void readAgain() {
        with((service, choose) -> {
            for (Method m : service.getClass().getMethods()) {
                if (m.getParameterCount() != 0 || m.getReturnType() != File.class) continue;
                File file = (File) m.invoke(service);
                if (file == null || !file.getName().equals("accounts.json") || !file.isFile()) continue;
                JsonObject saved = new JsonParser().parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
                service.getClass().getMethod("load", JsonObject.class).invoke(service, saved);
                JsonObject added = saved.getAsJsonObject("accounts").getAsJsonObject(saved.get("activeAccountLocalId").getAsString());
                return use(service, choose, added.getAsJsonObject("minecraftProfile").get("id").getAsString());
            }
            return false;
        });
    }

    /** False if Lunar has changed and this is no longer possible. */
    static boolean switchTo(String uuid) {
        return with((service, choose) -> use(service, choose, uuid));
    }

    private interface Step {
        boolean run(Object service, Method choose) throws ReflectiveOperationException, java.io.IOException;
    }

    private static boolean use(Object service, Method choose, String uuid) throws ReflectiveOperationException {
        Object account = account(service, choose.getParameterTypes()[0], uuid.replace("-", ""));
        if (account == null) return false;
        choose.invoke(service, account, true);
        Bridge.command("accounts");
        return true;
    }

    private static boolean with(Step step) {
        String registry = System.getProperty("atw.lunar.registry");
        if (registry == null) return false;
        try {
            List<Object> services = new ArrayList<>();
            Class.forName(registry).getMethod("forEach", Consumer.class).invoke(null, (Consumer<Object>) services::add);
            for (Object service : services) {
                Method choose = service == null ? null : choose(service.getClass());
                if (choose != null) return step.run(service, choose);
            }
        } catch (InvocationTargetException refused) {
            Atw.log("Lunar did not take the account: " + refused.getCause().getClass().getName());
        } catch (ReflectiveOperationException | java.io.IOException | RuntimeException | LinkageError changed) {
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
