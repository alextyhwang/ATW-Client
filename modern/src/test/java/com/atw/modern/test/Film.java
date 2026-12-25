//#only MC >= 260300
package com.atw.modern.test;

import com.atw.modern.game.Mc;
import com.mojang.blaze3d.platform.NativeImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.Screenshot;

/** Every frame of a tiny, exact movement as a cut-out of the game's own picture: the same places at any frame rate, to compare how thin things shimmer. */
final class Film {
    private static String name;
    private static int frames, at, left, top, wide, high;
    private static boolean walk;
    private static double x, y, z;
    private static float yaw, pitch;
    private static final AtomicInteger writing = new AtomicInteger();

    private Film() {}

    static boolean running() { return name != null || writing.get() > 0; }

    /** film NAME FRAMES turn|walk LEFT TOP WIDTH HEIGHT */
    static void begin(String with) {
        String[] w = with.split(" ");
        var me = Mc.mc().player;
        x = me.getX();
        y = me.getY();
        z = me.getZ();
        yaw = Mc.bodyYaw(me);
        pitch = Mc.bodyPitch(me);
        frames = Integer.parseInt(w[1]);
        walk = w[2].equals("walk");
        left = Integer.parseInt(w[3]);
        top = Integer.parseInt(w[4]);
        wide = Integer.parseInt(w[5]);
        high = Integer.parseInt(w[6]);
        at = -4;
        name = w[0];
    }

    /** Before a frame: the last one is finished and stands where the step before this put it. */
    static void frame() {
        if (name == null) return;
        if (at > 0) {
            String file = String.format("%s-%03d.png", name, at - 1);
            writing.incrementAndGet();
            Screenshot.takeScreenshot(Mc.mc().gameRenderer.mainRenderTarget(), picture -> Thread.startVirtualThread(() -> write(picture, file)));
        }
        if (at >= frames) {
            name = null;
            return;
        }
        var me = Mc.mc().player;
        int step = Math.max(0, at++);
        if (walk) {
            double to = x + step * 0.03;
            Mc.flying(me);
            me.setPos(to, y, z);
            me.xo = me.xOld = to;
            me.setDeltaMovement(0, 0, 0);
            Driver.turn(me, yaw, pitch);
        } else Driver.turn(me, yaw + step * 0.05f, pitch);
    }

    private static void write(NativeImage picture, String file) {
        try (picture; NativeImage part = new NativeImage(wide, high, false)) {
            for (int row = 0; row < high; row++) for (int column = 0; column < wide; column++) part.setPixel(column, row, picture.getPixel(left + column, top + row));
            Path folder = Mc.mc().gameDirectory.toPath().resolve("screenshots/film");
            Files.createDirectories(folder);
            part.writeToFile(folder.resolve(file));
        } catch (Exception failed) {
            System.out.println("[ATWTEST] ERROR film " + file + ": " + failed);
        } finally {
            writing.decrementAndGet();
        }
    }
}
