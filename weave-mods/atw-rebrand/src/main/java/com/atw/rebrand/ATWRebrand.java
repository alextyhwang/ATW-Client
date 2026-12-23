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
        // With a shader pack chosen the launcher asks for the driver's own OpenGL. A library that is loaded already is the one
        // LWJGL gets, so Mesa's beside Java stays out of it.
        if ("1".equals(System.getenv("ATW_DRIVER_OPENGL"))) try {
            System.load(System.getenv("SystemRoot") + "\\System32\\opengl32.dll");
            ATWRebrand.log("Shaders are on: drawing with the driver's own OpenGL.");
        } catch (LinkageError | SecurityException missing) { ATWRebrand.log("The driver's OpenGL did not load: " + missing.getMessage()); }
    }

    @Override public void init() {
        net.weavemc.api.event.EventBus.subscribe(net.weavemc.api.event.TickEvent.Post.class, event -> com.atw.rebrand.skin.Shaders.tick());
    }

    public static void log(String message) {
        System.out.println(LOG_PREFIX + message);
    }
}
