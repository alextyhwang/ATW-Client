//#only MC >= 260200 || MC == 12111
package com.atw.modern.test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Looks at the game's thread about four times a millisecond, but only while packets or a tick run, and keeps every look. The same form as in 1.8.9 (com.atw.measure.Sampler):
 * number of the frame, nanoseconds, part of the lobby, stack from the outside in, "*" for native code.
 */
public final class TickLooks {
    private static volatile int now;
    private static volatile boolean on;
    private static int frames;
    private static Thread game, watcher;
    private static final List<String> LOOKS = new ArrayList<>();

    private TickLooks() {}

    public static void open() { if (on) now = ++frames; }

    public static void close() { now = 0; }

    static void start() {
        game = Thread.currentThread();
        frames = 0;
        LOOKS.clear();
        on = true;
        watcher = new Thread(() -> {
            long next = 0;
            while (on) {
                int frame = now;
                if (frame == 0 || System.nanoTime() < next) { Thread.yield(); continue; }
                next = System.nanoTime() + 250_000L;
                StackTraceElement[] stack = game.getStackTrace();
                long at = System.nanoTime();
                // The look may have come too late.
                if (now != frame) continue;
                StringBuilder line = new StringBuilder(4096).append(frame).append(' ').append(at).append(' ').append(Lobby.place()).append(' ');
                for (int i = stack.length - 1; i >= 0; i--) line.append(stack[i].getClassName()).append('.').append(stack[i].getMethodName()).append(stack[i].isNativeMethod() ? "*" : "").append(i == 0 ? "" : ";");
                LOOKS.add(line.toString());
            }
        }, "ATW lobby tick looks");
        watcher.setDaemon(true);
        watcher.setPriority(Thread.MAX_PRIORITY);
        watcher.start();
    }

    static void stop(Path file) throws IOException, InterruptedException {
        if (!on) return;
        on = false;
        watcher.join(1000);
        Files.write(file, LOOKS);
        LOOKS.clear();
    }
}
