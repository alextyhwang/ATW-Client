package com.atw.measure;

import org.lwjgl.opengl.*;

/**
 * "alive NAME": everything OpenGL holds at this moment, counted by asking for every number, and Java's memory after a collection. Taken in the same place several
 * times it says whether something is never thrown away.
 */
final class Alive {
    /** Numbers are given out from small to large and used again. After this many free ones there are no more. */
    private static final int GAP = 200_000;

    private Alive() {}

    static void say(String name) {
        while (GL11.glGetError() != 0) { }
        int buffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING), texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int buffers = 0, textures = 0, targets = 0, lists = 0;
        long bufferBytes = 0, pixels = 0;
        for (int id = 1, last = 0; id - last < GAP; id++) if (GL15.glIsBuffer(id)) {
            last = id;
            buffers++;
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, id);
            bufferBytes += GL15.glGetBufferParameteri(GL15.GL_ARRAY_BUFFER, GL15.GL_BUFFER_SIZE);
        }
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        for (int id = 1, last = 0; id - last < GAP / 10; id++) if (GL11.glIsTexture(id)) {
            last = id;
            textures++;
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
            // One of another kind does not let itself be bound here.
            if (GL11.glGetError() == 0) pixels += (long) GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_WIDTH) * GL11.glGetTexLevelParameteri(GL11.GL_TEXTURE_2D, 0, GL11.GL_TEXTURE_HEIGHT);
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        for (int id = 1, last = 0; id - last < GAP / 10; id++) if (GL30.glIsFramebuffer(id)) { last = id; targets++; }
        for (int id = 1, last = 0; id - last < GAP / 10; id++) if (GL11.glIsList(id)) { last = id; lists++; }
        System.gc();
        Runtime java = Runtime.getRuntime();
        String regions = "";
        try {
            Class<?> type = Class.forName("com.atw.renderboost.terrain.RegionGaps");
            long made = type.getField("furtherGenerated").getLong(null);
            long gone = type.getField("furtherDeleted").getLong(null);
            regions = " regionsGenerated=" + made + " regionsDeleted=" + gone + " regionsLive=" + (made - gone);
        } catch (ReflectiveOperationException | LinkageError ignored) { }
        Measure.say("ALIVE " + name + " buffers=" + buffers + " MB=" + (bufferBytes >> 20) + " textures=" + textures + " megapixels=" + (pixels / 1_000_000) + " framebuffers=" + targets + " lists=" + lists + regions + " heap=" + (java.totalMemory() - java.freeMemory() >> 20) + "MB");
        while (GL11.glGetError() != 0) { }
    }
}
