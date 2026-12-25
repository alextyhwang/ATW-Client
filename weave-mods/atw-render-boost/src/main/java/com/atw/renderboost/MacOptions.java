package com.atw.renderboost;

import java.util.Arrays;
import java.util.Locale;

/**
 * What makes 1.8.9 faster on Macs, where it draws with Apple's OpenGL 2.1. All of it is on. -Datw.mac.fast=false switches it off, and names with commas leave only those on.
 * <ul><li>players: Overlay's and our faster paths, as on Zink</li><li>update: LWJGL tells OpenGL about its window only when that changed ({@link MacFrames})</li>
 * <li>regions: OptiFine's Render Regions without ARB_copy_buffer</li></ul>
 * Measured with scripts/mac/classic_measure.py; the numbers are in docs/PERFORMANCE.md.
 */
public final class MacOptions {
    static final String DEFAULT = "true";
    private static final String[] ALL = {"players", "update", "regions"};

    private MacOptions() {}

    public static boolean mac() { return mac(System.getProperty("os.name", "")); }

    static boolean mac(String system) { return system.toLowerCase(Locale.ROOT).startsWith("mac"); }

    public static boolean on(String name) { return mac() && on(name, System.getProperty("atw.mac.fast", DEFAULT)); }

    static boolean on(String name, String wanted) {
        return "true".equals(wanted) ? Arrays.asList(ALL).contains(name) : Arrays.asList(wanted.split(",")).contains(name);
    }
}
