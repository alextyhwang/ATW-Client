package com.atw.fast;

/** Render thread only. The caller owns all buffers and matrices. */
public interface RenderBackend {
    /**
     * Draw in order on the current draw framebuffer, with its viewport, scissor and depth.
     * Restore encoder state before returning. On an unknown layout, shader pack or unsupported
     * state return false BEFORE changing anything. Never retain the batch or queue another frame.
     */
    boolean draw(Batch batch);

    /** Drop any cached copy for this id on this device, including all revisions. */
    void release(long id);
}
