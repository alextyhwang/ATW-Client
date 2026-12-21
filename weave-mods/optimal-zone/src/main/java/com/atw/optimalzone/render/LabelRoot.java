package com.atw.optimalzone.render;

import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Team;

/** The second display name is used only as an emptiness test. Never reuse the actual label. */
public final class LabelRoot {
    public interface Player {}
    public interface Client {}
    public interface Remote {}

    private static boolean reported;

    private LabelRoot() {}

    static boolean admitted(Object entity) {
        return entity instanceof Player && entity instanceof Client && entity instanceof Remote
                && entity.getClass() == EntityOtherPlayerMP.class;
    }

    public static boolean nonempty(Object entity) {
        if (!admitted(entity)) return false;
        EntityOtherPlayerMP player = (EntityOtherPlayerMP) entity;
        Team team = player.getTeam();
        if (team != null && team.getClass() != ScorePlayerTeam.class) return false;
        String text = ScorePlayerTeam.formatPlayerName(team, player.getName());
        if (text == null || text.isEmpty()) return false;
        if (!reported) {
            reported = true;
            System.out.println("[ATW Overlay] Using live team text for Lunar label root");
        }
        return true;
    }
}
