package com.atw.rebrand.skin;

/** What the window's title and the corner of the menus say, in every Minecraft version. The launcher knows the number. */
public final class Version {
    public static final String NAME = "ATW Client " + System.getProperty("atw.version", "1.0.0");

    private Version() {}
}
