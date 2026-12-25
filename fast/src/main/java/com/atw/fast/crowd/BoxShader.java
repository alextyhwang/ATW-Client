package com.atw.fast.crowd;

/** Draws {@link Boxes}: bodies with their textures, and the outlines of those who are hidden. GLSL 1.20 with instanced attributes, which Apple's OpenGL 2.1 has as an extension. */
public final class BoxShader {
    /** The first four stand still ({@link Shape#mesh}), the others go forward once per box. */
    public static final String[] ATTRIBUTES = {"corner", "coef", "normal", "inset", "row0", "row1", "row2", "place", "size", "texels", "tint", "state", "hidden"};
    public static final int STILL = 4;
    /** How far a body that shows through walls comes nearer, in depth of the window: the polygon offset of 1,100,000 units it had before. */
    public static final float NEAR = 0.13113F;
    private static final String NEARER = String.valueOf(NEAR);

    private BoxShader() {}

    private static final String HEAD = "#version 120\n"
            + "attribute vec3 corner; attribute vec4 coef; attribute vec3 normal; attribute vec2 inset;\n"
            + "attribute vec4 row0, row1, row2, place, size; attribute vec2 texels; attribute vec4 tint, state, hidden;\n"
            + "uniform float round; varying float away; varying vec2 depth;\n"
            + "vec4 stand() { vec4 c = vec4(corner, 1.0); return vec4(dot(row0, c), dot(row1, c), dot(row2, c), 1.0); }\n";

    /** Shining armor, over what was drawn just before at exactly the same depth. Its records hold the time in ticks where the atlas place stands, and the size of the model's texture as texels. */
    public static final String SHINE_VERTEX;

    public static final String VERTEX = HEAD
            + "invariant gl_Position;\n"
            + "uniform vec2 atlas; uniform sampler2D lightmap;\n"
            + "varying vec2 uv; varying vec4 color, behind; varying vec3 bright; varying vec2 marks;\n"
            + "void main() {\n"
            + "    vec4 world = stand();\n"
            + "    vec4 clip = gl_ModelViewProjectionMatrix * world;\n"
            + "    depth = clip.zw;\n"
            + "    float through = mod(state.w, 2.0);\n"
            + "    gl_Position = vec4(clip.xy, clip.z - (through * " + NEARER + " + size.w * 0.0000004) * clip.w, clip.w);\n"
            + "    vec3 n = normalize(gl_NormalMatrix * vec3(dot(row0.xyz, normal), dot(row1.xyz, normal), dot(row2.xyz, normal)));\n"
            // The two lamps of the game's RenderHelper.
            + "    vec3 lamps = gl_LightModel.ambient.rgb + gl_LightSource[0].diffuse.rgb * max(0.0, dot(n, gl_LightSource[0].position.xyz))\n"
            + "        + gl_LightSource[1].diffuse.rgb * max(0.0, dot(n, gl_LightSource[1].position.xyz));\n"
            + "    color = vec4(min(tint.rgb * lamps, vec3(1.0)), tint.a);\n"
            + "    vec2 texel = place.zw + vec2(coef.x * size.z + coef.y * size.x, coef.z * size.z + coef.w * size.y);\n"
            // A little inside its own picture, so that rounding never takes a texel of the neighbor.
            + "    uv = (place.xy + texel * texels / 256.0 + inset * 0.02) / atlas;\n"
            + "    bright = texture2DLod(lightmap, (state.xy + 8.0) / 256.0, 0.0).rgb;\n"
            + "    behind = hidden;\n"
            + "    marks = vec2(state.z / 255.0, floor(state.w / 2.0));\n"
            + "    vec3 eye = (gl_ModelViewMatrix * world).xyz;\n"
            + "    away = round > 0.5 ? length(eye) : abs(eye.z);\n"
            + "}\n";

    static {
        String skins = "    uv = (place.xy + texel * texels / 256.0 + inset * 0.02) / atlas;\n", lit = "    color = vec4(min(tint.rgb * lamps, vec3(1.0)), tint.a);\n";
        SHINE_VERTEX = VERTEX.replace(lit, "    color = tint;\n").replace("uniform vec2 atlas;", "uniform vec3 way;").replace(skins,
                // way: cosine and sine of the picture's turn, and how fast it moves.
                "    vec2 at = texel / texels + vec2(0.0, (place.x + place.y / 65536.0) * way.z);\n    uv = vec2(way.x * at.x - way.y * at.y, way.y * at.x + way.x * at.y) / 3.0;\n");
    }

    public static final String FRAGMENT = "#version 120\n"
            + "uniform sampler2D skins, world; uniform vec4 flash; uniform vec2 screen; uniform int fog;\n"
            + "varying vec2 uv; varying vec4 color, behind; varying vec3 bright; varying vec2 marks, depth; varying float away;\n"
            + "void main() {\n"
            + "    vec4 c = texture2D(skins, uv) * color;\n"
            + "    if (c.a <= 0.1) discard;\n"
            + "    c.rgb = mix(c.rgb, flash.rgb, flash.a * marks.x) * bright;\n"
            + Fog.APPLY
            + "    if (behind.a > 0.0 && depth.x / depth.y * 0.5 + 0.5 > texture2D(world, gl_FragCoord.xy / screen).r) c.rgb = mix(c.rgb, behind.rgb * bright, behind.a);\n"
            + "    if (mod(marks.y, 2.0) > 0.5) c.a = 1.0;\n"
            + "    gl_FragColor = c;\n"
            + "}\n";

