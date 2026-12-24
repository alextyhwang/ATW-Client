package com.moonsworth.lunar.genesis.lib.google.common.atw;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.atw.Classic;

/** The way from a class of the 1.8.9 game to ours: Lunar's loader leaves only a few packages to its parent, and this is one. */
public final class Models {
    private static boolean there;
    private static long looked = System.nanoTime() - 2_000_000_000L;

    private Models() {}

    public static Object read(Class<?> reader, InputStream in) throws Throwable {
        return Classic.model(reader, in);
    }

    /** Is there any model of a cosmetic? Not remembered for long, because Lunar may bring some while the game runs. It asks hundreds of times in a row. */
    public static boolean cosmetics() {
        long now = System.nanoTime();
        if (now - looked < 1_000_000_000L) return there;
        try (var all = Files.walk(Path.of(System.getProperty("user.home", ""), ".lunarclient", "textures", "assets", "lunar", "cosmetics", "models"))) {
            there = all.anyMatch(Files::isRegularFile);
        } catch (IOException | RuntimeException none) {
            there = false;
        }
        looked = System.nanoTime();
        return there;
    }

    public static Collection<?> cosmetics(Map<?, ?> all) {
        return cosmetics() ? all.values() : List.of();
    }
}
