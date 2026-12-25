package com.atw.fast.crowd;

/**
 * Turns the records of {@link Boxes} and {@link Things} into finished corners, for whoever draws with programs of their own, such as a shader pack. The graphics card works them out
 * once a frame and keeps them (transform feedback, points, one for each corner), and the shadow map and the picture draw the same buffer. A corner has {@link #STRIDE} bytes, laid
 * out as OptiFine does it (SVertexFormat, SVertexBuilder.calcNormal):
 * <pre>
 *  0  float3   place seen from the eye's point, not turned
 * 12  ubyte4   color, red first
 * 16  float2   u v
 * 24  short2   block and sky light
 * 28  byte3    normal, and one empty
 * 32  float2   u v in the middle of the face
 * 40  short4   direction in which u grows, and on which side v does
 * 48  short4   what kind of block it is: 0
 * </pre>
 */
public final class CornerShader {
    public static final int STRIDE = 56, COLOR = 12, UV = 16, LIGHT = 24, NORMAL = 28, MIDDLE = 32, TANGENT = 40, ENTITY = 48;
    /** What transform feedback writes, one behind the other. */
    public static final String[] OUT = {"outAt", "outColor", "outUv", "outLight", "outNormal", "outMiddle", "outTangent", "outEntity"};

    /** Of a box: the first ones stand still ({@link #mesh}), the others go forward once per box. */
    public static final String[] BOX = {"corner", "coef", "normal", "inset", "middle", "along", "row0", "row1", "row2", "place", "size", "texels", "tint", "state"};
    public static final int BOX_STILL = 6, BOX_FLOATS = 20;
    /** Of a thing: its corner ({@link Things}), what {@link #extras} adds, then once per thing. */
    public static final String[] THING = {"at", "paint", "uv", "normal", "middle", "along", "row0", "row1", "row2", "state"};
    public static final int THING_STILL = 6, EXTRA = 24;

    private CornerShader() {}

    private static final String HEAD = "#version 130\n"
            + "in vec4 row0, row1, row2, state;\n"
            + "out vec3 outAt; flat out uint outColor; out vec2 outUv; flat out uint outLight; flat out uint outNormal; out vec2 outMiddle; flat out uvec2 outTangent; flat out uvec2 outEntity;\n"
            + "uint bytes(vec4 v) { uvec4 b = uvec4(v * 255.0 + 0.5); return b.x | b.y << 8 | b.z << 16 | b.w << 24; }\n"
            // Rounded toward 0, as Java does it.
            + "uint small(vec3 v) { ivec3 b = ivec3(v * 127.0) & 255; return uint(b.x | b.y << 8 | b.z << 16); }\n"
            + "uint pair(vec2 v) { ivec2 s = ivec2(v * 32767.0) & 65535; return uint(s.x | s.y << 16); }\n"
            + "vec3 stand(vec3 p) { vec4 c = vec4(p, 1.0); return vec3(dot(row0, c), dot(row1, c), dot(row2, c)); }\n"
            + "vec3 turned(vec3 v) { return vec3(dot(row0.xyz, v), dot(row1.xyz, v), dot(row2.xyz, v)); }\n"
            + "void rest(vec3 n, vec3 t, float side) {\n"
            + "    outLight = uint(state.x) | uint(state.y) << 16; outNormal = small(n); outTangent = uvec2(pair(t.xy), pair(vec2(t.z, side))); outEntity = uvec2(0u);\n"
            + "    gl_Position = vec4(0.0);\n"
            + "}\n";

    /**
     * Bodies and armor. With way.w 1 the moving picture of what shines on them: then the place in the atlas holds the time in ticks, texels the size of the model's texture, and way
     * the cosine and sine of the picture's turn and how fast it moves. One program for both, because the shine is drawn where the depth is the same to the last bit.
     */
    public static final String BODY = HEAD
            + "in vec3 corner, normal; in vec4 coef, middle, along, place, size, tint; in vec2 inset, texels; uniform vec2 atlas; uniform vec4 way;\n"
            + "vec2 texel(vec4 c) { return place.zw + vec2(c.x * size.z + c.y * size.x, c.z * size.z + c.w * size.y); }\n"
            + "vec2 moved(vec2 at) { at = at / texels + vec2(0.0, (place.x + place.y / 65536.0) * way.z); return vec2(way.x * at.x - way.y * at.y, way.y * at.x + way.x * at.y) / 3.0; }\n"
            + "void main() {\n"
            + "    outAt = stand(corner);\n"
            // Of parts in one plane the one with the later turn is seen: a little nearer to the eye, along the way it is looked at, as far as the depth can tell apart there.
            + "    outAt -= outAt * min(0.01, size.w * 0.000004 * length(outAt));\n"
            + "    outColor = bytes(tint);\n"
            + "    outUv = (place.xy + texel(coef) * texels / 256.0 + inset * 0.02) / atlas;\n"
            + "    outMiddle = (place.xy + texel(middle) * texels / 256.0) / atlas;\n"
            + "    if (way.w > 0.5) { outUv = moved(texel(coef)); outMiddle = moved(texel(middle)); }\n"
            + "    rest(normalize(turned(normal)), normalize(turned(along.xyz)), along.w * mirrored());\n"
            + "}\n";

