package com.atw.renderboost.hud;

import java.util.Arrays;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;

/** Armor, hearts, food and air: some fifty small pieces of one picture, which Minecraft sends as a draw each. They go out as one, in the same order. */
public final class StatIcons {
    /** Can change while the game runs. */
    public static boolean together = Boolean.parseBoolean(System.getProperty("atw.renderboost.statIcons", "true"));
    /** x, y, u, v, width, height. */
    private static final int SIZE = 6;
    private static int[] all = new int[SIZE * 64];
    private static int used;
    private static boolean open;
    private static float depth;

    private StatIcons() {}

    /** What an error left behind is of no use any more. */
    public static void begin() {
        used = 0;
        open = together;
    }

    /** In the place of Gui.drawTexturedModalRect. */
    public static void icon(Gui gui, int x, int y, int u, int v, int wide, int high, float level) {
        if (!open) {
            gui.drawTexturedModalRect(x, y, u, v, wide, high);
            return;
        }
        if (used == all.length) all = Arrays.copyOf(all, used * 2);
        all[used] = x;
        all[used + 1] = y;
        all[used + 2] = u;
        all[used + 3] = v;
        all[used + 4] = wide;
        all[used + 5] = high;
        used += SIZE;
        depth = level;
    }

    /** With the picture and the color that were set for all of them. */
    public static void end() {
        open = false;
        if (used == 0) return;
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer to = tessellator.getWorldRenderer();
        to.begin(7, DefaultVertexFormats.POSITION_TEX);
        for (int at = 0; at < used; at += SIZE) {
            int x = all[at], y = all[at + 1], u = all[at + 2], v = all[at + 3], right = x + all[at + 4], bottom = y + all[at + 5];
            float part = 0.00390625F, u1 = u * part, v1 = v * part, u2 = (u + all[at + 4]) * part, v2 = (v + all[at + 5]) * part;
            to.pos(x, bottom, depth).tex(u1, v2).endVertex();
            to.pos(right, bottom, depth).tex(u2, v2).endVertex();
            to.pos(right, y, depth).tex(u2, v1).endVertex();
            to.pos(x, y, depth).tex(u1, v1).endVertex();
        }
        used = 0;
        tessellator.draw();
    }
}
