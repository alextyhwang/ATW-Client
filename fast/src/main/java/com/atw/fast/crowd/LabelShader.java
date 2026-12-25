package com.atw.fast.crowd;

/**
 * Labels that face the eye. One place per label and frame (x, y, z from the eye's point, light), everything else stands still in {@link LabelBank}. GLSL 1.20, so
 * that Apple's OpenGL 2.1 takes it too.
 */
public final class LabelShader {
    public static final String[] ATTRIBUTES = {"at", "uv", "tint", "info"};

    /** w of a place that is not drawn in this frame. */
    public static final float HIDDEN = -1;

    private LabelShader() {}

    /** Light as the game packs it (sky in the high half, block in the low, 0 to 240 each) in one number of 0 to 255. */
    public static float light(int block, int sky) { return (block >> 4) * 16 + (sky >> 4); }

    public static String vertex(int labels) {
        return "#version 120\n#define LABELS " + labels + "\n"
                + "attribute vec2 at; attribute vec2 uv; attribute vec4 tint; attribute vec2 info;\n"
                + "uniform vec4 places[LABELS]; uniform vec3 right, down; uniform float first, faint, round; uniform sampler2D lightmap;\n"
                + "varying vec4 color; varying vec2 place; varying float letter, away;\n"
                + "void main() {\n"
                + "    float number = info.x - first;\n"
                + "    float sort = mod(info.y, 16.0), rise = (floor(info.y / 16.0) - 2048.0) / 256.0;\n"
                + "    vec4 p = number >= 0.0 && number < float(LABELS) ? places[int(number)] : vec4(-1.0);\n"
                // The plate belongs to the pass through walls only.
                + "    if (p.w < 0.0 || (faint < 0.5 ? sort < 0.5 : sort > 7.5)) { gl_Position = vec4(0.0, 0.0, -2.0, 1.0); color = vec4(0.0); place = vec2(0.0); letter = away = 0.0; return; }\n"
                + "    vec3 out3 = cross(right, down) / length(right);\n"
                + "    vec4 world = vec4(p.xyz + right * at.x + down * at.y + (faint < 0.5 ? out3 * rise : vec3(0.0)), 1.0);\n"
                + "    gl_Position = gl_ModelViewProjectionMatrix * world;\n"
                // A letter and its shadow share a plane. Without this, rounding decides which one is seen.
                + "    float behind = mod(sort, 8.0) > 3.5 ? 1.0 : 0.0, kind = mod(sort, 4.0);\n"
                + "    gl_Position.z += (faint < 0.5 ? behind : 0.0) * 0.000002 * gl_Position.w;\n"
                + "    vec3 eye = (gl_ModelViewMatrix * world).xyz;\n"
                + "    away = round > 0.5 ? length(eye) : abs(eye.z);\n"
                + "    float block = floor(p.w / 16.0);\n"
                + "    vec4 bright = texture2DLod(lightmap, vec2(block + 0.5, p.w - block * 16.0 + 0.5) / 16.0, 0.0);\n"
                + "    color = vec4(tint.rgb * bright.rgb, faint > 0.5 ? tint.a : 1.0);\n"
                + "    letter = kind == 1.0 ? 1.0 : 0.0;\n"
                + "    place = uv;\n"
                + "}\n";
    }

    public static final String FRAGMENT = "#version 120\n"
            + "uniform sampler2D letters; uniform int fog; varying vec4 color; varying vec2 place; varying float letter, away;\n"
            + "void main() {\n"
            + "    vec4 c = color;\n"
            + "    if (letter > 0.5) c *= texture2D(letters, place);\n"
            + "    if (c.a <= 0.1) discard;\n"
            + Fog.APPLY
            + "    gl_FragColor = c;\n"
            + "}\n";
}
