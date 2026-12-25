package com.atw.modern.game;

import com.atw.optimalzone.map.AfterTick;
import net.minecraft.client.multiplayer.ClientLevel;

/** Drips, sparks and quiet sounds of blocks around the player. The game looks for them at some 1,300 random places in each tick; here it does so once for each tick too, two frames later. */
public final class RandomBlocks {
    /** Off: in the tick itself. Can change while the game runs. */
    public static boolean later = Boolean.parseBoolean(System.getProperty("atw.randomBlocksLater", "false"));
    private static final AfterTick after = new AfterTick(1, RandomBlocks::look);
    private static ClientLevel level;
    private static int x, y, z;

    private RandomBlocks() {}

    /** In the place of the game's own call. */
    public static void tick(ClientLevel in, int atX, int atY, int atZ) {
        after.rest();
        level = in;
        x = atX;
        y = atY;
        z = atZ;
        after.begin(later);
    }

    public static void frame() { after.frame(); }

    /** Not for a world that was left in between. */
    private static void look() {
        ClientLevel in = level;
        level = null;
        if (in != null && in == Mc.mc().level) in.animateTick(x, y, z);
    }
}
