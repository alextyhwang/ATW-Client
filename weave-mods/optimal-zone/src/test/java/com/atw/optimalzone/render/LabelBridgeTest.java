package com.atw.optimalzone.render;

import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LabelBridgeTest {
    @Test void immediateTeamRankAndColorChangesInvalidateTheComponent() {
        ScorePlayerTeam team = new ScorePlayerTeam(new Scoreboard(), "red");
        team.setNamePrefix("§c[VIP] ");
        Object player = new Object();
        UUID id = new UUID(1, 2);
        String text = ScorePlayerTeam.formatPlayerName(team, "Alex");
        LabelBridge.Entry entry = new LabelBridge.Entry(player, 17, id, "Alex", text, null, new Object());
        assertTrue(entry.matches(player, 17, id, "Alex", ScorePlayerTeam.formatPlayerName(team, "Alex"), null));
        team.setNamePrefix("§a[VIP] ");
        assertFalse(entry.matches(player, 17, id, "Alex", ScorePlayerTeam.formatPlayerName(team, "Alex"), null));
        team.setNamePrefix("§c[MVP] ");
        assertFalse(entry.matches(player, 17, id, "Alex", ScorePlayerTeam.formatPlayerName(team, "Alex"), null));
        team.setNamePrefix("§c[VIP] ");
        team.setNameSuffix(" §b★");
        assertFalse(entry.matches(player, 17, id, "Alex", ScorePlayerTeam.formatPlayerName(team, "Alex"), null));
    }

    @Test void identityHoverAndClickInputsMustStillMatch() {
        Object player = new Object();
        UUID id = new UUID(1, 2);
        LabelBridge.Entry entry = new LabelBridge.Entry(player, 1, id, "A", "AB", null, new Object());
        assertFalse(entry.matches(new Object(), 1, id, "A", "AB", null));
        assertFalse(entry.matches(player, 2, id, "A", "AB", null));
        assertFalse(entry.matches(player, 1, new UUID(1, 3), "A", "AB", null));
        assertFalse(entry.matches(player, 1, id, "AB", "AB", null));
        assertFalse(entry.matches(player, 1, id, "A", "AB", "Player"));
    }

    @Test void directSlotsExpireOnTickWorldChangeAndUnload() {
        LabelBridge cache = new LabelBridge();
        Object world = new Object();
        var slot = new LabelBridge.Entry(new Object(), 0, new UUID(0, 1), "A", "A", null, new Object());
        cache.begin(world, 1);
        cache.put(-1, slot);
        cache.begin(world, 1);
        assertSame(slot, cache.get(-1));
        cache.begin(world, 2);
        assertNull(cache.get(-1));
        cache.put(-1, slot);
        cache.begin(new Object(), 2);
        assertNull(cache.get(-1));
        cache.put(-1, slot);
        cache.begin(null, 0);
        assertNull(cache.get(-1));
        assertNull(LabelBridge.lookup(new Object()));
    }
}
