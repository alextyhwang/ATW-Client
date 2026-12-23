package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.awt.FileDialog;
import java.awt.Frame;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** The system's own "open file" window, on a thread of its own so the game keeps running behind it. */
final class LookPicker {
    private static volatile boolean open;
    private static String folder;

    private LookPicker() {}

    static boolean open() { return open; }

    /** chosen runs on the picker's thread, and only if a file was picked. */
    static void choose(Consumer<Path> chosen) {
        if (open) return;
        open = true;
        Thread thread = new Thread(() -> {
            try {
                String os = System.getProperty("os.name", "");
                Path file = os.startsWith("Mac") ? mac() : os.startsWith("Linux") ? desktop() : dialog();
                if (file != null) chosen.accept(file);
            } catch (Exception | LinkageError unavailable) {
                ATWRebrand.log("The file window could not be opened: " + unavailable.getClass().getSimpleName());
            } finally { open = false; }
        }, "ATW file window");
        thread.setDaemon(true);
        thread.start();
    }

    private static Path dialog() {
        // An owner that stays on top, or the window could open behind a borderless game.
        Frame owner = new Frame();
        try {
            owner.setAlwaysOnTop(true);
            FileDialog window = new FileDialog(owner, "Choose a skin", FileDialog.LOAD);
            window.setAlwaysOnTop(true);
            if (folder != null) window.setDirectory(folder);
            window.setFile("*.png");
            window.setVisible(true);
            if (window.getFile() == null) return null;
            folder = window.getDirectory();
            return Path.of(folder, window.getFile());
        } finally { owner.dispose(); }
    }

    /** Java has only a plain window of its own on Linux; the launcher shows the desktop's. */
    private static Path desktop() throws java.io.IOException, InterruptedException {
        Process asked = new ProcessBuilder(LauncherLink.program().toString(), "--choose-skin").redirectError(ProcessBuilder.Redirect.DISCARD).start();
        String path = new String(asked.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        return asked.waitFor() == 0 && !path.isEmpty() ? Path.of(path) : null;
    }

    /** Java's own window needs the thread the game draws on there, so macOS shows it instead. */
    private static Path mac() throws java.io.IOException, InterruptedException {
        Process asked = new ProcessBuilder("/usr/bin/osascript", "-e", "POSIX path of (choose file with prompt \"Choose a skin\" of type {\"public.png\"})")
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        String path = new String(asked.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        return asked.waitFor(5, TimeUnit.SECONDS) && asked.exitValue() == 0 && !path.isEmpty() ? Path.of(path) : null;
    }
}
