package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.model.ModelRenderer;
import net.minecraft.client.model.PositionTextureVertex;
import net.minecraft.client.model.TexturedQuad;
import net.minecraft.util.Vec3;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.*;

import java.nio.FloatBuffer;

/** Regular and slim models each have independent adult body and wear meshes. */
final class GpuSkin {
    // Vertex stage only. Keep the driver's texture combiners, alpha test, lightmap and fog.
    // RenderHelper's two directional lights have no ambient or specular contribution.
    private static final String HEADER = "#version 400 compatibility\n";
    private static final String TRANSFORM = """
            #ifdef OUTLINE_SCALE
            flat out int which;
            #endif
            uniform vec4 rows[36];
            void main() {
                int i = (gl_VertexID / 24) * 3;
                vec4 t = rows[i], a = rows[i+1], b = rows[i+2];
                // Reproduce Mesa m_matrix.c: translate, then postmultiply Z, Y and X
                // separately. Prevent contraction until the fixed-function MVP is ready.
                precise vec4 x = gl_ModelViewMatrix[0], y = gl_ModelViewMatrix[1], z = gl_ModelViewMatrix[2];
                #ifdef OUTLINE_SCALE
                which = gl_InstanceID;
                if (which == 0) { x *= OUTLINE_SCALE; y *= OUTLINE_SCALE; z *= OUTLINE_SCALE; }
                #endif
                precise vec4 w = x*b.y + y*b.z + z*b.w + gl_ModelViewMatrix[3];
                w = x*t.x + y*t.y + z*t.z + w;
                precise vec4 tmp = x*a.x + y*t.w;
                y = x*(-t.w) + y*a.x;
                x = tmp*a.z - z*a.y;
                z = tmp*a.y + z*a.z;
                tmp = y*b.x + z*a.w;
                z = y*(-a.w) + z*b.x;
                y = tmp;
                precise mat4 mvp = gl_ProjectionMatrix * mat4(x, y, z, w);
                // Mesa's fixed-function position lowering accumulates X, Y, Z, W
                // with fused multiply-adds. A different order can sample adjacent texels.
                precise vec4 result = fma(mvp[2], vec4(gl_Vertex.z),
                        fma(mvp[1], vec4(gl_Vertex.y), mvp[0]*gl_Vertex.x)) + mvp[3];
                gl_Position = result;
                gl_FogFragCoord = (mat4(x, y, z, w) * gl_Vertex).z;
            """;
    private static final String MASK_BODY = TRANSFORM + """
                gl_FrontColor = gl_BackColor = gl_Color;
                gl_TexCoord[1] = gl_TextureMatrix[1] * gl_MultiTexCoord1;
            }
            """;
    static final String MASK = HEADER + MASK_BODY;

    static String instancedMask(float outline) {
        return HEADER + "#define OUTLINE_SCALE " + outline + "\n" + MASK_BODY;
    }

    private static final String VERTEX = HEADER + TRANSFORM + """
                // ModelPlayer uses uniform scale, so normalizing the eye-space vector
                // gives the same direction and length as GL_RESCALE_NORMAL.
                vec3 n = normalize(mat3(x.xyz, y.xyz, z.xyz) * gl_Normal);
                vec3 light = gl_LightModel.ambient.rgb
                    + gl_LightSource[0].diffuse.rgb * max(0.0, dot(n, gl_LightSource[0].position.xyz))
                    + gl_LightSource[1].diffuse.rgb * max(0.0, dot(n, gl_LightSource[1].position.xyz));
                gl_FrontColor = gl_BackColor = vec4(min(gl_Color.rgb * light, vec3(1.0)), gl_Color.a);
                gl_TexCoord[0] = gl_TextureMatrix[0] * gl_MultiTexCoord0;
                gl_TexCoord[1] = gl_TextureMatrix[1] * gl_MultiTexCoord1;
                gl_TexCoord[2] = gl_TextureMatrix[2] * gl_MultiTexCoord2;
            }
            """;

