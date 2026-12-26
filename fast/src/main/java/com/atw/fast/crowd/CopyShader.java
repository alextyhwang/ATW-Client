package com.atw.fast.crowd;

import java.util.regex.Pattern;

/**
 * A vertex shader of the newer versions, made to draw copies ({@link Runs}): before its main, everything it reads of a corner gets a second meaning, worked out from the model's
 * corner and the copy's record. The rest of the shader stays as it is, whoever wrote it. The numbers are rounded as the game rounds them when it writes corners itself.
 */
public final class CopyShader {
    /** First place for our attributes. The game's own end before it. */
    private static final int FIRST = 8;

    /** The end of a function that turns a corner's normal, once a, b, c are the rows and x is b cross c. */
    private static final String NORMAL = "    vec3 n = vec3(dot(x, Normal), dot(cross(c, a), Normal), dot(cross(a, b), Normal)) * sign(dot(a, x));\n"
            + "    return trunc(clamp(normalize(n), -1.0, 1.0) * 127.0) / 127.0;\n}\n#define Normal atwNormal()\n";

    private CopyShader() {}

    /** With a record per copy as attributes. Null when this shader is written in a way we do not know. */
    public static String around(String own) { return around(own, true); }

    /** placed: whether the game numbers attributes in the shader. Else it finds them by name, and a number would be wrong. */
    public static String around(String own, boolean placed) { return around(own, false, placed); }

    /** With the places in a uniform block, for versions whose pipelines know no data per copy ({@link Runs#blocks}). */
    public static String blocks(String own) { return around(own, true, true); }

    private static String around(String own, boolean blocks, boolean placed) {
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
        } else for (int i = 0; i < 3; i++) in(more, i, placed, "vec4 AtwRow" + i);
        // Each function reads the attribute itself, because its second meaning begins only after it.
        more.append("vec3 atwPosition() { vec4 p = vec4(Position, 1.0); return vec3(dot(AtwRow0, p), dot(AtwRow1, p), dot(AtwRow2, p)); }\n#define Position atwPosition()\n");
        if (normal) more.append("vec3 atwNormal() {\n    vec3 a = AtwRow0.xyz, b = AtwRow1.xyz, c = AtwRow2.xyz, x = cross(b, c);\n")
                .append(NORMAL);
        if (light) {
            if (!blocks) in(more, 3, placed, "ivec2 AtwLight");
            more.append("ivec2 atwLight() { return max(UV2, AtwLight); }\n#define UV2 atwLight()\n");
        }
        if (flash) {
            if (!blocks) in(more, 4, placed, "ivec2 AtwOverlay");
            more.append("#define UV1 AtwOverlay\n");
        }
        if (!light && reads(head, "Color")) {
            if (!blocks) in(more, 5, placed, "vec4 AtwColor");
            more.append("#define Color AtwColor\n");
        }
        return head + more + own.substring(main);
    }

    /**
     * For {@link Bones}: a corner's red says which part it belongs to and its green how many parts its model has, so a model's own corners need no layout of their own. The number
     * of the copy comes as an attribute, or from the graphics card itself where pipelines know no data per copy.
     */
    public static String bones(String own, boolean numbered) { return bones(own, numbered, true); }

    public static String bones(String own, boolean numbered, boolean placed) {
        int main = own.indexOf("void main()");
        String head = main < 0 ? "" : own.substring(0, main);
        if (!reads(head, "Position") || !reads(head, "Color")) return null;
        StringBuilder more = new StringBuilder("invariant gl_Position;\n");
        more.append("layout(std140) uniform AtwCopies { vec4 AtwCopy[").append(Bones.BLOCK * 4).append("]; };\n");
        if (numbered) in(more, 0, placed, "int AtwNumber"); else more.append("#define AtwNumber gl_InstanceID\n");
        more.append("int atwPart() { ivec2 of = ivec2(Color.rg * 255.0 + 0.5); return (AtwNumber * of.g + of.r) * 4; }\n")
                .append("vec2 atwPair(float both) { return vec2(mod(both, 256.0), floor(both / 256.0)); }\n")
                .append("vec3 atwPosition() { int i = atwPart(); vec4 p = vec4(Position, 1.0); return vec3(dot(AtwCopy[i], p), dot(AtwCopy[i + 1], p), dot(AtwCopy[i + 2], p)); }\n")
                .append("#define Position atwPosition()\n");
        if (reads(head, "Normal")) more.append("vec3 atwNormal() {\n    int i = atwPart();\n    vec3 a = AtwCopy[i].xyz, b = AtwCopy[i + 1].xyz, c = AtwCopy[i + 2].xyz, x = cross(b, c);\n").append(NORMAL);
        if (reads(head, "UV2")) more.append("ivec2 atwLight() { return ivec2(atwPair(AtwCopy[atwPart() + 3].x)); }\n#define UV2 atwLight()\n");
        if (reads(head, "UV1")) more.append("ivec2 atwOverlay() { return ivec2(atwPair(AtwCopy[atwPart() + 3].y)); }\n#define UV1 atwOverlay()\n");
        more.append("vec4 atwColor() { vec4 r = AtwCopy[atwPart() + 3]; return vec4(atwPair(r.z), atwPair(r.w)) / 255.0; }\n#define Color atwColor()\n");
        return head + more + own.substring(main);
    }

    private static boolean reads(String head, String name) { return Pattern.compile("\\bin\\s+(?:highp\\s+)?\\w+\\s+" + name + "\\s*;").matcher(head).find(); }

    private static void in(StringBuilder to, int number, boolean placed, String what) {
        if (placed) to.append("layout(location = ").append(FIRST + number).append(") ");
        to.append("in ").append(what).append(";\n");
    }
}
