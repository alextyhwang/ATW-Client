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

    public static void log(String message) {
        System.out.println(LOG_PREFIX + message);
    }
}
