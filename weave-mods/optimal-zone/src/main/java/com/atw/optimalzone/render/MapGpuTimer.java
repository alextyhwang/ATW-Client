package com.atw.optimalzone.render;

import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL33;
import org.lwjgl.opengl.GLContext;

/** Sample every 64th HUD draw. Never wait on the GPU or nest a time-elapsed query. */
final class MapGpuTimer {
    private int first, last, frames, samples;
    private long total;
    private boolean pending, active, unavailable;

    void begin() {
        if (unavailable || (frames++ & 63) != 0) return;
        try {
            if (first == 0) {
                if (!GLContext.getCapabilities().OpenGL33) {
                    unavailable = true;
                    return;
                }
                first = GL15.glGenQueries();
                last = GL15.glGenQueries();
            }
            if (pending) {
                if (GL15.glGetQueryObjecti(last, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) return;
                long delta = GL33.glGetQueryObjectui64(last, GL15.GL_QUERY_RESULT)
                        - GL33.glGetQueryObjectui64(first, GL15.GL_QUERY_RESULT);
                if (delta >= 0) {
                    total += delta;
                    samples++;
                }
                pending = false;
            }
            GL33.glQueryCounter(first, GL33.GL_TIMESTAMP);
            active = true;
        } catch (RuntimeException | LinkageError ignored) {
            unavailable = true;
        }
    }

    void end() {
        if (!active) return;
        active = false;
        try {
            GL33.glQueryCounter(last, GL33.GL_TIMESTAMP);
            pending = true;
        } catch (RuntimeException | LinkageError ignored) {
            unavailable = true;
        }
    }

    void reset() {
        samples = 0;
        pending = false;
        total = 0;
    }

    String summary() {
        return " gpuSamples=" + samples + " gpuAvgUs=" + (samples > 0 ? total / samples / 1000 : "n/a");
    }
}
