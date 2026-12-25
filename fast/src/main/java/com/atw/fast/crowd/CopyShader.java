package com.atw.fast.crowd;

import java.util.regex.Pattern;

/**
 * A vertex shader of the newer versions, made to draw copies ({@link Runs}): before its main, everything it reads of a corner gets a second meaning, worked out from the model's
 * corner and the copy's record. The rest of the shader stays as it is, whoever wrote it. The numbers are rounded as the game rounds them when it writes corners itself.
 */
public final class CopyShader {
    /** First place for our attributes. The game's own end before it. */
    private static final int FIRST = 8;

    private CopyShader() {}

    /** With a record per copy as attributes. Null when this shader is written in a way we do not know. */
    public static String around(String own) { return around(own, false); }

    /** With the places in a uniform block, for versions whose pipelines know no data per copy ({@link Runs#blocks}). */
    public static String blocks(String own) { return around(own, true); }

    private static String around(String own, boolean blocks) {
        int main = own.indexOf("void main()");
        String head = main < 0 ? "" : own.substring(0, main);
        if (!reads(head, "Position")) return null;
        // Only the outline takes its color from the copy: it has no light of its own.
        boolean light = reads(head, "UV2"), flash = reads(head, "UV1"), normal = reads(head, "Normal");
        StringBuilder more = new StringBuilder();
        // Some things are drawn twice at the very same depth, by different shaders.
        more.append("invariant gl_Position;\n");
        if (blocks) {
            more.append("layout(std140) uniform AtwCopies { vec4 AtwCopy[").append(Runs.BLOCK * 4).append("]; };\n");
            for (int i = 0; i < 3; i++) more.append("#define AtwRow").append(i).append(" AtwCopy[gl_InstanceID * 4 + ").append(i).append("]\n");
            more.append("#define AtwLight ivec2(AtwCopy[gl_InstanceID * 4 + 3].xy)\n#define AtwOverlay ivec2(AtwCopy[gl_InstanceID * 4 + 3].zw)\n#define AtwColor AtwCopy[gl_InstanceID * 4 + 3]\n");
        } else for (int i = 0; i < 3; i++) in(more, i, "vec4 AtwRow" + i);
        // Each function reads the attribute itself, because its second meaning begins only after it.
        more.append("vec3 atwPosition() { vec4 p = vec4(Position, 1.0); return vec3(dot(AtwRow0, p), dot(AtwRow1, p), dot(AtwRow2, p)); }\n#define Position atwPosition()\n");
        if (normal) more.append("vec3 atwNormal() {\n    vec3 a = AtwRow0.xyz, b = AtwRow1.xyz, c = AtwRow2.xyz, x = cross(b, c);\n")
                .append("    vec3 n = vec3(dot(x, Normal), dot(cross(c, a), Normal), dot(cross(a, b), Normal)) * sign(dot(a, x));\n")
                .append("    return trunc(clamp(normalize(n), -1.0, 1.0) * 127.0) / 127.0;\n}\n#define Normal atwNormal()\n");
        if (light) {
            if (!blocks) in(more, 3, "ivec2 AtwLight");
            more.append("ivec2 atwLight() { return max(UV2, AtwLight); }\n#define UV2 atwLight()\n");
        }
        if (flash) {
            if (!blocks) in(more, 4, "ivec2 AtwOverlay");
            more.append("#define UV1 AtwOverlay\n");
        }
        if (!light && reads(head, "Color")) {
            if (!blocks) in(more, 5, "vec4 AtwColor");
            more.append("#define Color AtwColor\n");
        }
        return head + more + own.substring(main);
    }

    private static boolean reads(String head, String name) { return Pattern.compile("\\bin\\s+(?:highp\\s+)?\\w+\\s+" + name + "\\s*;").matcher(head).find(); }

    private static void in(StringBuilder to, int number, String what) { to.append("layout(location = ").append(FIRST + number).append(") in ").append(what).append(";\n"); }
}