    /** Things in hands and on heads. With way.w 1 what shines on them, in the color tint: way holds the cosine and sine of the picture's turn and how far it has moved. */
    public static final String ITEM = HEAD
            + "in vec3 at, normal; in vec4 paint, along; in vec2 uv, middle; uniform vec4 way, tint;\n"
            + "vec2 moved(vec2 p) { return 8.0 * vec2(way.x * p.x - way.y * p.y + way.z, way.y * p.x + way.x * p.y); }\n"
            + "void main() {\n"
            + "    outAt = stand(at); outColor = bytes(paint); outUv = uv; outMiddle = middle;\n"
            + "    if (way.w > 0.5) { outColor = bytes(tint); outUv = moved(uv); outMiddle = moved(middle); }\n"
            // Normals go with the inverse of the matrix: its cofactors have the same direction.
            + "    vec3 a = row0.xyz, b = row1.xyz, d = row2.xyz, x = cross(b, d);\n"
            + "    vec3 n = vec3(dot(x, normal), dot(cross(d, a), normal), dot(cross(a, b), normal)) * sign(dot(a, x));\n"
            + "    rest(normalize(n), normalize(turned(along.xyz)), along.w * mirrored());\n"
            + "}\n";

    /** A box that is mirrored has its texture the other way round, and so the side on which v grows. */
    private static final String MIRRORED = "float mirrored() { return dot(row0.xyz, cross(row1.xyz, row2.xyz)) < 0.0 ? -1.0 : 1.0; }\n";

    /** With what all of them need. */
    public static String source(String shader) { return shader.replace("void rest(", MIRRORED + "void rest("); }

    /** 24 corners of the unit cube: those of {@link Shape#mesh}, then the middle of the face as coefficients, and where u grows with the side of v. */
    public static float[] mesh() {
        float[] from = Shape.mesh(), out = new float[Shape.CORNERS * BOX_FLOATS];
        int each = from.length / Shape.CORNERS;
        for (int face = 0; face < 6; face++) {
            float[] middle = new float[4], at = new float[12], uv = new float[8];
            for (int c = 0; c < 4; c++) {
                int i = (face * 4 + c) * each;
                for (int k = 0; k < 4; k++) middle[k] += from[i + 3 + k] / 4;
                for (int k = 0; k < 3; k++) at[c * 3 + k] = from[i + k];
                // Any box does: the directions are the same for all.
                uv[c * 2] = from[i + 3] * 2 + from[i + 4] * 3;
                uv[c * 2 + 1] = from[i + 5] * 2 + from[i + 6] * 5;
            }
            float[] along = along(at, uv);
            for (int c = 0; c < 4; c++) {
                int i = (face * 4 + c) * each, to = (face * 4 + c) * BOX_FLOATS;
                System.arraycopy(from, i, out, to, each);
                System.arraycopy(middle, 0, out, to + each, 4);
                System.arraycopy(along, 0, out, to + each + 4, 4);
            }
        }
        return out;
    }

    /** Of four corners: the direction in which u grows, and 1 or -1 for the side on which v does, as SVertexBuilder.calcNormal works it out. */
    static float[] along(float[] p, float[] uv) {
        float[] n = cross(less(p, 2, 0), less(p, 3, 1)), a = less(p, 1, 0), b = less(p, 2, 0);
        float u1 = uv[2] - uv[0], v1 = uv[3] - uv[1], u2 = uv[4] - uv[0], v2 = uv[5] - uv[1], d = u1 * v2 - u2 * v1, r = d != 0 ? 1 / d : 1;
        float[] t = new float[3], s = new float[3];
        for (int k = 0; k < 3; k++) { t[k] = (v2 * a[k] - v1 * b[k]) * r; s[k] = (u1 * b[k] - u2 * a[k]) * r; }
        float[] side = cross(t, n);
        float length = (float) Math.sqrt(t[0] * t[0] + t[1] * t[1] + t[2] * t[2]);
        if (length == 0) length = 1;
        return new float[]{t[0] / length, t[1] / length, t[2] / length, s[0] * side[0] + s[1] * side[1] + s[2] * side[2] < 0 ? -1 : 1};
    }

    private static float[] less(float[] p, int a, int b) { return new float[]{p[a * 3] - p[b * 3], p[a * 3 + 1] - p[b * 3 + 1], p[a * 3 + 2] - p[b * 3 + 2]}; }
    private static float[] cross(float[] a, float[] b) { return new float[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]}; }

    /** For each corner of a thing's faces {@link #EXTRA} bytes: the middle of its face's u v, then where u grows with the side of v. meshes is {@link Things#meshes}. */
    public static java.nio.ByteBuffer extras(java.nio.ByteBuffer meshes) {
        int corners = meshes.remaining() / Things.CORNER;
        java.nio.ByteBuffer out = java.nio.ByteBuffer.allocateDirect(corners * EXTRA).order(java.nio.ByteOrder.nativeOrder());
        float[] p = new float[12], uv = new float[8];
        for (int first = 0; first + 3 < corners; first += 4) {
            float u = 0, v = 0;
            for (int c = 0; c < 4; c++) {
                int at = meshes.position() + (first + c) * Things.CORNER;
                for (int k = 0; k < 3; k++) p[c * 3 + k] = meshes.getFloat(at + k * 4);
                u += uv[c * 2] = meshes.getFloat(at + 16);
                v += uv[c * 2 + 1] = meshes.getFloat(at + 20);
            }
            float[] along = along(p, uv);
            for (int c = 0; c < 4; c++) { out.putFloat(u / 4).putFloat(v / 4); for (float x : along) out.putFloat(x); }
        }
        out.flip();
        return out;
    }
}
