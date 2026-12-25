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
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Everybody's face in one RGBA texture for the map: 16x8 for each skin, which keeps its place while others come and go. The last place is white, for plain colors. */
final class HeadAtlas implements IResourceManagerReloadListener {
    static final int WIDTH = 256, HEIGHT = 128, LIMIT = WIDTH * HEIGHT / 128 - 1;
    private final int[] sources = new int[LIMIT];
    /** The texture a face came from. A number alone is not enough: OpenGL gives those of deleted textures out again. */
    private final Object[] owners = new Object[LIMIT];
    private final int[] seen = new int[LIMIT];
    /** Skins that are not 64x64. */
    private final Set<Object> odd = Collections.newSetFromMap(new IdentityHashMap<>());
    private int texture, reader, budget, now;
    private boolean disabled = !Boolean.parseBoolean(System.getProperty("atwoverlay.headAtlas", "true"));

    private IResourceManager resources;

    void worldChanged(IResourceManager manager) {
        if (manager != resources && manager instanceof IReloadableResourceManager reloadable) {
            resources = manager;
            reloadable.registerReloadListener(this);
        }
        forget();
    }

    @Override public void onResourceManagerReload(IResourceManager manager) {
        forget();
    }

    private void forget() {
        Arrays.fill(sources, 0);
        Arrays.fill(owners, null);
        odd.clear();
    }

    /** Before the faces of a frame. The texture, or 0 where it cannot be used. */
    int begin() {
        if (disabled) return 0;
        if (texture == 0) {
            if (!GLContext.getCapabilities().OpenGL30) {
                disabled = true;
                return 0;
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
        }
        // So that many joins at once do not make a long frame.
        budget = 8;
        now++;
        return texture;
    }

    /** Where the face of this skin lies, copied there if need be. -1 when it has to be drawn from the skin itself. last is what this gave for the same marker before. */
    int slot(int skin, Object owner, int last) {
        if (last >= 0 && holds(last, skin, owner)) return last;
        int free = -1;
        for (int i = 0; i < LIMIT; i++) {
            if (holds(i, skin, owner)) return i;
            if (seen[i] != now && (free < 0 || sources[free] != 0 && (sources[i] == 0 || seen[i] - seen[free] < 0))) free = i;
        }
        if (free < 0 || budget <= 0 || odd.contains(owner)) return -1;
        budget--;
        if (!copy(free, skin, owner)) return -1;
        sources[free] = skin;
        owners[free] = owner;
        seen[free] = now;
        return free;
    }

    private boolean holds(int slot, int skin, Object owner) {
        if (sources[slot] != skin || owners[slot] != owner) return false;
        seen[slot] = now;
        return true;
    }

    private boolean copy(int slot, int skin, Object owner) {
        if (!GL11.glIsTexture(skin)) return false;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, skin);
        boolean standard = GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) == 64
                && GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) == 64;
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (!standard) {
            odd.add(owner);
            return false;
        }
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
            return true;
        } finally {
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, 0, 0);
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previous);
        }
    }

    static int x(int slot) { return (slot % (WIDTH / 16)) * 16; }
    static int y(int slot) { return (slot / (WIDTH / 16)) * 8; }
}
