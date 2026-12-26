//#only MC < 12105
package com.atw.modern.game;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * The faces on the map in one texture, 16 by 8 for each skin, with a white place for plain colors: so the map's shapes and all heads are one draw. These versions send every draw at
 * once, and two for each player cost a weak computer half a millisecond. Newer versions have no way to copy from a skin, and collect their draws themselves.
 */
public final class Heads {
    private static final int WIDTH = 256, HEIGHT = 128, LIMIT = WIDTH * HEIGHT / 128 - 1;
    /** The middle of a white pixel. */
    public static final float WHITE_U = (WIDTH - 0.5F) / WIDTH, WHITE_V = (HEIGHT - 0.5F) / HEIGHT;
    private static Pixels sheet;
    private static boolean broken;
    private static int reader, budget, turn;
    private static final Map<Object, Integer> places = new HashMap<>();
    private static final Object[] names = new Object[LIMIT];
    private static final long[] seen = new long[LIMIT];
    private static long now;

    private Heads() {}

    /** Before the faces of a frame. The texture, or null where this does not work: then every head is a draw of its own. */
    public static Object begin() {
        if (broken) return null;
        if (sheet == null) {
            sheet = new Pixels("map_heads", WIDTH, HEIGHT);
            for (int x = WIDTH - 2; x < WIDTH; x++) for (int y = HEIGHT - 2; y < HEIGHT; y++) sheet.set(x, y, -1);
            sheet.upload();
            reader = GL30.glGenFramebuffers();
        }
        now++;
        // So that many joins at once do not make a long frame.
        budget = 4;
        // The game loads a skin into the texture that showed another one before. So each is looked at again after a while, one a frame at most.
        if (now % 8 == 0) for (int i = 0; i < LIMIT; i++) {
            turn = (turn + 1) % LIMIT;
            if (names[turn] != null && now - seen[turn] < 16) {
                if (!copy(turn, names[turn])) forget(turn);
                break;
            }
        }
        return sheet.id;
    }

    /** Where the face of this skin lies, or -1 when it has to be drawn from the skin itself. */
    public static int place(Object skin) {
        Integer known = places.get(skin);
        if (known != null) {
            seen[known] = now;
            return known;
        }
        if (budget-- <= 0) return -1;
        int free = 0;
        for (int i = 0; i < LIMIT; i++) if (seen[i] < seen[free]) free = i;
        if (seen[free] == now) return -1;
        forget(free);
        if (!copy(free, skin)) return -1;
        names[free] = skin;
        places.put(skin, free);
        seen[free] = now;
        return free;
    }

    private static void forget(int place) {
        if (names[place] != null) places.remove(names[place]);
        names[place] = null;
        seen[place] = 0;
    }

    public static float u(int place, boolean hat, boolean right) { return (place % (WIDTH / 16) * 16 + (hat ? 8 : 0) + (right ? 8 : 0)) / (float) WIDTH; }

    public static float v(int place, boolean low) { return (place / (WIDTH / 16) * 8 + (low ? 8 : 0)) / (float) HEIGHT; }

    /** The game remembers what is bound, so all of it is put back. False for skins of another size, which are drawn as before. */
    private static boolean copy(int place, Object skin) {
        var textures = Minecraft.getInstance().getTextureManager();
        int from = textures.getTexture((net.minecraft.resources.ResourceLocation) skin).getId(), to = textures.getTexture((net.minecraft.resources.ResourceLocation) sheet.id).getId();
        int bound = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D), read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, from);
            if (GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) != 64 || GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT) != 64) return false;
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, reader);
            GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, from, 0);
            if (GL30.glCheckFramebufferStatus(GL30.GL_READ_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE) {
                broken = true;
                com.atw.modern.Atw.log("Heads on the map are drawn one by one here");
                return false;
            }
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, to);
            int x = place % (WIDTH / 16) * 16, y = place / (WIDTH / 16) * 8;
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x, y, 8, 8, 8, 8);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, x + 8, y, 40, 8, 8, 8);
            return true;
        } finally {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, bound);
        }
    }
}
