package com.moonsworth.lunar.genesis.lib.google.common.atw;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.atw.Classic;

/** The way from a class of the 1.8.9 game to ours: Lunar's loader leaves only a few packages to its parent, and this is one. */
public final class Models {
    private Models() {}

    public static Object read(Class<?> reader, InputStream in) throws Throwable {
        return Classic.model(reader, in);
    }

    /** Is there any model of a cosmetic? Looked up each time, because Lunar may bring some while the game runs. */
    public static boolean cosmetics() {
        return Files.isDirectory(Path.of(System.getProperty("user.home", ""), ".lunarclient", "textures", "assets", "lunar", "cosmetics", "models"));
    }

    public static Collection<?> cosmetics(Map<?, ?> all) {
        return cosmetics() ? all.values() : List.of();
    }
}