    /**
     * Outlines, in two goes. Behind the world (others 0): all boxes of one living thing lie at one depth, a block behind its middle, so that its own body stands before
     * them. Behind other living things (others 1), with the depth test turned round: a block before its middle, so that only what stands nearer than that hides it.
     */
    public static final String OUTLINE_VERTEX = HEAD
            + "uniform sampler2D lightmap; uniform float others; varying vec4 color; varying float always;\n"
            + "void main() {\n"
            + "    vec4 world = stand();\n"
            + "    vec4 clip = gl_ModelViewProjectionMatrix * world;\n"
            + "    depth = clip.zw;\n"
            + "    always = mod(floor(state.w / 4.0), 2.0) > 0.5 ? 1.0 : state.w > 7.5 ? 0.5 : 0.0;\n"
            + "    float middle = (gl_ModelViewMatrix * vec4(place.xyz, 1.0)).z;\n"
            + "    vec4 plane = gl_ProjectionMatrix * vec4(0.0, 0.0, others > 0.5 ? min(middle + 1.0, -0.06) : middle - 1.0, 1.0);\n"
            + "    gl_Position = vec4(clip.xy, (always > 0.75 ? -0.999 : max(-0.999, plane.z / plane.w - " + NEARER + ")) * clip.w, clip.w);\n"
            + "    color = vec4(tint.rgb * texture2DLod(lightmap, (state.xy + 8.0) / 256.0, 0.0).rgb, tint.a);\n"
            + "    vec3 eye = (gl_ModelViewMatrix * world).xyz;\n"
            + "    away = round > 0.5 ? length(eye) : abs(eye.z);\n"
            + "}\n";

    public static final String OUTLINE_FRAGMENT = "#version 120\n"
            + "uniform sampler2D world; uniform vec2 screen; uniform int fog; uniform float others; varying vec4 color; varying float always, away; varying vec2 depth;\n"
            + "void main() {\n"
            + "    if (always < 0.75 && others < 0.5 && depth.x / depth.y * 0.5 + 0.5 <= texture2D(world, gl_FragCoord.xy / screen).r) discard;\n"
            + "    vec4 c = color;\n"
            + Fog.APPLY
            + "    gl_FragColor = c;\n"
            + "}\n";

    /**
     * The same shapes, drawn before the crowd and right on the world with the depth test turned round: they show behind its surface, and whoever stands before that is drawn
     * over them later. No copy of the world's depth and no depth of their own. With others 1 only those who are nothing but a shape ({@link Boxes#WHOLE}), for gaps.
     */
    public static final String EARLY_VERTEX = HEAD
            + "uniform sampler2D lightmap; uniform float others; varying vec4 color;\n"
            + "void main() {\n"
            + "    vec4 world = stand();\n"
            + "    depth = vec2(0.0);\n"
            + "    gl_Position = others > 0.5 && state.w < 7.5 ? vec4(0.0, 0.0, -2.0, 1.0) : gl_ModelViewProjectionMatrix * world;\n"
            + "    color = vec4(tint.rgb * texture2DLod(lightmap, (state.xy + 8.0) / 256.0, 0.0).rgb, tint.a);\n"
            + "    vec3 eye = (gl_ModelViewMatrix * world).xyz;\n"
            + "    away = round > 0.5 ? length(eye) : abs(eye.z);\n"
            + "}\n";

    public static final String EARLY_FRAGMENT = "#version 120\n"
            + "uniform int fog; varying vec4 color; varying float away;\n"
            + "void main() {\n"
            + "    vec4 c = color;\n"
            + Fog.APPLY
            + "    gl_FragColor = c;\n"
            + "}\n";

    /**
     * Shapes in place of bodies behind walls. A pixel lies where the world's own surface is, so it only shows where nobody of the crowd stands before that. Somebody
     * who is nothing but a shape ({@link Boxes#WHOLE}) also shows in a gap of the wall, at their own depth.
     */
    public static final String FLAT_FRAGMENT = "#version 120\n"
            + "uniform sampler2D world; uniform vec2 screen; uniform int fog; uniform float others; varying vec4 color; varying float always, away; varying vec2 depth;\n"
            + "void main() {\n"
            + "    float wall = texture2D(world, gl_FragCoord.xy / screen).r, own = depth.x / depth.y * 0.5 + 0.5;\n"
            + "    if (own <= wall) { if (always < 0.25) discard; gl_FragDepth = always > 0.75 ? 0.0 : own; }\n"
            + "    else gl_FragDepth = always > 0.75 ? 0.0 : wall - 0.000001;\n"
            + "    vec4 c = color;\n"
            + Fog.APPLY
            + "    gl_FragColor = c;\n"
            + "}\n";
}
