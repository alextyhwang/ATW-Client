package com.atw.renderboost.terrain;

import com.atw.renderboost.MacOptions;

/**
 * No Render Regions while a shader pack is on: each piece of ground has a buffer of its own then.
 *
 * OptiFine closes gaps in a region by moving one piece after each draw, inside the same buffer: each lands where the one before it just came from, and where the
 * graphics card may still be reading for a draw. With Mesa on Vulkan that order is not kept, and a piece ends up with corners of another: holes in the ground
 * and long streaks. A Mac reads each piece back and writes it again, in order, so regions stay there.
 */
public final class RegionChoice {
    /** For a comparison: takes effect with the next change of pack. */
    public static boolean on = !"true".equals(System.getProperty("atw.pack.regions"));
    /** Asked by the threads that build pieces too. So the answer changes only where all pieces are made anew, when no thread builds. */
    private static volatile boolean without;

    private RegionChoice() {}

    /** OptiFine is about to make all pieces. */
    public static void anew() { without = on && !MacOptions.mac() && pack(); }

    /** OptiFine's option, where it asks for it. */
    public static boolean regions(boolean option) { return option && !without; }

    private static boolean pack() {
        try { return (boolean) Class.forName("net.optifine.Config").getMethod("isShaders").invoke(null); }
        catch (ReflectiveOperationException | LinkageError other) { return false; }
    }
}
