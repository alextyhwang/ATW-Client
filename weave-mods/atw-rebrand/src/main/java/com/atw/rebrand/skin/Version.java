package com.atw.rebrand.skin;

/** What the window's title and the corner of the menus say, in every Minecraft version. The launcher knows the number. */
public final class Version {
    /** What a server is told. */
    public static final String BRAND = "ATW Client";
    public static final String NAME = "ATW Client " + System.getProperty("atw.version", "1.0.0");
    /** For the window's title, where several versions can stand side by side in the taskbar. */
    public static final String TITLE = NAME + (System.getProperty("atw.minecraft") == null ? "" : " - Minecraft " + System.getProperty("atw.minecraft"));

    private Version() {}

    /** The F3 screen shows the file of the effect in use. Without the name in front it says what it is. */
    public static String shader(String file) { return file == null ? null : file.replace("/lunar_", "/"); }
}
