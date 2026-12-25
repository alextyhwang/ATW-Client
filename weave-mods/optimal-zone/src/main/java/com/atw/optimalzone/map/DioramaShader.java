package com.atw.optimalzone.map;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

/** The angled map on the versions that still draw with OpenGL's fixed functions, 1.8.9 and 1.16.5. The others have pipelines of their own. */
public final class DioramaShader {
    public static final String TEXT = "/atw-overlay/diorama.glsl";
    private static final String HEAD = """
            #version 120
            uniform sampler2D terrain;
            uniform sampler2D underside;
            uniform vec2 towardCamera;
            uniform vec4 elevation;
            uniform vec3 ring;
            uniform vec3 cutout;
            vec4 columnAt(vec2 cell) { return texture2D(terrain, (cell + 0.5) / 256.0); }
            // Two adjacent 512-wide texels share each 256-wide column.
            vec4 spanAt(vec2 cell) { return texture2D(underside, vec2(cell.x + 0.25, cell.y + 0.5) / 256.0); }
            vec4 sideAt(vec2 cell) { return texture2D(underside, vec2(cell.x + 0.75, cell.y + 0.5) / 256.0); }
            """, TAIL = """
            void main() {
                gl_FragColor = diorama(gl_TexCoord[0].xy * 256.0, towardCamera, elevation, ring, cutout) * vec4(1.0, 1.0, 1.0, gl_Color.a);
            }
            """;

    private final Consumer<String> log;
    private final float[] numbers = new float[12];
    private int program, direction, elevation, ring, cutout, previous;
    private boolean failed;

    public DioramaShader(Consumer<String> log) {
        this.log = log;
    }

    public static String text() throws IOException {
        try (InputStream in = DioramaShader.class.getResourceAsStream(TEXT)) {
            if (in == null) throw new IOException("Missing " + TEXT);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** False when it cannot be used here. The map is flat then, and the log says so once. */
    public boolean ready() {
        if (program != 0) return true;
        if (failed) return false;
        try {
            compile();
            return true;
        } catch (Exception | LinkageError error) {
            fail(error);
            return false;
        }
    }

    /** Afterwards the cache's texture is the one on unit 0. The caller puts back the texture on unit 1. */
    public boolean begin(TerrainCache cache, int underTexture, MapProjection view, double x, double feet, double z, float partial, double sin, double cos) {
        if (!ready()) return false;
        previous = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL20.glUseProgram(program);
        try {
            // Leave unit 1 disabled for fixed-function marker draws that follow this shader.
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            try {
                GL11.glDisable(GL11.GL_TEXTURE_2D);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, underTexture);
            } finally {
                GL13.glActiveTexture(GL13.GL_TEXTURE0);
            }
            cache.look(view, x, feet, z, partial, sin, cos, numbers);
            GL20.glUniform2f(direction, numbers[0], numbers[1]);
            GL20.glUniform4f(elevation, numbers[2], numbers[3], numbers[4], numbers[5]);
            GL20.glUniform3f(ring, numbers[6], numbers[7], numbers[8]);
            GL20.glUniform3f(cutout, numbers[9], numbers[10], numbers[11]);
            return true;
        } catch (RuntimeException | LinkageError error) {
            end();
            fail(error);
            return false;
        }
    }

    public void end() {
        GL20.glUseProgram(previous);
    }

    private void fail(Throwable error) {
        failed = true;
        log.accept("[Minimap] Using flat terrain. " + error.getMessage());
    }

    private void compile() throws IOException {
        int shader = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        int candidate = GL20.glCreateProgram();
        try {
            GL20.glShaderSource(shader, HEAD + text() + TAIL);
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetShaderInfoLog(shader, 1024));
            GL20.glAttachShader(candidate, shader);
            GL20.glLinkProgram(candidate);
            if (GL20.glGetProgrami(candidate, GL20.GL_LINK_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetProgramInfoLog(candidate, 1024));
            direction = GL20.glGetUniformLocation(candidate, "towardCamera");
            elevation = GL20.glGetUniformLocation(candidate, "elevation");
            ring = GL20.glGetUniformLocation(candidate, "ring");
            cutout = GL20.glGetUniformLocation(candidate, "cutout");
            int underside = GL20.glGetUniformLocation(candidate, "underside");
            if (direction < 0 || elevation < 0 || ring < 0 || cutout < 0 || underside < 0)
                throw new IllegalStateException("Missing terrain uniforms");
            int prior = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
            GL20.glUseProgram(candidate);
            try {
                GL20.glUniform1i(underside, 1);
            } finally {
                GL20.glUseProgram(prior);
            }
            GL20.glDetachShader(candidate, shader);
            program = candidate;
        } finally {
            GL20.glDeleteShader(shader);
            if (program == 0) GL20.glDeleteProgram(candidate);
        }
    }
}
