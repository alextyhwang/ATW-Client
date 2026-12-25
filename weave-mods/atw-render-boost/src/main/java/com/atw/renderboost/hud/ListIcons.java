package com.atw.renderboost.hud;

import java.lang.reflect.Field;
import java.util.Arrays;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.ResourceLocation;

/**
 * Heads, hearts and pings of the player list. Minecraft sends each as a draw of its own, some hundreds in the one frame in which Lunar draws the HUD anew. Here they wait until the list's
 * end and go out together, one draw for each picture they come from. Hearts can reach into the next column, whose name lies over them: whatever comes to such a place sends them first.
 */
public final class ListIcons {
    /** Can change while the game runs. */
    public static boolean together = Boolean.parseBoolean(System.getProperty("atw.renderboost.listIcons", "false"));
    /** Corners: x, y, u, v, then depth and color of the whole. */
    private static final int SIZE = 9;

    private static final class Run {
        ResourceLocation from;
        float[] all = new float[SIZE * 64];
        int[] colors = new int[64];
        int count;
    }

    private static Run[] runs = new Run[8];
    private static int used;
    private static boolean open;
    /** How far to the right something waits, for each line of the screen. */
    private static final int[] REACH = new int[2048];
    private static int first = REACH.length, last = -1;
    private static ResourceLocation bound;
    private static Object color;
    private static final Field[] PARTS = new Field[4];
    private static final boolean KNOWN = colors();

    private ListIcons() {}

    /** Hearts are drawn in whatever color the text before them left. Minecraft keeps it, but tells nobody. */
    private static boolean colors() {
        try {
            Field state = GlStateManager.class.getDeclaredField("colorState");
            state.setAccessible(true);
            color = state.get(null);
            String[] names = {"red", "green", "blue", "alpha"};
            for (int i = 0; i < 4; i++) {
                PARTS[i] = color.getClass().getDeclaredField(names[i]);
                PARTS[i].setAccessible(true);
            }
            return true;
        } catch (ReflectiveOperationException | RuntimeException other) {
            System.out.println("[ATW Render Boost] The player list's icons are drawn as before: " + other);
            return false;
        }
    }

    /** The list begins. What an earlier one left behind after an error is of no use any more. */
    public static void begin() {
        clear();
        bound = null;
        open = together && KNOWN;
    }

    private static void clear() {
        for (int i = 0; i < used; i++) {
            runs[i].count = 0;
            runs[i].from = null;
        }
        used = 0;
        for (int line = first; line <= last; line++) REACH[line] = 0;
        first = REACH.length;
        last = -1;
    }

    public static void bind(TextureManager textures, ResourceLocation from) {
        bound = from;
        textures.bindTexture(from);
    }

    /** In the place of Gui.drawTexturedModalRect. */
    public static void icon(Gui list, int x, int y, int u, int v, int wide, int high, float depth) {
        if (!add(x, y, wide, high, u / 256F, v / 256F, (u + wide) / 256F, (v + high) / 256F, depth)) list.drawTexturedModalRect(x, y, u, v, wide, high);
    }

    public static void icon(Gui list, float x, float y, int u, int v, int wide, int high, float depth) {
        if (!add(x, y, wide, high, u / 256F, v / 256F, (u + wide) / 256F, (v + high) / 256F, depth)) list.drawTexturedModalRect(x, y, u, v, wide, high);
    }

    /** In the place of Gui.drawScaledCustomSizeModalRect. */
    public static void head(int x, int y, float u, float v, int partWide, int partHigh, int wide, int high, float allWide, float allHigh) {
        if (!add(x, y, wide, high, u / allWide, v / allHigh, (u + partWide) / allWide, (v + partHigh) / allHigh, 0)) Gui.drawScaledCustomSizeModalRect(x, y, u, v, partWide, partHigh, wide, high, allWide, allHigh);
    }

    /** In the place of Gui.drawRect. */
    public static void rect(int left, int top, int right, int bottom, int color) {
        before(Math.min(left, right), Math.min(top, bottom), Math.max(top, bottom));
        Gui.drawRect(left, top, right, bottom, color);
    }

    /** Before a text. Its shadow is one lower. */
    public static void text(float x, float y) { before(x, y, y + 10); }

