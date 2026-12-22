package com.atw.modern.old;

public final class GlStateManager {
    private GlStateManager() {}

    public static void pushMatrix() {
        Minecraft.canvas.push();
    }

    public static void popMatrix() {
        Minecraft.canvas.pop();
    }

    public static void translate(float x, float y, float z) {
        Minecraft.canvas.translate(x, y);
    }

    public static void scale(float x, float y, float z) {
        Minecraft.canvas.scale(x, y);
    }
}
