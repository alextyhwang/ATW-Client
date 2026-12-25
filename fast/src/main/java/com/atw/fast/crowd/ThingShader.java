package com.atw.fast.crowd;

/** Draws {@link Things}, lit as the fixed pipeline lights an item. GLSL 1.20 with instanced attributes. */
public final class ThingShader {
    /** The first four belong to the model, the others go forward once per thing. */
    public static final String[] ATTRIBUTES = {"at", "paint", "uv", "normal", "row0", "row1", "row2", "state"};
    public static final int STILL = 4;

    private ThingShader() {}

    public static final String VERTEX = "#version 120\ninvariant gl_Position;\n"
            + "attribute vec3 at; attribute vec4 paint; attribute vec2 uv; attribute vec3 normal; attribute vec4 row0, row1, row2, state;\n"
            + "uniform sampler2D lightmap; uniform float round; varying vec2 place; varying vec4 color; varying vec3 bright; varying float away;\n"
            + "void main() {\n"
            + "    vec4 c = vec4(at, 1.0), world = vec4(dot(row0, c), dot(row1, c), dot(row2, c), 1.0), clip = gl_ModelViewProjectionMatrix * world;\n"
            + "    gl_Position = vec4(clip.xy, clip.z - mod(state.w, 2.0) * " + BoxShader.NEAR + " * clip.w, clip.w);\n"
            // Normals go with the inverse of the matrix: its cofactors have the same direction.
            + "    vec3 a = row0.xyz, b = row1.xyz, d = row2.xyz, x = cross(b, d);\n"
            + "    vec3 turned = vec3(dot(x, normal), dot(cross(d, a), normal), dot(cross(a, b), normal)) * sign(dot(a, x));\n"
            + "    vec3 n = normalize(gl_NormalMatrix * turned);\n"
            + "    vec3 lamps = gl_LightModel.ambient.rgb + gl_LightSource[0].diffuse.rgb * max(0.0, dot(n, gl_LightSource[0].position.xyz))\n"
            + "        + gl_LightSource[1].diffuse.rgb * max(0.0, dot(n, gl_LightSource[1].position.xyz));\n"
            + "    color = vec4(min(paint.rgb * lamps, vec3(1.0)), paint.a);\n"
            + "    place = uv;\n"
            + "    bright = texture2DLod(lightmap, (state.xy + 8.0) / 256.0, 0.0).rgb;\n"
            + "    vec3 eye = (gl_ModelViewMatrix * world).xyz;\n"
            + "    away = round > 0.5 ? length(eye) : abs(eye.z);\n"
            + "}\n";

    /** What shines, once more at exactly the same depth. way: cosine and sine of the picture's turn, and how far it has moved. */
    public static final String SHINE_VERTEX = VERTEX.replace("uniform float round;", "uniform float round; uniform vec3 way; uniform vec4 tint;")
            .replace("    color = vec4(min(paint.rgb * lamps, vec3(1.0)), paint.a);\n", "    color = tint;\n")
            .replace("    place = uv;\n", "    place = 8.0 * vec2(way.x * uv.x - way.y * uv.y + way.z, way.y * uv.x + way.x * uv.y);\n");

    public static final String FRAGMENT = "#version 120\n"
            + "uniform sampler2D blocks; uniform int fog; varying vec2 place; varying vec4 color; varying vec3 bright; varying float away;\n"
            + "void main() {\n"
            + "    vec4 c = texture2D(blocks, place) * color;\n"
            + "    if (c.a <= 0.1) discard;\n"
            + "    c.rgb *= bright;\n"
            + Fog.APPLY
            + "    gl_FragColor = c;\n"
            + "}\n";
}
