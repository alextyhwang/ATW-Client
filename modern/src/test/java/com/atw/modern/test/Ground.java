//#only MC >= 12000
package com.atw.modern.test;

import com.atw.modern.game.Mc;
import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;

/**
 * Whether all of the ground appears after a change of world. "ground NAME" waits for the next one, follows how many pieces Sodium draws until nothing changes
 * for a second of drawing, then has everything built anew and compares. The times are those of the clock, for a server that notes when it sent the ground.
 */
final class Ground extends Thread {
    private static int most;
    private final String name;
    private final Object from = Mc.mc().level;

    private Ground(String name) {
        super("ATW test ground");
        this.name = name;
        setDaemon(true);
    }

    static void next(String name) { new Ground(name).start(); }

    private static void say(String line) { System.out.println("[ATWTEST] GROUND " + line); }

    /** Asked on the game's thread, so once a frame at most. */
    private static int drawn() {
        CompletableFuture<Integer> answer = new CompletableFuture<>();
        Mc.mc().execute(() -> {
            try {
                Class<?> sodium = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
                Object renderer = sodium.getMethod("instanceNullable").invoke(null);
                Method count = sodium.getMethod("getVisibleChunkCount");
                answer.complete(renderer == null || Mc.mc().level == null ? 0 : (Integer) count.invoke(renderer));
            } catch (Throwable error) { answer.completeExceptionally(error); }
        });
        return answer.join();
    }

    private long first, last;

    /** Until nothing has changed for so many ms of drawing: a frame counts for 50 ms at most, so that a standstill of the computer is no quiet. */
    private int quiet(int ms, int limit) throws InterruptedException {
        long began = System.nanoTime(), before = began, calm = 0;
        int now = drawn();
        while (calm < ms * 1_000_000L && System.nanoTime() - began < limit * 1_000_000L) {
            sleep(2);
            int next = drawn();
            long time = System.nanoTime();
            calm += Math.min(time - before, 50_000_000L);
            before = time;
            if (next == now) continue;
            now = next;
            calm = 0;
            last = System.currentTimeMillis();
            if (first == 0) first = last;
        }
        return now;
    }

    private static void anew() {
        Mc.mc().execute(() -> {
            //#if MC >= 260200
            Mc.mc().levelExtractor.allChanged();
            //#else
            Mc.mc().levelRenderer.allChanged();
            //#endif
        });
    }

    @Override
    public void run() {
        try {
            long began = System.nanoTime();
            while (Mc.mc().level == null || Mc.mc().level == from) {
                if (System.nanoTime() - began > 20e9) { say(name + " ERROR no change of world"); return; }
                sleep(1);
            }
            while (drawn() == 0 && System.nanoTime() - began < 20e9) sleep(1);
            first = last = System.currentTimeMillis();
            int now = quiet(1200, 30000), then = now;
            long since = System.nanoTime();
            while (now < most && System.nanoTime() - since < 10e9) { sleep(100); now = drawn(); }
            long came = first, whole = last, late = now > then ? (System.nanoTime() - since) / 1_000_000 : 0;
            anew();
            sleep(100);
            int after = quiet(700, 20000);
            most = Math.max(most, Math.max(now, after));
            say(name + " drawn=" + now + " anew=" + after + " late=" + late + " first=" + came + " last=" + whole);
        } catch (Throwable error) { say(name + " ERROR " + error); }
    }
}
