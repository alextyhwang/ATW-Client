package com.atw.modern.game;

import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** The game asks of each player whether they are a spectator and alive before it looks how far away they are. The other way round the answer is the same. */
public final class NearPlayer {
    /** Can change while the game runs. */
    public static boolean distanceFirst = Boolean.parseBoolean(System.getProperty("atw.distanceFirst", com.atw.modern.Atw.AFTER_TICK));

    private static boolean told;

    private NearPlayer() {}

    public static boolean any(Level level, double x, double y, double z, double within) {
        if (!told) com.atw.modern.Atw.log("Spawners look " + (distanceFirst ? "how far away a player is first" : "at players as the game does"));
        told = true;
        if (!distanceFirst) return level.hasNearbyAlivePlayer(x, y, z, within);
        for (Player player : level.players()) {
            if ((within < 0 || player.distanceToSqr(x, y, z) < within * within) && EntitySelector.NO_SPECTATORS.test(player) && EntitySelector.LIVING_ENTITY_STILL_ALIVE.test(player)) return true;
        }
        return false;
    }
}
