package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The mods and their settings among the results of the Settings tab. */
class FoundModsTest {
    @AfterEach void back() {
        Paint.pretended = null;
        Paint.marks = null;
        Paint.s = 1;
    }

    private static FoundMods.Entry entry(String id, String name, String mod, Boolean on, String locked) {
        return new FoundMods.Entry(id, name, "", mod) {
            @Override Boolean on() { return on; }

            @Override void flip() {}

            @Override void open() {}

            @Override String locked() { return locked; }
        };
    }

    private static List<String> found(String typed) {
        List<FoundMods.Entry> mods = List.of(entry("fps", "FPS", "", true, ""), entry("atw-aim", "Aim Point", "", true, ""), entry("atw-outlines", "Player Outlines", "", true, "")), inside = new ArrayList<>();
        for (String mod : List.of("fps", "cps", "ping", "clock")) inside.add(entry(mod + "/scale", "Scale", mod, null, ""));
        inside.add(entry("atw-outlines/Show invisible players", "Show invisible players", "Player Outlines", true, ""));
        inside.add(entry("atw-outlines/Show players through walls", "Show players through walls", "Player Outlines", true, ""));
        inside.add(entry("scoreboard/numbers", "Hide numbers", "Scoreboard", true, ""));
        return Search.rows(typed, search -> FoundMods.find(search, mods, inside)).stream().map(each -> each.name + (each.hit.also().isEmpty() ? "" : " (" + each.hit.also() + ")")).toList();
    }

    @Test void modsComeBeforeTheirSettings() {
        assertEquals(List.of("Player Outlines (chams)", "Show players through walls (chams)"), found("chams"));
        assertEquals(List.of("Aim Point (optimal zone)"), found("optimal zone"));
        assertEquals(List.of("Show invisible players"), found("invisible"));
        assertEquals(List.of("Show invisible players"), found("invisibel"));
        assertEquals(List.of("Hide numbers (red numbers)"), found("red numbers"));
        assertEquals(List.of(), found("scale"), "four mods have one");
        assertEquals(List.of(), found("zzz"));
    }

    @Test void noPartOfARowTouchesAnother() {
        Set<String> wrong = new TreeSet<>();
        for (float[] window : RowCheck.WINDOWS) {
            Paint.pretended = window;
            Paint.roomy(true);
            for (String name : List.of("FPS", "Show players through walls", "Hide first person potion effect particles")) for (String mod : List.of("", "Player Outlines", "Hypixel Bedwars Upgrade Display"))
                for (Boolean on : new Boolean[] {null, true}) for (String locked : List.of("", "Locked by server")) for (String also : List.of("", "see through walls")) {
                    FoundMods.Entry entry = entry("x", name, mod, on, locked);
                    String touching = RowCheck.touching(RowCheck.drawn(() -> Columns.also(also, () -> FoundMods.draw(entry, 300, action -> action))), ModSide.START, Columns.RIGHT);
                    if (touching != null) wrong.add((int) window[0] + " " + name + "/" + mod + "/" + on + "/" + locked + ": " + touching);
                }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + " rows:\n" + String.join("\n", wrong.stream().limit(20).toList()));
    }
}
