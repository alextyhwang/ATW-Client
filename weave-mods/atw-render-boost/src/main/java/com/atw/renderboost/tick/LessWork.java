package com.atw.renderboost.tick;

import java.util.List;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EntitySelectors;
import net.minecraft.world.World;

/** Housekeeping that Lunar and Minecraft do on every tick, done when it is needed. What a player sees and what the server is told stay the same. */
public final class LessWork {
    /** Each can change while the game runs. */
    public static boolean letters = on("letters"), lines = on("lines"), clouds = on("clouds");
    /** Lines nobody drew for ten seconds are thrown away. They are looked for so often, in ticks. */
    private static final int EVERY = 20;

    private LessWork() {}

    private static boolean on(String name) { return Boolean.parseBoolean(System.getProperty("atw.renderboost.tick." + name, "false")); }

    /** Whether Lunar's own font makes its random letters now, or when scrambled text asks for them. */
    public static boolean lettersNow() { return !letters; }

    /** Whether the font goes through its lines now. One with scrambled text has to go after each tick, or it would stand still. */
    public static boolean linesNow(long tick, boolean scrambled) { return !lines || scrambled || tick % EVERY == 0; }

    /** World.getClosestPlayerToEntity for a cloud, which asked of each player whether they are a spectator before it looked how far away they are. */
    public static EntityPlayer nearest(World world, Entity cloud, double within) {
        if (!clouds) return world.getClosestPlayerToEntity(cloud, within);
        List<EntityPlayer> players = world.playerEntities;
        EntityPlayer nearest = null;
        double best = within < 0 ? Double.POSITIVE_INFINITY : within * within;
        for (int i = 0; i < players.size(); i++) {
            EntityPlayer player = players.get(i);
            double far = player.getDistanceSq(cloud.posX, cloud.posY, cloud.posZ);
            if (far < best && EntitySelectors.NOT_SPECTATING.apply(player)) {
                best = far;
                nearest = player;
            }
        }
        return nearest;
    }
}
