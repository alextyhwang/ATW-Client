package com.moonsworth.lunar.genesis.lib.google.common.atw;

import java.io.InputStream;
import net.fabricmc.loader.atw.Classic;

/** The way from a class of the 1.8.9 game to ours: Lunar's loader leaves only a few packages to its parent, and this is one. */
public final class Models {
    private Models() {}

    public static Object read(Class<?> reader, InputStream in) throws Throwable {
        return Classic.model(reader, in);
    }
}
