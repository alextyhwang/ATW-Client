package com.atw.optimalzone.render;

import org.lwjgl.opengl.*;

/** The corners of a mesh for drivers without vertex array objects: OpenGL 2.1, which is all Apple has beside its core profile. Set for each draw, and put back after it. */
final class PlainArrays {
    private PlainArrays() {}

    static boolean needed() { return !GLContext.getCapabilities().OpenGL30; }

    /** The place in four numbers, of which the last says which part of the body it is. texture and normal are where those begin in a corner, or -1. */
    static void begin(int buffer, int stride, int texture, int normal) {
        GL11.glPushClientAttrib(GL11.GL_CLIENT_VERTEX_ARRAY_BIT);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, buffer);
        GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
        GL13.glClientActiveTexture(GL13.GL_TEXTURE1);
        GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glVertexPointer(4, GL11.GL_FLOAT, stride, 0L);
        if (texture < 0) GL11.glDisableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
        else {
            GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glTexCoordPointer(2, GL11.GL_FLOAT, stride, texture);
        }
        if (normal < 0) GL11.glDisableClientState(GL11.GL_NORMAL_ARRAY);
        else {
            GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);
            GL11.glNormalPointer(GL11.GL_FLOAT, stride, normal);
        }
    }

    static void end() { GL11.glPopClientAttrib(); }
}
