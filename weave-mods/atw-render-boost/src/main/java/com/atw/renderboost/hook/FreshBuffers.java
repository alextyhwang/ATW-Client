package com.atw.renderboost.hook;

import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.EXTFramebufferObject;
import org.lwjgl.opengl.GL11;

/**
 * OptiFine makes a pack's pictures without clearing them, so they start with whatever was in that memory. MakeUp keeps its brightness in one that it never clears:
 * right after BSL the world was black for seconds. Here each new one is empty once.
 */
public final class FreshBuffers {
    /** Public, so that a test can compare. */
    public static boolean on = !"false".equals(System.getProperty("atw.pack.fresh"));

    private FreshBuffers() { }

    public static void clear() {
        if (!on) return;
        IntBuffer textures;
        try {
            Field all = Class.forName("net.optifine.shaders.Shaders").getDeclaredField("dfbColorTextures");
            all.setAccessible(true);
            textures = (IntBuffer) all.get(null);
        } catch (ReflectiveOperationException | LinkageError other) { return; }
        int kind = EXTFramebufferObject.GL_FRAMEBUFFER_EXT, before = GL11.glGetInteger(EXTFramebufferObject.GL_FRAMEBUFFER_BINDING_EXT), mine = EXTFramebufferObject.glGenFramebuffersEXT();
        // One by one: glPopAttrib would also choose one drawing target for the pack's framebuffer, which has several.
        boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        FloatBuffer color = BufferUtils.createFloatBuffer(16);
        ByteBuffer mask = BufferUtils.createByteBuffer(16);
        GL11.glGetFloat(GL11.GL_COLOR_CLEAR_VALUE, color);
        GL11.glGetBoolean(GL11.GL_COLOR_WRITEMASK, mask);
        try {
            EXTFramebufferObject.glBindFramebufferEXT(kind, mine);
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glColorMask(true, true, true, true);
            GL11.glClearColor(0, 0, 0, 0);
            for (int i = 0; i < textures.capacity(); i++) {
                int texture = textures.get(i);
                // Places the pack does not use have a number, but no picture.
                if (texture == 0 || !GL11.glIsTexture(texture)) continue;
                EXTFramebufferObject.glFramebufferTexture2DEXT(kind, EXTFramebufferObject.GL_COLOR_ATTACHMENT0_EXT, GL11.GL_TEXTURE_2D, texture, 0);
                if (EXTFramebufferObject.glCheckFramebufferStatusEXT(kind) == EXTFramebufferObject.GL_FRAMEBUFFER_COMPLETE_EXT) GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            }
        } finally {
            EXTFramebufferObject.glBindFramebufferEXT(kind, before);
            EXTFramebufferObject.glDeleteFramebuffersEXT(mine);
            if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glClearColor(color.get(0), color.get(1), color.get(2), color.get(3));
            GL11.glColorMask(mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0);
        }
    }
}
