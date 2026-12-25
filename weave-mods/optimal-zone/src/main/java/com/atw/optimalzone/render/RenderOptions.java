package com.atw.optimalzone.render;

/** Read once before Weave transforms the target classes. No game class dependencies. */
public final class RenderOptions {
    // The same switch as Render Boost's MacOptions: on a Mac these paths are on too, with Apple's OpenGL 2.1.
    private static final boolean MAC = mac(System.getProperty("os.name", ""), System.getProperty("atw.mac.fast", "true"));
    private static final boolean ZINK = MAC || "zink".equals(System.getenv("GALLIUM_DRIVER"));
    /** Not on Zink, where nobody measured it. */
    public static final boolean STENCIL_AREA = enabled("ATW_STENCIL_AREA", MAC);
    public static final boolean GPU_BODY = enabled("ATW_GPU_BODY", ZINK && !"1".equals(System.getenv("ATW_BODY_BATCH")));
    public static final boolean GPU_OBSERVE = enabled("ATW_GPU_OBSERVE", ZINK);
    public static final boolean INSTANCED_MASK = enabled("ATW_INSTANCED_MASK", ZINK);
    public static final boolean JOIN_SKIN = enabled("ATW_JOIN_SKIN", ZINK);
    public static final boolean DUAL_RESOLVE = enabled("ATW_DUAL_RESOLVE", ZINK);
    public static final boolean SHADER_RESOLVE = enabled("ATW_SHADER_RESOLVE", ZINK);
    public static final boolean FAST_LABELS = enabled("ATW_FAST_LABELS", ZINK);
    public static final boolean FAST_LABEL_ROOT = enabled("ATW_FAST_LABEL_ROOT", ZINK);
    public static final boolean CACHE_LABEL_BRIDGE = enabled("ATW_CACHE_LABEL_BRIDGE", ZINK);
    /**
     * The hooks for crowds, on every driver: nothing here knows yet what OpenGL can do. {@code crowd.Labels} and {@code crowd.GlBoxes} ask it once the window is there, and
     * whatever it cannot do, the game draws as before.
     */
    public static final boolean CROWD = enabled("ATW_CROWD", true);
    public static final boolean CROWD_NAMES = CROWD && enabled("ATW_CROWD_NAMES", true);
    /** Lunar is asked about somebody less often while nothing about them changes. */
    public static final boolean CROWD_CALM = enabled("ATW_CROWD_CALM", true);
    public static final boolean CROWD_BODIES = CROWD && enabled("ATW_CROWD_BODIES", true);
    /** Heads on stands and things that shine. */
    public static final boolean CROWD_HEADS = CROWD_BODIES && enabled("ATW_CROWD_HEADS", true);
    /** Shapes behind walls before the bodies: no copy of the world's depth. */
    public static final boolean CROWD_EARLY = CROWD_BODIES && enabled("ATW_CROWD_EARLY", true);
    /** Under a shader pack too, drawn with its programs. */
    public static final boolean CROWD_PACKS = CROWD_BODIES && enabled("ATW_CROWD_PACKS", true);
    /** One call for all of it where our Metal library draws. */
    public static final boolean CROWD_DIRECT = CROWD && enabled("ATW_CROWD_DIRECT", true);
    /** One record for each person, and the graphics chip works out how they stand: with the Metal library and with OpenGL 3.3. Otherwise a record for each box. */
    public static final boolean CROWD_PEOPLE = CROWD_BODIES && enabled("ATW_CROWD_PEOPLE", true);
    public static final boolean CROWD_OUTLINES = CROWD_BODIES && enabled("ATW_CROWD_OUTLINES", true);
    public static final boolean FAST_TERRAIN = enabled("ATW_FAST_TERRAIN", false);

    private RenderOptions() {}

    static boolean mac(String system, String wanted) { return system.startsWith("Mac") && (wanted.equals("true") || java.util.Arrays.asList(wanted.split(",")).contains("players")); }

    /** Where our faster paths are on unless a variable says otherwise. */
    public static boolean fast() { return ZINK; }

    private static boolean enabled(String key, boolean fallback) {
        String value = System.getenv(key);
        return value == null ? fallback : "1".equals(value);
    }
}
