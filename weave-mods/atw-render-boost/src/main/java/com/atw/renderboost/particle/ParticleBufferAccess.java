package com.atw.renderboost.particle;

/** Checks mutable WorldRenderer state without reflective reads on the hot path. */
public interface ParticleBufferAccess {
    boolean atwboost$particleReady();
}
