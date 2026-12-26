package com.atw.renderboost.terrain;

import net.minecraft.client.renderer.WorldRenderer;

/**
 * Minecraft asks for a piece's water to be sorted again while the piece may have none any more. Nothing is built then, but the builder's buffer is sent all the
 * same: all of it when it is new, or what an older piece left in it. Such a piece counts as one without water, so nobody saw it, but up to some hundred
 * kilobytes went to the graphics card and stayed there. What was really built has corners, or is empty.
 */
public final class Unbuilt {
    /** Can change at any time. */
    public static boolean on = !"false".equals(System.getProperty("atw.ground.unbuilt"));
    /** For tests: how many were not sent. */
    public static long kept;

    private Unbuilt() {}

    public static boolean keep(WorldRenderer built) {
        if (!on || !unbuilt(built.getVertexCount(), built.getByteBuffer().limit())) return false;
        kept++;
        return true;
    }

    static boolean unbuilt(int corners, int bytes) { return corners == 0 && bytes > 0; }
}
