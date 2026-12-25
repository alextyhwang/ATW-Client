package com.atw.renderboost.load;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import net.minecraft.server.MinecraftServer;

/** Two places where Minecraft 1.8.9 stands still or does not start at all, and need not. */
public final class Leaving {
    private Leaving() {}

    /**
     * Leaving a world of one's own. The game gives its server a last task and waits for it without end. The server may have noticed that the player is gone and be past its last look at the tasks:
     * then nobody ever does this one. What it is for, saying goodbye to the players, the server does by itself when it ends.
     */
    public static Object farewell(Future<?> task, MinecraftServer server) {
        boolean asked = false;
        while (true) try {
            // Once more after the server has ended its last round: it may just have done it.
            boolean over = !server.isServerRunning();
            return task.get(over ? 100 : 20, TimeUnit.MILLISECONDS);
        } catch (TimeoutException wait) {
            if (!server.isServerRunning() && asked) {
                System.out.println("[ATW Render Boost] The world's server was gone already; the game goes on");
                return null;
            }
            asked = !server.isServerRunning();
        } catch (InterruptedException | ExecutionException other) {
            System.out.println("[ATW Render Boost] Leaving a world: " + other);
            return null;
        }
    }

    /** The list of known players is an empty file when the computer stopped while it was written. Without this the game cannot start until somebody deletes it. */
    public static List<?> known(List<?> players) { return players == null ? new java.util.ArrayList<Object>() : players; }
}
