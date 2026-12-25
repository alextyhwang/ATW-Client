package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import net.minecraft.client.model.*;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/** Two static meshes (regular and slim), one pose upload per player. Enter with program zero. */
final class GpuStencil {
    private static final String VERTEX = """
            #version 120
            uniform vec4 rows[36];
            void main() {
                int i = int(gl_Vertex.w);
                vec3 p = gl_Vertex.xyz;
                vec3 v = vec3(rows[i].w, rows[i+1].w, rows[i+2].w)
                       + vec3(rows[i].x, rows[i+1].x, rows[i+2].x) * p.x
                       + vec3(rows[i].y, rows[i+1].y, rows[i+2].y) * p.y
                       + vec3(rows[i].z, rows[i+1].z, rows[i+2].z) * p.z;
                gl_Position = gl_ModelViewProjectionMatrix * vec4(v, 1.0);
                gl_FrontColor = gl_BackColor = vec4(1.0);
            }
            """;
    // Separate face references select the stencil value. Each instance keeps
    // one winding of every triangle, even on mirrored or overlapping limbs.
    private static final String FRAGMENT = """
            #version 400 compatibility
            flat in int which;
            void main() {
                if (gl_FrontFacing != (which == 0)) discard;
                gl_FragColor = vec4(1.0);
            }
            """;
    private static final int COUNT = 12 * 24;
    private static final int INDICES = COUNT / 4 * 12;
    private final FloatBuffer rows = BufferUtils.createFloatBuffer(12 * 12);
    private final FloatBuffer vertices = BufferUtils.createFloatBuffer(COUNT * 4);
    private final PartPose pose = new PartPose();
    private final ModelRenderer[] parts = new ModelRenderer[12];
    private final Mesh[] meshes = {new Mesh(), new Mesh()};
    private ContextCapabilities context;
    private int program, uniform;
    private boolean reported, ordered, instanced;
    private float compiledOutline;

    static final class Mesh {
        ModelPlayer model;
        final Vec3[] positions = new Vec3[COUNT];
        int vao, vbo;
    }

    boolean prepare(ModelPlayer m, float dy, float scale, Mesh mesh) {
        if (mesh.model != null && mesh.model != m) return false;
        parts[0] = m.bipedHead; parts[1] = m.bipedBody;
        parts[2] = m.bipedRightArm; parts[3] = m.bipedLeftArm;
        parts[4] = m.bipedRightLeg; parts[5] = m.bipedLeftLeg;
        parts[6] = m.bipedHeadwear; parts[7] = m.bipedLeftLegwear;
        parts[8] = m.bipedRightLegwear; parts[9] = m.bipedLeftArmwear;
        parts[10] = m.bipedRightArmwear; parts[11] = m.bipedBodyWear;
        rows.clear();
        vertices.clear();
        int index = 0;
        for (int i = 0; i < parts.length; i++) {
            ModelRenderer part = parts[i];
            TexturedQuad[] faces = StencilBatch.faces(part, i >= 6);
            if (faces == null) return false;
            if (ordered) {
                GpuSkin.writePose(rows, part, scale, dy);
            } else {
                pose.set(part, dy, scale);
                pose.write(rows);
            }
            for (TexturedQuad face : faces) {
                if (!StencilBatch.valid(face)) return false;
                for (PositionTextureVertex vertex : face.vertexPositions) {
                    // Vec3 is immutable. Replaced geometry must go through the live CPU path.
                    if (vertex == null || vertex.vector3D == null) return false;
                    Vec3 p = vertex.vector3D;
                    if (mesh.model == null) {
                        mesh.positions[index] = p;
                        vertices.put((float)p.xCoord * scale).put((float)p.yCoord * scale)
                                .put((float)p.zCoord * scale).put(i * 3);
                    } else if (mesh.positions[index] != p) return false;
                    index++;
                }
            }
        }
        rows.flip();
        vertices.flip();
        return true;
    }

