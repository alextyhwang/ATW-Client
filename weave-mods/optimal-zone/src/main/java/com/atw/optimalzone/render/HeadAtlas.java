package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** HUD-only RGBA texture. One 16x8 slot per marker, with the last slot reserved for solid colors. */
final class HeadAtlas implements IResourceManagerReloadListener {
    static final int WIDTH = 256, HEIGHT = 128, LIMIT = WIDTH * HEIGHT / 128 - 1;
    private final int[] sources = new int[LIMIT];
    private int texture, reader, budget;
    private boolean disabled = !Boolean.parseBoolean(System.getProperty("atwoverlay.headAtlas", "true"));

    private IResourceManager resources;

    void worldChanged(IResourceManager manager) {
        if (manager != resources && manager instanceof IReloadableResourceManager reloadable) {
            resources = manager;
            reloadable.registerReloadListener(this);
        }
        Arrays.fill(sources, 0);
    }

    @Override public void onResourceManagerReload(IResourceManager manager) {
        Arrays.fill(sources, 0);
    }

    boolean prepare(int count) {
        if (disabled || count < 8 || count > LIMIT) return false;
        if (texture == 0) {
            if (!GLContext.getCapabilities().OpenGL30) {
                disabled = true;
                return false;
            }
            reader = GL30.glGenFramebuffers();
            texture = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            ByteBuffer data = BufferUtils.createByteBuffer(WIDTH * HEIGHT * 4);
            data.putInt(data.capacity() - 4, -1);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, WIDTH, HEIGHT, 0,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, data);
        } else {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        }
        budget = 8;
        return true;
    }

    // Copy on first use or skin change only. Keep rendering directly until all
    // slots are ready, so a burst of joins cannot cause a long upload frame.
    boolean ensure(int slot, int skin) {
        if (skin <= 0) {
            sources[slot] = 0;
            return true;
        }
        if (sources[slot] == skin) return true;
        if (budget-- <= 0) return false;
        if (!GL11.glIsTexture(skin)) return false;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, skin);
        boolean standard = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) == 64
                && GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) == 64;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (!standard) return false;
        int previous = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, reader);
        try {
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, skin, 0);
            if (GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                disabled = true;
                OptimalZoneMod.log("[Minimap] Using direct skin draws on this framebuffer");
                return false;
            }
            int x = x(slot), y = y(slot);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, 8, 8, 8, 8);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x + 8, y, 40, 8, 8, 8);
            sources[slot] = skin;
            return true;
        } finally {
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, 0, 0);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
        }
    }

    static int x(int slot) { return (slot % (WIDTH / 16)) * 16; }
    static int y(int slot) { return (slot / (WIDTH / 16)) * 8; }

    static void solid() {
        GL11.glTexCoord2f(1 - 0.5F / WIDTH, 1 - 0.5F / HEIGHT);
    }
}
