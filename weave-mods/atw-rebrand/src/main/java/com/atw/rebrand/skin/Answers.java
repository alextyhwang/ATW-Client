package com.atw.rebrand.skin;

import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.Display;

/** While the game starts: takes what the system has to say to its window, or Windows calls it "Not responding" and macOS shows the beach ball. */
public final class Answers {
    private static final long PAUSE = 40_000_000L;
    private static volatile boolean over;
    private static long last;

    private Answers() {}

    public static void tick() {
        if (over) return;
        long now = System.nanoTime();
        if (now - last < PAUSE) return;
        Minecraft game = Minecraft.getMinecraft();
        if (game == null || !game.isCallingFromMinecraftThread() || !Display.isCreated()) return;
        last = now;
        // From the first menu on the game does this with every frame.
        if (game.currentScreen != null || game.theWorld != null) { over = true; return; }
        Display.processMessages();
    }
}
