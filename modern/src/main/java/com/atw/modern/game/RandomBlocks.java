package com.atw.modern.game;

import com.atw.modern.Atw;
import com.atw.optimalzone.map.AfterTick;
import net.minecraft.client.multiplayer.ClientLevel;

/** Drips, sparks and quiet sounds of blocks around the player. The game looks for them at some 1,300 random places in each tick; here it does so once for each tick too, two frames later. */
public final class RandomBlocks {
    /** Off: in the tick itself. Can change while the game runs. */
    public static boolean later = Boolean.parseBoolean(System.getProperty("atw.randomBlocksLater", com.atw.modern.Atw.AFTER_TICK));
    private static final AfterTick after = new AfterTick(1, RandomBlocks::look);
    private static ClientLevel level;
    private static int x, y, z;
    private static boolean told;

    private RandomBlocks() {}

    /** In the place of the game's own call. */
    public static void tick(ClientLevel in, int atX, int atY, int atZ) {
        if (!told) Atw.log("Random blocks " + (later ? "two frames after their tick" : "in their tick"));
        told = true;
        after.rest();
        level = in;
        x = atX;
        y = atY;
        z = atZ;
        after.begin(later);
    }

    public static void frame() { after.frame(); }

    /** Not for a world that was left in between. While the game leaves one, its level is still there but the game mode, which the look asks for, is gone. */
    private static void look() {
        ClientLevel in = level;
        level = null;
        if (in != null && in == Mc.mc().level && Mc.mc().gameMode != null) in.animateTick(x, y, z);
    }
}
