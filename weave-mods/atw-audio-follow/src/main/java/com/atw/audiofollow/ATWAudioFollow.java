package com.atw.audiofollow;

import java.lang.instrument.Instrumentation;
import net.weavemc.api.ModInitializer;

/** Entry point. Constructor and preInit stay free of Minecraft and OpenAL references. */
public final class ATWAudioFollow implements ModInitializer {
    public static final String LOG_PREFIX = "[ATW Audio Follow] ";

    @Override public void preInit(Instrumentation instrumentation) {
        log("Loaded; sound follows the Windows default output.");
    }

    @Override public void init() {
        new AudioFollow().register();
    }

    public static void log(String message) {
        System.out.println(LOG_PREFIX + message);
    }
}
