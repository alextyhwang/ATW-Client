package com.atw.optimalzone.render;

import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.weavemc.api.event.RenderLivingEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

import java.nio.FloatBuffer;

/** Experimental fixed-function resolve. Enter with culling off and both faces set to outline. */
final class DualStencilResolve {
    private static final FloatBuffer MATRIX = BufferUtils.createFloatBuffer(16);
    private static final float[] VIEW = new float[16];
    private static Object camera;
    private static float rx, ry, rz, near, far;
    private static int fillFace;
    private static boolean usable, reported;

    private DualStencilResolve() {}

    static boolean draw(RenderLivingEvent event, OverlayColorResolver.Color fill, float alpha, int fillRef) {
        if (!RenderOptions.DUAL_RESOLVE) return false;
        // updateRenderInfo publishes a new unprojected Vec3 for each world camera pass,
        // including a third-person view. Use its identity, never its numerical position.
        Object current = ActiveRenderInfo.getPosition();
        if (current == null) return false;
        if (current != camera) {
            camera = current;
            usable = prepareView();
        }
        if (!usable) return false;
        float x = (float) event.getX(), y = (float) event.getY() + 1f, z = (float) event.getZ();
        float depth = -(VIEW[2] * x + VIEW[6] * y + VIEW[10] * z + VIEW[14]);
        float d = depth - rz;
        if (!(d > near && depth + rz < far)) return false;

        // Project an enclosing eye-space box onto its near face. For an interval on
        // either side of the eye axis the edge toward zero comes from the far face.
        float shrink = d / (depth + rz);
        float cx = VIEW[0] * x + VIEW[4] * y + VIEW[8] * z + VIEW[12];
        float cy = VIEW[1] * x + VIEW[5] * y + VIEW[9] * z + VIEW[13];
        float l = cx - rx, r = cx + rx, b = cy - ry, t = cy + ry;
        if (l > 0) l *= shrink;
        if (r < 0) r *= shrink;
        if (b > 0) b *= shrink;
        if (t < 0) t *= shrink;
        if (!(l < r && b < t)) return false;
        if (!reported) {
            reported = true;
            System.out.println("[ATW Overlay] Resolving both stencil colors in one draw");
        }

        // The original outline reference and color are already live. The caller's
        // normal glStencilFunc restore resets both faces, including the fill side.
        GL20.glStencilFuncSeparate(fillFace, GL11.GL_EQUAL, fillRef, 0xFF);
        GL11.glPushMatrix();
        try {
            GL11.glLoadIdentity();
            GL11.glBegin(GL11.GL_QUADS);
            GL11.glVertex3f(l, b, -d);
            GL11.glVertex3f(r, b, -d);
            GL11.glVertex3f(r, t, -d);
            GL11.glVertex3f(l, t, -d);
            GL11.glColor4f(fill.red, fill.green, fill.blue, alpha);
            GL11.glVertex3f(l, b, -d);
            GL11.glVertex3f(l, t, -d);
            GL11.glVertex3f(r, t, -d);
            GL11.glVertex3f(r, b, -d);
            GL11.glEnd();
        } finally {
            GL11.glPopMatrix();
            GlStateManager.resetColor();
        }
        return true;
    }

    private static boolean prepareView() {
        if (!GLContext.getCapabilities().OpenGL20 || GL11.glGetInteger(GL11.GL_MATRIX_MODE) != GL11.GL_MODELVIEW)
            return false;
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, MATRIX);
        // Standard perspective, including asymmetric frusta. Reject mirrored axes,
        // oblique clip planes and custom projections with a different w coordinate.
        if (!(MATRIX.get(0) > 0 && MATRIX.get(5) > 0 && MATRIX.get(10) < -1 && MATRIX.get(14) < 0)
                || MATRIX.get(1) != 0 || MATRIX.get(2) != 0 || MATRIX.get(3) != 0
                || MATRIX.get(4) != 0 || MATRIX.get(6) != 0 || MATRIX.get(7) != 0
                || MATRIX.get(11) != -1 || MATRIX.get(15) != 0) return false;
        near = MATRIX.get(14) / (MATRIX.get(10) - 1);
        far = MATRIX.get(14) / (MATRIX.get(10) + 1);
        fillFace = GL11.glGetInteger(GL11.GL_FRONT_FACE) == GL11.GL_CCW ? GL11.GL_BACK : GL11.GL_FRONT;
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, MATRIX);
        MATRIX.get(VIEW).rewind();
        if (VIEW[3] != 0 || VIEW[7] != 0 || VIEW[11] != 0 || VIEW[15] != 1) return false;
        rx = radius(0);
        ry = radius(1);
        rz = radius(2);
        return true;
    }

    private static float radius(int row) {
        // Same enclosing box as coverStencil, plus rounding slack.
        return 1.25f * (Math.abs(VIEW[row]) + Math.abs(VIEW[row + 8]))
                + 1.4f * Math.abs(VIEW[row + 4]) + 0.01f;
    }
}
