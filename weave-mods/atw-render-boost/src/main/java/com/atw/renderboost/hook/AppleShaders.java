package com.atw.renderboost.hook;

import java.util.regex.Pattern;

/**
 * Words in shader packs that a strict driver refuses. Mesa, which also draws 1.8.9 on Windows, wants a newer word asked for.
 * Apple's OpenGL for 1.8.9 knows GLSL 1.20 and nothing newer. Packs written for it still have single words that every other driver lets pass, and OptiFine
 * then draws without the whole stage: black players, blocks without pictures. These words are changed on the way to the driver; the pack's file stays as it is.
 */
public final class AppleShaders {
    private static final Pattern VERSION = Pattern.compile("(?m)^[ \\t]*#[ \\t]*version[ \\t]+1[23]0\\b.*$");
    /** What of 1.30 the packs use, and Apple can do both when asked: whole numbers with a remainder, and values that stay the same over a whole shape. */
    private static final Pattern NEWER = Pattern.compile("(?m)^[ \\t]*(#[ \\t]*version[ \\t]+130\\b|flat[ \\t]+varying\\b)");
    /** Allowed only at the top in 1.20, and Apple's OpenGL does not have it. */
    private static final Pattern IMAGES = Pattern.compile("(?m)^[ \\t]*#[ \\t]*extension[ \\t]+GL_ARB_shader_image_load_store\\b.*$");
    /** OptiFine gives this one as a uniform. As an attribute it is always 0 elsewhere. */
    private static final Pattern BLOCK_ENTITY = Pattern.compile("(?m)^([ \\t]*)attribute([ \\t]+int[ \\t]+blockEntityId[ \\t]*;)");

    private AppleShaders() { }

    private static final Pattern FLAT = Pattern.compile("(?m)^[ \\t]*flat[ \\t]+varying\\b");
    private static final Pattern OLD = Pattern.compile("(?m)^[ \\t]*#[ \\t]*version[ \\t]+120\\b.*$");
    private static final boolean APPLE = System.getProperty("os.name", "").startsWith("Mac");

    static boolean wanted() { return !"false".equals(System.getProperty("atw.apple.shaders")); }

    public static CharSequence fit(CharSequence source) { return APPLE ? apple(source) : asked(source); }

    /** For every other driver: the pack as it is, and "flat" asked for where the version does not have it. */
    static CharSequence asked(CharSequence source) {
        return FLAT.matcher(source).find() ? OLD.matcher(source).replaceFirst("#version 120\n#extension GL_EXT_gpu_shader4 : enable") : source;
    }

    static CharSequence apple(CharSequence source) {
        String text = source.toString();
        if (NEWER.matcher(text).find()) text = VERSION.matcher(text).replaceFirst("#version 120\n#extension GL_EXT_gpu_shader4 : enable");
        text = IMAGES.matcher(text).replaceAll("");
        return BLOCK_ENTITY.matcher(text).replaceAll("$1uniform$2");
    }
}
