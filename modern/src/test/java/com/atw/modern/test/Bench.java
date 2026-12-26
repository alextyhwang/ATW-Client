package com.atw.modern.test;

import com.atw.modern.game.Mc;
import com.atw.measure.TickFrames;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;
import net.minecraft.client.player.LocalPlayer;

/** Times every frame while the camera follows a fixed motion, so two runs see the same pictures. */
public final class Bench {
    private static final long[] at = new long[TickFrames.CAPACITY];
    private static int count;
    private static long start, end, collected;
    private static String name, motion;
    private static double x, y, z;
    private static float yaw, pitch;
    private static int pictures, taken;
    private static boolean due;

    private Bench() {}

    static int frames() {
        return count - 1;
    }

    /** Frames are drawn but not shown (UnseenMixin). */
    public static boolean unseen;
    /** Counted by DrawCountMixin. */
    public static long draws;

    static boolean running() {
        return name != null;
    }

    /** NAME SECONDS spin|sweep|fly|walk|still [gpu]: with gpu also the chip's time for each pass, on Vulkan. */
    static void begin(String with) {
        String[] w = with.split(" ");
        LocalPlayer me = Mc.mc().player;
        // Without a world it times the menu.
        if (me != null) {
            x = me.getX();
            y = me.getY();
            z = me.getZ();
            yaw = Mc.bodyYaw(me);
            pitch = Mc.bodyPitch(me);
        }
        motion = w[2];
        count = 0;
        collected = collections();
        start = System.nanoTime();
        end = start + (long) (Double.parseDouble(w[1]) * 1e9);
        name = w[0];
        pictures = w.length > 3 && w[3].startsWith("pictures") ? Integer.parseInt(w[3].substring(8)) : 0;
        taken = 0;
        due = false;
        //#if MC >= 260400
        if (w.length > 3 && w[3].equals("gpu")) GpuTime.begin();
        //#endif
    }

    private static long collections() {
        long sum = 0;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) if (!bean.getName().contains("Cycles")) sum += Math.max(0, bean.getCollectionTime());
        return sum;
    }

    /** For NoThingsMixin. */
    public static boolean noThings;
    /** For NoNamesMixin. */
    public static boolean noNames;

    public static boolean listing() { return Driver.listing; }

    public static void frame() {
        Cost.frame();
        MapFilm.frame();
        //#if MC >= 260200 || MC == 12111
        Lobby.frame();
        //#endif
        //#if MC >= 260400
        GpuTime.frame();
        Film.frame();
        //#endif
        if (name == null) return;
        long now = System.nanoTime();
        if (count < at.length) {
            TickFrames.frame(count);
            at[count++] = now;
        }
        if (now >= end) {
            report();
            name = null;
            return;
        }
        LocalPlayer me = Mc.mc().player;
        if (me == null) return;
        double t = (now - start) / 1e9;
        //#if MC >= 260300
        // Pictures while moving: at the same places in every run, whatever its frame rate.
        if (pictures > 0) {
            if (due) {
                due = false;
                net.minecraft.client.Screenshot.grab(Mc.mc().gameDirectory, "try-" + name + "-" + taken++ + ".png", Mc.mc().gameRenderer.mainRenderTarget(), 1, said -> {});
            } else if (taken < pictures && t >= taken + 1) {
                t = taken + 1;
                due = true;
            }
        }
        //#endif
        if (motion.equals("spin")) Driver.turn(me, (float) (yaw + t * 24), pitch);
        else if (motion.equals("sweep")) Driver.turn(me, (float) (yaw + 25 * Math.sin(t * 0.9)), pitch);
        else if (motion.equals("fly") || motion.equals("walk")) {
            double px = x + t * (motion.equals("fly") ? 24 : 4.3);
            Mc.flying(me);
            me.setPos(px, y, z);
            me.xo = me.xOld = px;
            me.setDeltaMovement(0, 0, 0);
            Driver.turn(me, -90, pitch);
        }
    }

    /** Frames that took longer: one long pause hardly shows in the 1% low. */
    private static long over(long[] took, long limit) {
        return Arrays.stream(took).filter(t -> t > limit).count();
    }

    private static void report() {
        int n = count - 1;
        if (n < 1 || count == at.length) {
            System.out.println("[ATWTEST] ERROR incomplete frame sample");
            return;
        }
        long[] took = new long[n];
        for (int i = 0; i < n; i++) took[i] = at[i + 1] - at[i];
        double seconds = (at[n] - at[0]) / 1e9;
        String split = TickFrames.report(took);
        Arrays.sort(took);
        int worst = Math.max(1, n / 100);
        long slow = 0;
        for (int i = n - worst; i < n; i++) slow += took[i];
        System.out.println(String.format(Locale.ROOT, "[ATWTEST] BENCH %s fps=%.1f low1=%.1f p50=%.3f p99=%.3f max=%.1f over16=%d over33=%d frames=%d gc=%dms",
                name, n / seconds, worst * 1e9 / slow, took[n / 2] / 1e6, took[(int) (n * 0.99)] / 1e6, took[n - 1] / 1e6, over(took, 16_700_000), over(took, 33_400_000), n, collections() - collected) + split);
        //#if MC >= 260400
        GpuTime.report(name);
        //#endif
    }
}
