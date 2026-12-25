package com.atw.fast.crowd;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A vertex shader of the newer versions, made to draw copies ({@link Runs}): what it reads as a corner's place, normal and light is worked out from the model's corner and the
 * copy's record. The shader itself stays as it is, whoever wrote it. The numbers are rounded as the game rounds them when it writes corners itself.
 */
public final class CopyShader {
    /** First place for our attributes. The game's own end before it. */
    private static final int FIRST = 8;

    private CopyShader() {}

    /** Null when this shader is written in a way we do not know. */
    public static String around(String own) {
        String text = own;
        boolean[] there = new boolean[5];
        String[] names = {"Position", "Normal", "UV1", "UV2", "Color"};
        int end = 0;
        for (int i = 0; i < names.length; i++) {
            Matcher found = Pattern.compile("\\bin\\s+(?:highp\\s+)?(\\w+)\\s+" + names[i] + "\\s*;").matcher(text);
            if (!found.find()) continue;
            there[i] = true;
            text = text.substring(0, found.start()) + "in " + found.group(1) + " AtwOwn" + names[i] + ";" + text.substring(found.end());
        }
        if (!there[0]) return null;
        int main = text.indexOf("void main()");
        if (main < 0) return null;
        StringBuilder more = new StringBuilder();
        String[] records = {"vec4 AtwRow0", "vec4 AtwRow1", "vec4 AtwRow2", "ivec2 AtwLight", "ivec2 AtwOverlay", "vec4 AtwColor"};
        // Only the outline takes its color from the copy: it has no light of its own.
        boolean outline = !there[3];
        for (int i = 0; i < records.length; i++) {
            if (i == 3 && outline || i == 4 && !there[2] || i == 5 && !outline) continue;
            more.append("layout(location = ").append(FIRST + i).append(") in ").append(records[i]).append(";\n");
        }
        more.append("vec3 atwPosition() { vec4 p = vec4(AtwOwnPosition, 1.0); return vec3(dot(AtwRow0, p), dot(AtwRow1, p), dot(AtwRow2, p)); }\n#define Position atwPosition()\n");
        if (there[1]) more.append("vec3 atwNormal() {\n    vec3 a = AtwRow0.xyz, b = AtwRow1.xyz, c = AtwRow2.xyz, x = cross(b, c);\n")
                .append("    vec3 n = vec3(dot(x, AtwOwnNormal), dot(cross(c, a), AtwOwnNormal), dot(cross(a, b), AtwOwnNormal)) * sign(dot(a, x));\n")
                .append("    return trunc(clamp(normalize(n), -1.0, 1.0) * 127.0) / 127.0;\n}\n#define Normal atwNormal()\n");
        if (there[2]) more.append("#define UV1 AtwOverlay\n");
        if (there[3]) more.append("#define UV2 max(AtwOwnUV2, AtwLight)\n");
        if (there[4]) more.append(outline ? "#define Color AtwColor\n" : "#define Color AtwOwnColor\n");
        return text.substring(0, main) + more + text.substring(main);
    }
}
