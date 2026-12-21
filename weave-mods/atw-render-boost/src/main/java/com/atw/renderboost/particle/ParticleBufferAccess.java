package com.atw.renderboost.particle;

/** Checks mutable WorldRenderer state without reflective reads on the hot path. */
public interface ParticleBufferAccess {
    boolean atwboost$particleReady();

    /** Added only to builders with the known OptiFine endVertex and capacity checks. */
    interface Quad {
        int atwboost$remainingInts();
        void atwboost$commitQuad();
    }
}
