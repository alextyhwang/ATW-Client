package com.atw.optimalzone.map;

/** What the map asks about the loaded world. Each Minecraft answers in its own way; the rest of this package is the same for all. */
public interface Ground {
    int NONE = Integer.MIN_VALUE;

    /** The height of the lowest block a world can have. */
    int bottom();

    /** Whether bedrock covers the world at this place, as in the Nether. */
    boolean roofed(int x, int z);

    boolean loaded(int x, int z);

    /** The highest block that covers the column, from the game's own height map, or NONE. */
    int top(int x, int z);

    /** The highest block of any kind at or below y, or NONE. */
    int below(int x, int y, int z);

    /** The lowest block of the unbroken run that ends at y. */
    int foot(int x, int y, int z);

    /** The color of a block seen from above, as RGB. */
    int color(int x, int y, int z);

    /** One place of the map is done: let go of its chunks. */
    void release();
}
