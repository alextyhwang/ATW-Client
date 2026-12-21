package com.atw.optimalzone.render;

/** Read once before Weave transforms the target classes. No game class dependencies. */
public final class RenderOptions {
    private static final boolean ZINK = "zink".equals(System.getenv("GALLIUM_DRIVER"));
    public static final boolean GPU_BODY = enabled("ATW_GPU_BODY", ZINK && !"1".equals(System.getenv("ATW_BODY_BATCH")));
    public static final boolean GPU_OBSERVE = enabled("ATW_GPU_OBSERVE", ZINK);
    public static final boolean INSTANCED_MASK = enabled("ATW_INSTANCED_MASK", ZINK);
    public static final boolean JOIN_SKIN = enabled("ATW_JOIN_SKIN", ZINK);
    public static final boolean DUAL_RESOLVE = enabled("ATW_DUAL_RESOLVE", ZINK);
    public static final boolean SHADER_RESOLVE = enabled("ATW_SHADER_RESOLVE", ZINK);
    public static final boolean FAST_LABELS = enabled("ATW_FAST_LABELS", ZINK);
    public static final boolean FAST_LABEL_ROOT = enabled("ATW_FAST_LABEL_ROOT", ZINK);
    public static final boolean CACHE_LABEL_BRIDGE = enabled("ATW_CACHE_LABEL_BRIDGE", ZINK);
    public static final boolean FAST_TERRAIN = enabled("ATW_FAST_TERRAIN", false);

    private RenderOptions() {}

    private static boolean enabled(String key, boolean fallback) {
        String value = System.getenv(key);
        return value == null ? fallback : "1".equals(value);
    }
}
