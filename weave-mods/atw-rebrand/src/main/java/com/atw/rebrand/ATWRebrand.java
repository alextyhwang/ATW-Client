/*
 * Decompiled with CFR 0.152.
 *
 * Could not load the following classes:
 *  net.weavemc.api.ModInitializer
 */
package com.atw.rebrand;

import net.weavemc.api.ModInitializer;

public class ATWRebrand
implements ModInitializer {
    public static final String NAME = "ATW Client";
    public static final String LOG_PREFIX = "[ATW Rebrand] ";

    public void preInit(java.lang.instrument.Instrumentation instrumentation) {
        ATWRebrand.log("Using packaged ATW Client branding.");
        com.atw.rebrand.skin.Pictures.ahead();
    }

    @Override public void init() {
        net.weavemc.api.event.EventBus.subscribe(net.weavemc.api.event.TickEvent.Post.class, event -> { if (!begun) begin(); com.atw.rebrand.skin.Shaders.tick(); title(); com.atw.rebrand.skin.PauseMenu.tick(); com.atw.rebrand.render.WindowMode.tick(); com.atw.rebrand.skin.Show.tick(); com.atw.rebrand.skin.Living.tick(); com.atw.rebrand.skin.MacScroll.tick(); com.atw.rebrand.marks.NameMarks.tick(); });
    }

    private static boolean begun;

    /** With the first tick, when the game's settings are read. */
    private static void begin() {
        begun = true;
        com.atw.rebrand.skin.Screens.begin();
    }

    /** Lunar names the window after itself again and again. On Windows and Linux the launcher helps, on a Mac nobody does. */
    private static void title() {
        if (!com.atw.rebrand.skin.Version.TITLE.equals(org.lwjgl.opengl.Display.getTitle())) org.lwjgl.opengl.Display.setTitle(com.atw.rebrand.skin.Version.TITLE);
    }

    public static void log(String message) {
        System.out.println(LOG_PREFIX + message);
    }
}
