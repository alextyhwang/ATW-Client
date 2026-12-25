package com.atw.fast.crowd;

/** The fixed pipeline's fog, in a shader. The uniform fog holds OpenGL's own number of the mode, 0 for none. */
final class Fog {
    static final String APPLY = "    if (fog != 0) {\n"
            + "        float thick = away * gl_Fog.density;\n"
            + "        float left = fog == 9729 ? (gl_Fog.end - away) * gl_Fog.scale : fog == 2049 ? exp(-thick * thick) : exp(-thick);\n"
            + "        c.rgb = mix(gl_Fog.color.rgb, c.rgb, clamp(left, 0.0, 1.0));\n"
            + "    }\n";
    private Fog() {}
}
