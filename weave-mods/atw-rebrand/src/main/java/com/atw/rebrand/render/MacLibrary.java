package com.atw.rebrand.render;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** Our small library for 1.8.9 on the Mac (src/mac/scroll.mm), for what LWJGL 2 does not ask macOS. */
public final class MacLibrary {
    private static Boolean ready;

    private MacLibrary() {}

    public static synchronized boolean ready() {
        if (ready == null) {
            ready = false;
            String explicit = System.getProperty("atw.scroll");
            Path file = explicit != null ? Paths.get(explicit) : Paths.get(System.getProperty("user.home"), "..", "..", "runtime", "libatw-scroll.dylib").normalize();
            try {
                if (Files.isRegularFile(file)) {
                    System.load(file.toAbsolutePath().toString());
                    ready = true;
                }
            } catch (RuntimeException | LinkageError error) { System.out.println("[ATW Rebrand] Without our library for the Mac: " + error); }
        }
        return ready;
    }
}
