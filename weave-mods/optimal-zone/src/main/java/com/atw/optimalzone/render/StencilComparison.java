package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/** Disposable singleplayer qualification only. Synchronous reads invalidate timing data. */
final class StencilComparison {
    private static final int LIMIT = 32;
    private ByteBuffer batch, replay;
    private int width, height, draws;
    private long mismatches, batchPixels, replayPixels;
    boolean done, failed;

    void capture(boolean original) {
        try {
            int bound = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
            Framebuffer fb = Minecraft.getMinecraft().getFramebuffer();
            if (GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING) != 0
                    || GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) != bound
                    || (bound != 0 && (fb == null || fb.framebufferObject != bound))) {
                throw new IllegalStateException("incompatible read framebuffer");
            }
            int w = bound == 0 ? Display.getWidth() : fb.framebufferWidth;
            int h = bound == 0 ? Display.getHeight() : fb.framebufferHeight;
            if (batch == null) {
                if (w < 1 || h < 1 || (long) w * h > 4096 * 4096) throw new IllegalStateException("unsupported size");
                width = w;
                height = h;
                batch = BufferUtils.createByteBuffer(w * h);
                replay = BufferUtils.createByteBuffer(w * h);
            }
            if (w != width || h != height) throw new IllegalStateException("resized");
            ByteBuffer target = original ? replay : batch;
            target.put(0, (byte) 0x7f);
            GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
            GL11.glPushAttrib(GL11.GL_PIXEL_MODE_BIT);
            try {
                GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
                GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
                GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
                GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
                GL11.glPixelTransferi(GL11.GL_MAP_STENCIL, GL11.GL_FALSE);
                GL11.glPixelTransferi(GL11.GL_INDEX_SHIFT, 0);
                GL11.glPixelTransferi(GL11.GL_INDEX_OFFSET, 0);
                GL11.glReadPixels(0, 0, w, h, GL11.GL_STENCIL_INDEX, GL11.GL_UNSIGNED_BYTE, target);
            } finally {
                GL11.glPopAttrib();
                GL11.glPopClientAttrib();
            }
            if (target.get(0) == 0x7f) throw new IllegalStateException("read failed");
            if (!original) return;
            for (int i = 0; i < w * h; i++) {
                byte a = batch.get(i), b = replay.get(i);
                if (a != 0) batchPixels++;
                if (b != 0) replayPixels++;
                if (a != b) mismatches++;
            }
            if (++draws == LIMIT) {
                failed = mismatches != 0 || replayPixels == 0;
                done = true;
                batch = replay = null;
                OptimalZoneMod.log("[ATW Overlay] Stencil comparison draws=" + draws + " batchNonzero=" + batchPixels
                        + " originalNonzero=" + replayPixels + " mismatches=" + mismatches + " passed=" + !failed);
            }
        } catch (RuntimeException | LinkageError e) {
            failed = done = true;
            batch = replay = null;
            OptimalZoneMod.log("[ATW Overlay] Stencil comparison aborted " + e.getClass().getSimpleName());
        }
    }
}
