package com.atw.optimalzone.render;

import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.weavemc.api.event.RenderLivingEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL41;
import org.lwjgl.opengl.GLContext;

import java.nio.FloatBuffer;

/** Enter with program zero, culling off and both stencil faces set to outline. */
final class DualStencilResolve {
    // The caller supplies the outline via gl_Color. Keep Lunar's lightmap and
    // fixed-function fragment stage, including alpha testing and blending.
    private static final String VERTEX = """
            #version 400 compatibility
            uniform vec4 bounds;
            uniform float depth;
            uniform vec4 fill;
            void main() {
                // BL BR TL TR, TR BR TL BL. The repeated TR joins opposite
                // windings with two degenerate triangles, so colors never mix.
                int bit = 1 << gl_VertexID;
                float x = (bit & 0x3a) == 0 ? bounds.x : bounds.z;
                float y = (bit & 0x5c) == 0 ? bounds.y : bounds.w;
                gl_Position = gl_ProjectionMatrix * vec4(x, y, depth, 1);
                gl_FrontColor = gl_BackColor = gl_VertexID < 4 ? gl_Color : fill;
                gl_TexCoord[1] = gl_TextureMatrix[1] * gl_MultiTexCoord1;
            }
            """;
    private static ContextCapabilities context;
    private static int program, vao, boundsLocation, depthLocation, fillLocation;
    private static boolean shaderFailed;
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
        ContextCapabilities caps = GLContext.getCapabilities();
        if (context != caps) {
            context = caps;
            camera = null;
            program = vao = 0;
            shaderFailed = false;
        }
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
        if (RenderOptions.SHADER_RESOLVE && caps.OpenGL40 && !shaderFailed
                && GL11.glGetInteger(GL11.GL_LIST_INDEX) == 0
                && GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE) == GL13.GL_TEXTURE0
                && (!(caps.OpenGL41 || caps.GL_ARB_separate_shader_objects)
                    || GL11.glGetInteger(GL41.GL_PROGRAM_PIPELINE_BINDING) == 0)) {
            try {
                if (program == 0) compile();
                int previous = GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
                try {
                    GL30.glBindVertexArray(vao);
                    GL20.glUseProgram(program);
                    GL20.glUniform4f(boundsLocation, l, b, r, t);
                    GL20.glUniform1f(depthLocation, -d);
                    GL20.glUniform4f(fillLocation, fill.red, fill.green, fill.blue, alpha);
                    GL11.glDrawArrays(GL11.GL_TRIANGLE_STRIP, 0, 8);
                    return true;
                } finally {
                    GL20.glUseProgram(0);
                    GL30.glBindVertexArray(previous);
                    GlStateManager.resetColor();
                }
            } catch (RuntimeException | LinkageError error) {
                shaderFailed = true;
                System.out.println("[ATW Overlay] Stencil resolve shader disabled: " + error.getMessage());
            }
        }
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

    private static void compile() {
        int shader = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
        int candidate = GL20.glCreateProgram();
        try {
            GL20.glShaderSource(shader, VERTEX);
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetShaderInfoLog(shader, 512));
            GL20.glAttachShader(candidate, shader);
            GL20.glLinkProgram(candidate);
            if (GL20.glGetProgrami(candidate, GL20.GL_LINK_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetProgramInfoLog(candidate, 512));
            boundsLocation = GL20.glGetUniformLocation(candidate, "bounds");
            depthLocation = GL20.glGetUniformLocation(candidate, "depth");
            fillLocation = GL20.glGetUniformLocation(candidate, "fill");
            if (boundsLocation < 0 || depthLocation < 0 || fillLocation < 0)
                throw new IllegalStateException("missing stencil resolve uniform");
            vao = GL30.glGenVertexArrays();
            if (vao == 0) throw new IllegalStateException("stencil resolve array allocation");
            program = candidate;
            System.out.println("[ATW Overlay] GPU stencil color resolve");
        } finally {
            if (program == 0) GL20.glDeleteProgram(candidate);
            GL20.glDeleteShader(shader);
        }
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
