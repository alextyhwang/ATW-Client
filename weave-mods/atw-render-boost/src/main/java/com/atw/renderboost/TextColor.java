package com.atw.renderboost;

import java.nio.FloatBuffer;
import org.lwjgl.opengl.GL11;

/** Lunar asks OpenGL for the color before each line of text it has kept, to set it again afterwards. The font has just set that color itself, so it need not ask. */
public final class TextColor {
    /** Can change while the game runs. */
    public static boolean known = Boolean.parseBoolean(System.getProperty("atw.renderboost.textColor", "false"));

    private TextColor() {}

    public static void read(int what, FloatBuffer to, float red, float green, float blue, float alpha) {
        if (known) to.put(0, red).put(1, green).put(2, blue).put(3, alpha);
        else GL11.glGetFloat(what, to);
    }
}