    /** Something is about to be drawn from there to the right: what waits in its place has to be below it. */
    private static void before(float left, float top, float bottom) {
        if (!open || used == 0) return;
        for (int line = Math.max(first, (int) Math.floor(top)), end = Math.min(last, (int) Math.ceil(bottom) - 1); line <= end; line++) if (REACH[line] > left) {
            send(Minecraft.getMinecraft().getTextureManager());
            return;
        }
    }

    private static boolean add(float x, float y, float wide, float high, float u, float v, float toU, float toV, float depth) {
        if (!open || bound == null) return false;
        int top = (int) Math.floor(y), bottom = (int) Math.ceil(y + high) - 1, right = (int) Math.ceil(x + wide);
        if (top < 0 || bottom >= REACH.length || right < 0) {
            send(Minecraft.getMinecraft().getTextureManager());
            return false;
        }
        int tint;
        try {
            tint = part(3) << 24 | part(2) << 16 | part(1) << 8 | part(0);
        } catch (IllegalAccessException impossible) {
            return false;
        }
        Run run = run(bound);
        if (run.count == run.colors.length) {
            run.all = Arrays.copyOf(run.all, run.all.length * 2);
            run.colors = Arrays.copyOf(run.colors, run.colors.length * 2);
        }
        float[] all = run.all;
        int at = run.count * SIZE;
        all[at] = x;
        all[at + 1] = y;
        all[at + 2] = x + wide;
        all[at + 3] = y + high;
        all[at + 4] = u;
        all[at + 5] = v;
        all[at + 6] = toU;
        all[at + 7] = toV;
        all[at + 8] = depth;
        run.colors[run.count++] = tint;
        for (int line = top; line <= bottom; line++) REACH[line] = Math.max(REACH[line], right);
        first = Math.min(first, top);
        last = Math.max(last, bottom);
        return true;
    }

    /** -1 is Minecraft's word for not known, after which it sets a color before it draws; what draws without one gets white. */
    private static int part(int which) throws IllegalAccessException {
        float value = PARTS[which].getFloat(color);
        return value < 0 ? 255 : Math.round(Math.min(1, value) * 255);
    }

    private static Run run(ResourceLocation from) {
        for (int i = used - 1; i >= 0; i--) if (runs[i].from == from || runs[i].from.equals(from)) return runs[i];
        if (used == runs.length) runs = Arrays.copyOf(runs, used * 2);
        if (runs[used] == null) runs[used] = new Run();
        runs[used].from = from;
        return runs[used++];
    }

    /** The list is complete, and still under its own matrix. */
    public static void end(TextureManager textures) {
        if (!open) return;
        send(textures);
        open = false;
    }

    private static void send(TextureManager textures) {
        if (used > 0) {
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            Tessellator tessellator = Tessellator.getInstance();
            WorldRenderer to = tessellator.getWorldRenderer();
            for (int i = 0; i < used; i++) {
                Run run = runs[i];
                textures.bindTexture(run.from);
                to.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR);
                for (int k = 0, at = 0; k < run.count; k++, at += SIZE) {
                    float[] all = run.all;
                    int tint = run.colors[k], red = tint & 255, green = tint >> 8 & 255, blue = tint >> 16 & 255, alpha = tint >>> 24;
                    to.pos(all[at], all[at + 3], all[at + 8]).tex(all[at + 4], all[at + 7]).color(red, green, blue, alpha).endVertex();
                    to.pos(all[at + 2], all[at + 3], all[at + 8]).tex(all[at + 6], all[at + 7]).color(red, green, blue, alpha).endVertex();
                    to.pos(all[at + 2], all[at + 1], all[at + 8]).tex(all[at + 6], all[at + 5]).color(red, green, blue, alpha).endVertex();
                    to.pos(all[at], all[at + 1], all[at + 8]).tex(all[at + 4], all[at + 5]).color(red, green, blue, alpha).endVertex();
                }
                tessellator.draw();
            }
            // Corners with colors leave OpenGL's own color undefined.
            GlStateManager.resetColor();
            GlStateManager.color(1, 1, 1, 1);
        }
        clear();
    }
}