    /** The same for OpenGL 2.1, where a corner itself says which part it belongs to and nobody promises the order of the arithmetic. */
    private static final String PLAIN_TRANSFORM = """
            #version 120
            uniform vec4 rows[36];
            void main() {
                int i = int(gl_Vertex.w);
                vec4 t = rows[i], a = rows[i+1], b = rows[i+2];
                // Columns of T * Rz * Ry * Rx, as ModelRenderer turns a part.
                vec3 x = vec3(a.x*a.z, t.w*a.z, -a.y);
                vec3 down = vec3(a.x*a.y, t.w*a.y, a.z);
                vec3 y = vec3(-t.w, a.x, 0.0) * b.x + down * a.w;
                vec3 z = vec3(t.w, -a.x, 0.0) * a.w + down * b.x;
                mat3 turn = mat3(x, y, z);
                vec4 place = vec4(turn * gl_Vertex.xyz + t.xyz + b.yzw, 1.0);
                gl_Position = gl_ModelViewProjectionMatrix * place;
                gl_FogFragCoord = abs((gl_ModelViewMatrix * place).z);
                gl_TexCoord[1] = gl_TextureMatrix[1] * gl_MultiTexCoord1;
            """;
    static final String PLAIN_MASK = PLAIN_TRANSFORM + """
                gl_FrontColor = gl_BackColor = gl_Color;
            }
            """;
    static final String PLAIN_VERTEX = PLAIN_TRANSFORM + """
                vec3 n = normalize((gl_ModelViewMatrix * vec4(turn * gl_Normal, 0.0)).xyz);
                vec3 light = gl_LightModel.ambient.rgb
                    + gl_LightSource[0].diffuse.rgb * max(0.0, dot(n, gl_LightSource[0].position.xyz))
                    + gl_LightSource[1].diffuse.rgb * max(0.0, dot(n, gl_LightSource[1].position.xyz));
                gl_FrontColor = gl_BackColor = vec4(min(gl_Color.rgb * light, vec3(1.0)), gl_Color.a);
                gl_TexCoord[0] = gl_TextureMatrix[0] * gl_MultiTexCoord0;
                gl_TexCoord[2] = gl_TextureMatrix[2] * gl_MultiTexCoord2;
            }
            """;

    /** x y z u v nx ny nz becomes x y z part u v nx ny nz. */
    static FloatBuffer withParts(FloatBuffer corners) {
        FloatBuffer out = BufferUtils.createFloatBuffer(corners.remaining() / 8 * 9);
        for (int corner = 0; corners.hasRemaining(); corner++) {
            out.put(corners.get()).put(corners.get()).put(corners.get()).put(corner / 24 * 3);
            for (int i = 0; i < 5; i++) out.put(corners.get());
        }
        out.flip();
        return out;
    }

    static final class Mesh {
        final int count;
        final Vec3[] positions;
        final float[] texCoords;
        final FloatBuffer vertices;
        ModelPlayer model;
        int vao, vbo;

        Mesh(int parts) {
            count = parts * 24;
            positions = new Vec3[count];
            texCoords = new float[count * 2];
            vertices = BufferUtils.createFloatBuffer(count * 8);
        }
    }

    private final Mesh[] meshes = {new Mesh(7), new Mesh(7), new Mesh(5), new Mesh(5), new Mesh(12), new Mesh(12)};
    private final FloatBuffer rows = BufferUtils.createFloatBuffer(12 * 12);
    private final boolean stencil;
    private final PartPose identity = new PartPose();
    private ContextCapabilities context;
    private int program, uniform;
    private ModelPlayer model;
    private Mesh mesh;
    private int index;
    private boolean reported, reportedJoin;

    GpuSkin(boolean stencil) {
        this.stencil = stencil;
        identity.set(0, 0, 0, 0, 0, 0);
    }

