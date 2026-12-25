package com.atw.optimalzone.render;

/** Minecraft's framebuffer has no stencil at first ({@link OccludedPlayerRenderer#prepareStencilBuffer}). */
public final class StencilSetup {
    private StencilSetup() {}
    public static boolean ready() { return OccludedPlayerRenderer.prepareStencilBuffer(); }
}
