package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

/** One compatibility-profile fragment pass over the existing nearest-filtered terrain texture. */
final class DioramaShader {
    // The alpha byte holds the top of each block column. Zero means no surface.
    // Walk cell boundaries front to back so a diagonal, one-texel bridge cannot be skipped.
    private static final String SOURCE = """
            #version 120
            uniform sampler2D terrain;
            uniform vec2 towardCamera;
            uniform vec4 elevation; // feet, texels per block, nearest and farthest offsets
            void main() {
                vec2 origin = gl_TexCoord[0].xy * 256.0;
                float entry = elevation.z;
                vec2 start = origin + entry * towardCamera;
                vec2 cell = floor(start);
                vec2 stepDir = -sign(towardCamera);
                vec2 stride = 1.0 / max(abs(towardCamera), vec2(0.000001));
                vec2 edge = (0.5 + stepDir * (cell + 0.5 - start)) * stride;
                float light = 1.0;
                bool gap = false;
                // Even +/-200 blocks span less than 20 texels after compression.
                for (int i = 0; i < 32; ++i) {
                    float leave = elevation.z - min(edge.x, edge.y);
                    vec4 column = texture2D(terrain, (cell + 0.5) / 256.0);
                    float h = clamp(column.a * 255.0 - elevation.x, -200.0, 200.0);
                    float top = (0.93 * clamp(h, -6.0, 6.0) + 0.07 * h) * elevation.y;
                    if (column.a > 0.0 && top >= leave) {
                        float below = top - entry;
                        // A bridge over void gets a short lip instead of a wall to the floor.
                        if (!gap || below < elevation.y * 1.5) {
                            float shade = below > 0.0001 ? light : 1.0;
                            gl_FragColor = vec4(column.rgb * shade, 240.0 / 255.0);
                            return;
                        }
                    }
                    if (leave < elevation.w) break;
                    gap = column.a == 0.0 || (gap && top > entry);
                    entry = leave;
                    light = edge.x < edge.y ? 0.60 : 0.77;
                    vec2 crossed = step(edge.xy, edge.yx);
                    cell += crossed * stepDir;
                    edge += crossed * stride;
                }
                vec4 ground = texture2D(terrain, origin / 256.0);
                gl_FragColor = vec4(ground.a == 0.0 ? ground.rgb : vec3(16,16,24) / 255.0, 240.0 / 255.0);
            }
            """;

    private int program, direction, elevation, previous;
    private boolean failed;

    boolean begin(MapProjection view, double feet, double sin, double cos, double blocksPerSample,
                  int minHeight, int maxHeight) {
        if (failed) return false;
        if (program == 0) {
            try {
                compile();
            } catch (RuntimeException | LinkageError error) {
                failed = true;
                OptimalZoneMod.log("[Minimap] Using flat terrain. " + error.getMessage());
                return false;
            }
        }
        previous = GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM);
        GL20.glUseProgram(program);
        try {
            float slope = (float) (view.lift / view.depth / blocksPerSample);
            GL20.glUniform2f(direction, (float) sin, (float) -cos);
            // Empty sky and void outside the cached height bounds need no traversal.
            float near = (float) MapProjection.relief(maxHeight - feet) * slope;
            float far = (float) MapProjection.relief(minHeight - feet) * slope;
            GL20.glUniform4f(elevation, (float) feet, slope, near + 0.001F, far - 1.501F * slope);
            return true;
        } catch (RuntimeException | LinkageError error) {
            end();
            failed = true;
            OptimalZoneMod.log("[Minimap] Using flat terrain. " + error.getMessage());
            return false;
        }
    }

    void end() {
        GL20.glUseProgram(previous);
    }

    private void compile() {
        if (!GLContext.getCapabilities().OpenGL20) throw new IllegalStateException("GLSL unavailable");
        int shader = GL20.glCreateShader(GL20.GL_FRAGMENT_SHADER);
        int candidate = GL20.glCreateProgram();
        try {
            GL20.glShaderSource(shader, SOURCE);
            GL20.glCompileShader(shader);
            if (GL20.glGetShaderi(shader, GL20.GL_COMPILE_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetShaderInfoLog(shader, 1024));
            GL20.glAttachShader(candidate, shader);
            GL20.glLinkProgram(candidate);
            if (GL20.glGetProgrami(candidate, GL20.GL_LINK_STATUS) == 0)
                throw new IllegalStateException(GL20.glGetProgramInfoLog(candidate, 1024));
            direction = GL20.glGetUniformLocation(candidate, "towardCamera");
            elevation = GL20.glGetUniformLocation(candidate, "elevation");
            if (direction < 0 || elevation < 0) throw new IllegalStateException("Missing terrain uniforms");
            GL20.glDetachShader(candidate, shader);
            program = candidate;
        } finally {
            GL20.glDeleteShader(shader);
            if (program == 0) GL20.glDeleteProgram(candidate);
        }
    }
}