    boolean begin(ModelPlayer m, boolean wear, boolean joined) {
        if (!stencil && (!GL11.glIsEnabled(GL11.GL_COLOR_MATERIAL) || !GL11.glIsEnabled(GL11.GL_LIGHT0)
                || !GL11.glIsEnabled(GL11.GL_LIGHT1) || GL11.glIsEnabled(GL11.GL_LIGHT2)
                || GL11.glGetInteger(GL11.GL_COLOR_MATERIAL_PARAMETER) != GL11.GL_AMBIENT_AND_DIFFUSE))
            return false;
        ContextCapabilities current = GLContext.getCapabilities();
        // From 3.0 to 3.3 neither of the two shaders was ever tried.
        if (!current.OpenGL40 && (current.OpenGL30 || !current.OpenGL20)) return false;
        if (context != current) {
            context = current;
            program = 0;
            for (Mesh slot : meshes) slot.model = null;
        }
        return select(m, wear, joined);
    }

    boolean select(ModelPlayer m, boolean wear, boolean joined) {
        int first = joined ? 4 : wear ? 2 : 0;
        mesh = meshes[first];
        if (mesh.model != null && mesh.model != m) mesh = meshes[first + 1];
        if (mesh.model != null && mesh.model != m) return false;
        model = m;
        index = 0;
        rows.clear();
        mesh.vertices.clear();
        return true;
    }

    static void writePose(FloatBuffer rows, ModelRenderer part, float scale, float dy) {
        float x = radians(part.rotateAngleX), y = radians(part.rotateAngleY), z = radians(part.rotateAngleZ);
        rows.put(part.rotationPointX * scale).put(part.rotationPointY * scale).put(part.rotationPointZ * scale)
                .put((float)Math.sin(z)).put((float)Math.cos(z))
                .put((float)Math.sin(y)).put((float)Math.cos(y))
                .put((float)Math.sin(x)).put((float)Math.cos(x))
                .put(part.offsetX).put(part.offsetY + dy).put(part.offsetZ);
    }

    boolean append(ModelRenderer part, TexturedQuad[] faces, float scale) {
        writePose(rows, part, scale, 0);
        // Compare live data on the heap. PositionTextureVertex is mutable, even when
        // a model keeps the same face and vertex objects between frames.
        Vec3[] positions = mesh.positions;
        float[] uv = mesh.texCoords;
        int cursor = index;
        for (TexturedQuad face : faces) {
            if (!StencilBatch.valid(face) || face.invertNormal) return false;
            for (PositionTextureVertex vertex : face.vertexPositions) {
                if (vertex == null || vertex.vector3D == null) return false;
                if (mesh.model == null) {
                    positions[cursor] = vertex.vector3D;
                    uv[2 * cursor] = vertex.texturePositionX;
                    uv[2 * cursor + 1] = vertex.texturePositionY;
                } else if (positions[cursor] != vertex.vector3D
                        || uv[2 * cursor] != vertex.texturePositionX
                        || uv[2 * cursor + 1] != vertex.texturePositionY) return false;
                cursor++;
            }
            if (mesh.model == null) SkinBatch.emit(mesh.vertices, identity, face, scale);
        }
        index = cursor;
        return true;
    }

    // ModelRenderer passes float degrees to glRotatef. Mesa converts back to
    // radians in double, then rounds to float before evaluating sinf/cosf.
    private static float radians(float angle) {
        return (float)((angle * 57.295776f) * Math.PI / 180.0);
    }

    void submit() {
        if (index != mesh.count) throw new IllegalStateException("incomplete skin mesh");
        if (program == 0) compile();
        boolean plain = PlainArrays.needed(), set = false;
        int previous = plain ? 0 : GL11.glGetInteger(GL30.GL_VERTEX_ARRAY_BINDING);
        try {
            if (mesh.model == null) {
                if (plain) uploadPlain();
                else upload();
            }
            if (plain) {
                PlainArrays.begin(mesh.vbo, 36, 16, 24);
                set = true;
            } else GL30.glBindVertexArray(mesh.vao);
            GL20.glUseProgram(program);
            rows.limit((mesh.count / 24) * 12).position(0);
            GL20.glUniform4(uniform, rows);
            GL11.glDrawArrays(GL11.GL_QUADS, 0, mesh.count);
            if (mesh.count == 12 * 24 && !reportedJoin) {
                reportedJoin = true;
                OptimalZoneMod.log(stencil ? "[ATW Overlay] Joined GPU stencil observation"
                        : "[ATW Overlay] Joined GPU textured skin");
            }
            if (!reported) {
                reported = true;
                OptimalZoneMod.log(stencil ? "[ATW Overlay] GPU stencil observation"
                        : "[ATW Overlay] GPU textured skin parts (ordered MVP)");
            }
        } finally {
            GL20.glUseProgram(0);
            if (set) PlainArrays.end();
            if (!plain) GL30.glBindVertexArray(previous);
        }
    }