    boolean draw(ModelPlayer model, boolean sneak, float scale, float outline, int fillRef) {
        if (scale != 0.0625F) return false;
        ContextCapabilities current = GLContext.getCapabilities();
        if (current != context) {
            context = current;
            ordered = current.OpenGL40 && RenderOptions.GPU_OBSERVE;
            instanced = ordered && RenderOptions.INSTANCED_MASK;
            program = 0;
            for (Mesh mesh : meshes) mesh.model = null;
        }
        Mesh mesh = meshes[0].model == null || meshes[0].model == model ? meshes[0] : meshes[1];

        if (!prepare(model, sneak ? 0.2F : 0, scale, mesh)) return false;
        if (program == 0) compile(outline);
        if (instanced && outline != compiledOutline) return false;
        boolean plain = PlainArrays.needed(), set = false;
        int oldVao = plain ? 0 : GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        try {
            if (mesh.model == null) upload(mesh, model, plain);
            if (plain) {
                PlainArrays.begin(mesh.vbo, 0, -1, -1);
                set = true;
            } else GL30.glBindVertexArray(mesh.vao);
            GL20.glUseProgram(program);
            GL20.glUniform4(uniform, rows);
            if (instanced) {
                // The caller already set the outline reference for both faces.
                GL20.glStencilFuncSeparate(GL11.GL_BACK, GL11.GL_ALWAYS, fillRef, 0xFF);
                try {
                    GL31.glDrawElementsInstanced(GL11.GL_TRIANGLES, INDICES, GL11.GL_UNSIGNED_SHORT, 0L, 2);
                } finally {
                    GL11.glStencilFunc(GL11.GL_ALWAYS, fillRef, 0xFF);
                }
                if (!reported) {
                    reported = true;
                    OptimalZoneMod.log("[ATW Overlay] GPU player stencil, instanced outline and fill");
                }
                return true;
            }
            GlStateManager.pushMatrix();
            try {
                GlStateManager.scale(outline, outline, outline);
                GL11.glDrawArrays(GL11.GL_QUADS, 0, COUNT);
            } finally {
                GlStateManager.popMatrix();
            }
            GL11.glStencilFunc(GL11.GL_ALWAYS, fillRef, 0xFF);
            GL11.glDrawArrays(GL11.GL_QUADS, 0, COUNT);
            if (!reported) {
                reported = true;
                OptimalZoneMod.log("[ATW Overlay] GPU player stencil, 576 pose bytes");
            }
            return true;
        } finally {
            GL20.glUseProgram(0);
            if (set) PlainArrays.end();
            if (!plain) GL30.glBindVertexArray(oldVao);
        }
    }

    private void upload(Mesh mesh, ModelPlayer model, boolean plain) {
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int ebo = 0;
        try {
            mesh.vao = plain ? 0 : GL30.glGenVertexArrays();
            mesh.vbo = GL15.glGenBuffers();
            if (mesh.vao == 0 && !plain || mesh.vbo == 0) throw new IllegalStateException("stencil mesh allocation");
            if (!plain) GL30.glBindVertexArray(mesh.vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, mesh.vbo);
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, vertices, GL15.GL_STATIC_DRAW);
            if (GL15.glGetBufferParameteri(GL15.GL_ARRAY_BUFFER, GL15.GL_BUFFER_SIZE) != COUNT * 16)
                throw new IllegalStateException("stencil mesh upload");
            if (!plain) {
                GL11.glVertexPointer(4, GL11.GL_FLOAT, 0, 0L);
                GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            }
            if (instanced) {
                ebo = GL15.glGenBuffers();
                if (ebo == 0) throw new IllegalStateException("stencil index allocation");
                GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, ebo);
                GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, indices(), GL15.GL_STATIC_DRAW);
                if (GL15.glGetBufferParameteri(GL15.GL_ELEMENT_ARRAY_BUFFER, GL15.GL_BUFFER_SIZE)
                        != INDICES * Short.BYTES) throw new IllegalStateException("stencil index upload");
            }
            mesh.model = model;
        } finally {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
            if (ebo != 0) {
                // Only the mesh VAO should retain the index storage.
                GL30.glBindVertexArray(0);
                GL15.glDeleteBuffers(ebo);
            }
            if (mesh.model == null) {
                if (mesh.vao != 0) GL30.glDeleteVertexArrays(mesh.vao);
                if (mesh.vbo != 0) GL15.glDeleteBuffers(mesh.vbo);
            }
        }
    }

    static ShortBuffer indices() {
        ShortBuffer indices = BufferUtils.createShortBuffer(INDICES);
        int[] corners = {0,1,3, 1,2,3, 0,3,1, 1,3,2};
        for (int q = 0; q < COUNT; q += 4)
            for (int corner : corners) indices.put((short)(q + corner));
        return indices.flip();
    }

    private void compile(float outline) {
        int shader = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
        int fragment = instanced ? GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER) : 0;
        int candidate = GL20.glCreateProgram();
        try {
            if (instanced) {
                GL20.glShaderSource(fragment, FRAGMENT);
                GL20.glCompileShader(fragment);
                if (GL20.glGetShaderi(fragment, GL20.GL_COMPILE_STATUS) == 0)
                    throw new IllegalStateException(GL20.glGetShaderInfoLog(fragment, 512));
                GL20.glAttachShader(candidate, fragment);
                compiledOutline = outline;
            }
            GL20.glShaderSource(shader, instanced ? GpuSkin.instancedMask(outline) : ordered ? GpuSkin.MASK : VERTEX);
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetShaderInfoLog(shader, 512));
            GL20.glAttachShader(candidate, shader);
            GL20.glLinkProgram(candidate);
            if (GL20.glGetProgrami(candidate, GL20.GL_LINK_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetProgramInfoLog(candidate, 512));
            uniform = GL20.glGetUniformLocation(candidate, "rows[0]");
            if (uniform < 0) throw new IllegalStateException("missing pose uniform");
            program = candidate;
        } finally {
            if (fragment != 0) GL20.glDeleteShader(fragment);
            if (program == 0) GL20.glDeleteProgram(candidate);
            GL20.glDeleteShader(shader);
        }
    }
}
