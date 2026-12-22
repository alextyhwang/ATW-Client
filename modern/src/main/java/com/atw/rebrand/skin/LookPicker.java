package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.function.Consumer;

/** The system's "open file" window. The launcher shows it, because newer games ship no library for one. */
final class LookPicker {
    private static volatile boolean open;

    private LookPicker() {}

    static boolean open() { return open; }

    /** chosen runs on the picker's thread, and only if a file was picked. */
    static void choose(Consumer<Path> chosen) {
        String launcher = System.getProperty("atw.launcher");
        if (open || launcher == null) return;
        open = true;
        Thread thread = new Thread(() -> {
            try {
                Process asked = new ProcessBuilder(launcher, "--choose-skin").redirectError(ProcessBuilder.Redirect.DISCARD).start();
                String path = new String(asked.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                if (asked.waitFor() == 0 && !path.isEmpty()) chosen.accept(Path.of(path));
            } catch (Exception | LinkageError unavailable) {
                ATWRebrand.log("The file window could not be opened: " + unavailable.getClass().getSimpleName());
            } finally { open = false; }
        }, "ATW file window");
        thread.setDaemon(true);
        thread.start();
    }
}