    private void uploadPlain() {
        int old = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING), vbo = GL15.glGenBuffers();
        if (vbo == 0) throw new IllegalStateException("skin mesh allocation");
        try {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            mesh.vertices.flip();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, withParts(mesh.vertices), GL15.GL_STATIC_DRAW);
            if (GL15.glGetBufferParameteri(GL15.GL_ARRAY_BUFFER, GL15.GL_BUFFER_SIZE) != mesh.count * 36) throw new IllegalStateException("skin mesh upload");
            mesh.vbo = vbo;
            mesh.model = model;
        } finally {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, old);
            if (mesh.model == null) GL15.glDeleteBuffers(vbo);
        }
    }

    private void upload() {
        int oldBuffer = GL11.glGetInteger(GL15.GL_ARRAY_BUFFER_BINDING);
        int client = GL11.glGetInteger(GL13.GL_CLIENT_ACTIVE_TEXTURE);
        int vbo = GL15.glGenBuffers();
        try {
            mesh.vao = GL30.glGenVertexArrays();
            if (mesh.vao == 0 || vbo == 0) throw new IllegalStateException("skin mesh allocation");
            GL30.glBindVertexArray(mesh.vao);
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, vbo);
            mesh.vertices.flip();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, mesh.vertices, GL15.GL_STATIC_DRAW);
            if (GL15.glGetBufferParameteri(GL15.GL_ARRAY_BUFFER, GL15.GL_BUFFER_SIZE) != mesh.count * 32)
                throw new IllegalStateException("skin mesh upload");
            GL13.glClientActiveTexture(GL13.GL_TEXTURE0);
            GL11.glVertexPointer(3, GL11.GL_FLOAT, 32, 0L);
            GL11.glTexCoordPointer(2, GL11.GL_FLOAT, 32, 12L);
            GL11.glNormalPointer(GL11.GL_FLOAT, 32, 20L);
            GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
            GL11.glEnableClientState(GL11.GL_TEXTURE_COORD_ARRAY);
            GL11.glEnableClientState(GL11.GL_NORMAL_ARRAY);
            mesh.model = model;
        } finally {
            GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, oldBuffer);
            if (client != GL13.GL_TEXTURE0) GL13.glClientActiveTexture(client);
            if (mesh.model == null && mesh.vao != 0) GL30.glDeleteVertexArrays(mesh.vao);
            // The VAO retains the vertex storage until its final reference is released.
            if (vbo != 0) {
                GL30.glBindVertexArray(0);
                GL15.glDeleteBuffers(vbo);
            }
        }
    }

    private void compile() {
        int shader = GL20.glCreateShader(GL20.GL_VERTEX_SHADER);
        int candidate = GL20.glCreateProgram();
        try {
            GL20.glShaderSource(shader, PlainArrays.needed() ? stencil ? PLAIN_MASK : PLAIN_VERTEX : stencil ? MASK : VERTEX);
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetShaderInfoLog(shader, 512));
            GL20.glAttachShader(candidate, shader);
            GL20.glLinkProgram(candidate);
            if (GL20.glGetProgrami(candidate, GL20.GL_LINK_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetProgramInfoLog(candidate, 512));
            uniform = GL20.glGetUniformLocation(candidate, "rows[0]");
            if (uniform < 0) throw new IllegalStateException("missing skin pose uniform");
            program = candidate;
        } finally {
            if (program == 0) GL20.glDeleteProgram(candidate);
            GL20.glDeleteShader(shader);
        }
    }
}
