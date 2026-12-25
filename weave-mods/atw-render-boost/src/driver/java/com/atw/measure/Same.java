package com.atw.measure;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.Arrays;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

/** Our map painted twice in the same frame at its own place, with a switch of it off and on, and the pixels compared. The game goes on meanwhile, so it is seen moving too. */
final class Same {
    private static final int SIDE = 110;
    private static String name;
    private static Field field;
    private static File file;
    private static int left, frames;
    private static double[] off;
    private static double worst;
    private static int[] worstA, worstB;
    private static int wide, high;
    private static boolean installed;

    private Same() {}

    static void start(String as, int count, String type, String of, Object plan) throws Exception {
        field = Class.forName(type).getDeclaredField(of);
        field.setAccessible(true);
        name = as;
        left = count;
        frames = 0;
        off = new double[count];
        worst = -1;
        file = new File(plan + ".same-" + as + ".png");
        install();
    }

    /** Between Lunar's card and our map. */
    static void install() throws Exception {
        if (installed) return;
        installed = true;
        Field painter = Class.forName("com.atw.optimalzone.lunar.LunarMap").getDeclaredField("painter");
        painter.setAccessible(true);
        Object real = painter.get(null);
        painter.set(null, Proxy.newProxyInstance(real.getClass().getClassLoader(), new Class<?>[]{painter.getType()}, (proxy, method, with) -> {
            try {
                if (Skip.map) return null;
                if (left == 0 || !method.getName().equals("paint")) return method.invoke(real, with);
                boolean before = field.getBoolean(null);
                int[] a = one(real, method, with, false), b = one(real, method, with, true);
                field.setBoolean(null, before);
                compare(a, b);
                return null;
            } catch (InvocationTargetException wrong) { throw wrong.getCause(); }
        }));
    }

    /** The chat over a gray screen after a frame, drawn by the game and laid down as a picture. */
    static void chat(String as) throws Exception {
        net.minecraft.client.Minecraft game = net.minecraft.client.Minecraft.getMinecraft();
        Class<?> type = Class.forName("com.atw.renderboost.hud.ChatPicture");
        Field lines = type.getDeclaredField("lines"), ready = type.getDeclaredField("ready");
        field = type.getField("kept");
        lines.setAccessible(true);
        ready.setAccessible(true);
        name = as;
        left = 1;
        frames = 0;
        off = new double[1];
        worst = -1;
        file = new File(Measure.plan() + ".same-" + as + ".png");
        int[][] out = new int[2][];
        game.getFramebuffer().bindFramebuffer(true);
        for (int on = 0; on < 2; on++) {
            field.setBoolean(null, on == 1);
            game.entityRenderer.setupOverlayRendering();
            net.minecraft.client.renderer.GlStateManager.enableBlend();
            net.minecraft.client.renderer.GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            net.minecraft.client.renderer.GlStateManager.disableAlpha();
            net.minecraft.client.renderer.GlStateManager.pushMatrix();
            net.minecraft.client.renderer.GlStateManager.translate(0F, new net.minecraft.client.gui.ScaledResolution(game).getScaledHeight() - 48, 0F);
            if (on == 1) {
                lines.setInt(null, -1);
                draw(game);
                type.getMethod("before").invoke(null);
            }
            GL11.glClearColor(.4F, .5F, .3F, 1);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            draw(game);
            net.minecraft.client.renderer.GlStateManager.popMatrix();
            wide = game.displayWidth / 2;
            high = game.displayHeight / 2;
            out[on] = read(0, 0);
        }
        if (!ready.getBoolean(null)) Measure.say("ERROR no picture of the chat");
        compare(out[0], out[1]);
    }

    private static void draw(net.minecraft.client.Minecraft game) { game.ingameGUI.getChatGUI().drawChat(game.ingameGUI.getUpdateCounter()); }

    private static int[] one(Object real, java.lang.reflect.Method method, Object[] with, boolean on) throws Exception {
        FloatBuffer model = BufferUtils.createFloatBuffer(16), lens = BufferUtils.createFloatBuffer(16);
        IntBuffer window = BufferUtils.createIntBuffer(16);
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, model);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, lens);
        GL11.glGetInteger(GL11.GL_VIEWPORT, window);
        float x = (Float) with[0] * model.get(0) + model.get(12), y = ((Float) with[1] + SIDE) * model.get(5) + model.get(13);
        int px = Math.max(0, Math.round((x * lens.get(0) + lens.get(12) + 1) * window.get(2) / 2)), py = Math.max(0, Math.round((y * lens.get(5) + lens.get(13) + 1) * window.get(3) / 2));
        wide = Math.min(window.get(2) - px, Math.round(SIDE * model.get(0) * lens.get(0) * window.get(2) / 2));
        high = Math.min(window.get(3) - py, Math.round(-SIDE * model.get(5) * lens.get(5) * window.get(3) / 2));
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(px, py, wide, high);
        GL11.glClearColor(0, 0, 0, 1);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL11.glPopAttrib();
        field.setBoolean(null, on);
        method.invoke(real, with);
        return read(px, py);
    }

    private static int[] read(int px, int py) {
        ByteBuffer read = BufferUtils.createByteBuffer(wide * high * 4);
        GL11.glReadPixels(px, py, wide, high, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, read);
        int[] out = new int[wide * high];
        for (int i = 0; i < out.length; i++) out[(high - 1 - i / wide) * wide + i % wide] = (read.get(4 * i) & 255) << 16 | (read.get(4 * i + 1) & 255) << 8 | read.get(4 * i + 2) & 255;
        return out;
    }

    private static void compare(int[] a, int[] b) throws Exception {
        int other = 0;
        for (int i = 0; i < a.length; i++) if (Math.max(Math.abs((a[i] >> 16) - (b[i] >> 16)), Math.max(Math.abs((a[i] >> 8 & 255) - (b[i] >> 8 & 255)), Math.abs((a[i] & 255) - (b[i] & 255)))) > 8) other++;
        double share = 100.0 * other / a.length;
        off[frames++] = share;
        if (share > worst) { worst = share; worstA = a; worstB = b; }
        if (--left > 0) return;
        double[] all = off.clone();
        Arrays.sort(all);
        int none = 0;
        for (double one : all) if (one == 0) none++;
        Measure.say(String.format(Locale.ROOT, "SAME %s %d frames, %dx%d: pixels that differ %.3f %% in the middle, %.3f of nine in ten, %.3f at most; %d frames without any", name, frames, wide, high, all[frames / 2], all[frames * 9 / 10], worst, none));
        BufferedImage both = new BufferedImage(wide * 2, high, BufferedImage.TYPE_INT_RGB);
        both.setRGB(0, 0, wide, high, worstA, 0, wide);
        both.setRGB(wide, 0, wide, high, worstB, 0, wide);
        ImageIO.write(both, "png", file);
    }
}
