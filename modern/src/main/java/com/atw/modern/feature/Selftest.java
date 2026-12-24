package com.atw.modern.feature;

import java.util.function.Predicate;

/** Lets the test driver (modern/src/test) join in when it was built into the jar. Does nothing otherwise. */
public final class Selftest {
    public static Predicate<Object> players = p -> false;
    /** Parts that shall fail, to see them switch themselves off. */
    public static Predicate<Object> fails = p -> false;
    /** For a test: a page that shall fail now, by its class. */
    public static void fail(Object page) {
        if (driver != null && fails.test(page.getClass().getSimpleName())) throw new IllegalStateException("made to fail");
    }

    private static Runnable driver;
    private static boolean looked;

    private Selftest() {}

    static boolean real(Object player) {
        return players.test(player);
    }

    static boolean running() {
        return driver != null;
    }

    public static void start() {
        if (looked) return;
        looked = true;
        if (System.getProperty("atw.selftest") == null) return;
        try {
            driver = (Runnable) Class.forName("com.atw.modern.test.Driver").getDeclaredConstructor().newInstance();
        } catch (ReflectiveOperationException absent) {
            driver = null;
        }
    }

    public static void tick() {
        start();
        if (driver != null) driver.run();
    }
}
