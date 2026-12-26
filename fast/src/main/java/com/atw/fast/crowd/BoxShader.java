package com.atw.fast.crowd;

/** Draws {@link Boxes}: bodies with their textures, and the outlines of those who are hidden. GLSL 1.20 with instanced attributes, which Apple's OpenGL 2.1 has as an extension. */
public final class BoxShader {
    /** The first four stand still ({@link Shape#mesh}), the others go forward once per box. */
    public static final String[] ATTRIBUTES = {"corner", "coef", "normal", "inset", "row0", "row1", "row2", "place", "size", "texels", "tint", "state", "hidden", "ground"};
    public static final int STILL = 4;
    /** How far a body that shows through walls comes nearer, in depth of the window: the polygon offset of 1,100,000 units it had before. */
    public static final float NEAR = 0.13113F;
    private static final String NEARER = String.valueOf(NEAR);

    private BoxShader() {}

    private static final String HEAD = "#version 120\n"
            + "attribute vec3 corner; attribute vec4 coef; attribute vec3 normal; attribute vec2 inset;\n"
            + "attribute vec4 row0, row1, row2, place, size; attribute vec2 texels; attribute vec4 tint, state, hidden; attribute float ground;\n"
            + "uniform float round; varying float away; varying vec2 depth;\n"
            + "vec4 stand() { vec4 c = vec4(corner, 1.0); return vec4(dot(row0, c), max(dot(row1, c), ground), dot(row2, c), 1.0); }\n";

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

    /**
     * One of the texts above for {@link People}: what comes with each box there is worked out here from three buffers, four whole numbers a texel, and the matrix is the one of
     * {@link Pose#stand} and {@link Pose#part}. Needs OpenGL 3.3. grown: how much larger than somebody, and 1 for the color of their edge, or x 0 for the bodies themselves.
     */
    public static String people(String text) {
        text = text.replace("#version 120", "#version 330 compatibility");
        if (!text.contains("attribute ")) return text;
        return text.replace("attribute vec4 row0, row1, row2, place, size; attribute vec2 texels; attribute vec4 tint, state, hidden; attribute float ground;\n", PEOPLE).replace("void main() {\n", "void main() {\n    read();\n");
    }

    /** The attributes of {@link #people}: a fifth one, a pair of box and person. */
    public static final String[] PEOPLE_ATTRIBUTES = {"corner", "coef", "normal", "inset", "pair"};

    private static final String PEOPLE = "layout(location = 4) in uint pair;\n"
            + "vec4 row0, row1, row2, place, size, tint, state, hidden; vec2 texels; float ground;\n"
            + "uniform usamplerBuffer stills, persons, parts; uniform vec2 grown; uniform float shining;\n"
            + "vec4 bytes(uint v) { return vec4(uvec4(v, v >> 8, v >> 16, v >> 24) & 255u); }\n"
            + "vec2 halves(uint v) { return vec2(uvec2(v, v >> 16) & 65535u); }\n"
            + "void read() {\n"
            + "    int box = int(pair & 65535u) * 4, who = int(pair >> 16) * 4;\n"
            + "    uvec4 q0 = texelFetch(stills, box), q1 = texelFetch(stills, box + 1), q2 = texelFetch(stills, box + 2), q3 = texelFetch(stills, box + 3);\n"
            + "    uvec4 w0 = texelFetch(persons, who), w1 = texelFetch(persons, who + 1), w2 = texelFetch(persons, who + 2);\n"
            + "    int part = int(w2.z + (q3.z & 255u)) * 2;\n"
            + "    vec3 from = uintBitsToFloat(q0.xyz), large = uintBitsToFloat(uvec3(q0.w, q1.xy)), moved = uintBitsToFloat(uvec3(q1.zw, q2.x)), hangs = uintBitsToFloat(texelFetch(parts, part).xyz), turn = uintBitsToFloat(texelFetch(parts, part + 1).xyz);\n"
            + "    vec4 at = uintBitsToFloat(w0); vec2 way = uintBitsToFloat(w1.xy) * at.w; vec3 c = cos(turn), s = sin(turn);\n"
            + "    mat3 turned = mat3(c.z * c.y, s.z * c.y, -s.y,  c.z * s.y * s.x - s.z * c.x, s.z * s.y * s.x + c.z * c.x, c.y * s.x,  c.z * s.y * c.x + s.z * s.x, s.z * s.y * c.x - c.z * s.x, c.y * c.x);\n"
            + "    mat3 stands = mat3(-way.x, 0.0, way.y,  0.0, -at.w, 0.0,  way.y, 0.0, way.x), whole = stands * turned;\n"
            + "    vec3 to = stands * (hangs + moved) + at.xyz + whole * from;\n"
            + "    row0 = vec4(whole[0].x * large.x, whole[1].x * large.y, whole[2].x * large.z, to.x);\n"
            + "    row1 = vec4(whole[0].y * large.x, whole[1].y * large.y, whole[2].y * large.z, to.y);\n"
            + "    row2 = vec4(whole[0].z * large.x, whole[1].z * large.y, whole[2].z * large.z, to.z);\n"
            + "    hidden = vec4(0.0); ground = -1e9; size = bytes(q2.w); texels = halves(q3.x); state = bytes(w1.z);\n"
            + "    if (grown.x > 0.0) {\n"
            + "        vec3 middle = vec3(at.x, uintBitsToFloat(w2.w), at.z) * (1.0 - grown.x);\n"
            + "        row0 = row0 * grown.x + vec4(0.0, 0.0, 0.0, middle.x); row1 = row1 * grown.x + vec4(0.0, 0.0, 0.0, middle.y); row2 = row2 * grown.x + vec4(0.0, 0.0, 0.0, middle.z);\n"
            + "        uvec4 w3 = texelFetch(persons, who + 3); ground = uintBitsToFloat(grown.y > 0.5 ? w3.x : w3.y);\n"
            + "        place = vec4(at.x, uintBitsToFloat(w2.w), at.z, 0.0); tint = bytes(grown.y > 0.5 ? w2.y : w2.x) / 255.0;\n"
            + "    } else {\n"
            + "        vec4 own = bytes(q3.z); state = vec4(state.xy, own.z > 0.5 ? state.z : 0.0, own.y);\n"
            + "        place = vec4(halves(shining > 0.5 ? w1.w : q2.y), halves(q2.z)); tint = bytes(q3.y) / 255.0;\n"
            + "    }\n"
            + "}\n";
}
