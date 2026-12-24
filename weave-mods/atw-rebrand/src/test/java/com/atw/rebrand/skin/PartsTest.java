package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The bar of the Mods page and the side of a pack in windows of many sizes: nothing touches or leaves its place. */
class PartsTest {
    @AfterEach void back() {
        Paint.pretended = null;
        Paint.marks = null;
        Paint.s = 1;
    }

    @Test void theBarOfTheModsPageKeepsClearOfTheSearch() {
        Set<String> wrong = new TreeSet<>();
        for (float[] window : RowCheck.WINDOWS) for (boolean fabric : new boolean[] {true, false}) {
            Paint.pretended = window;
            Paint.roomy(true);
            List<String> names = fabric ? ModSections.NAMES : ModSections.NAMES.stream().filter(name -> !name.equals(ModSections.YOURS)).toList();
            ModSections<String> sections = new ModSections<>();
            Scroll scroll = new Scroll();
            sections.lay(names, name -> name, false, 100, scroll);
            List<Paint.Mark> marks = RowCheck.drawn(() -> {
                Page.line(ModSections.HINT, ModsWindow.LEFT + ModsWindow.INSET + 34, ModsWindow.MIDDLE, Type.BAR, -1);
                sections.bar(names, 1187, scroll, () -> {}, () -> {});
            });
            assertTrue(marks.size() > names.size() + 2);
            String found = RowCheck.touching(marks, ModsWindow.LEFT, 1190);
            if (found != null) wrong.add((int) window[0] + "x" + (int) window[1] + " " + names.size() + ": " + found);
            float room = ModSections.room(names, 1187);
            if (Page.width(ModSections.HINT, Type.BAR) > room) wrong.add((int) window[0] + "x" + (int) window[1] + " leaves " + room + " to the search");
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    private static String pack(String name, String about, boolean active, boolean warn) {
        return "{\"kind\":\"pack\",\"name\":[{\"text\":\"" + name + "\",\"color\":-1,\"bold\":false}],\"version\":\"1.20.5 - 1.21.11\",\"what\":\"Skyblock items and blocks\",\"note\":\"Downloads\",\"description\":\"" + about + "\",\"usable\":true,\"active\":"
                + active + ",\"warn\":" + warn + ",\"warning\":\"" + (warn ? "Some textures may be missing in 1.21.11." : "") + "\",\"path\":\"C:/packs/" + name + ".zip\",\"id\":\"" + name + active + warn + "\",\"key\":\"k\",\"installed\":\"\"}";
    }

    @Test void theSideOfAPackHoldsEverythingInEveryWindow() throws Exception {
        PackLink link = new PackLink();
        List<String> rows = new ArrayList<>();
        for (String name : new String[] {"One", "ATW's Pack [16x] - Copy", "A_very_long_name_without_any_spaces_in_it_v1.9.3", "Several quite long words that fill more than two lines of the side"})
            for (String about : new String[] {"", "Short", "A description that goes on for a good while, with everything its author wanted to say about each texture, and then some more"})
                for (int state = 0; state < 4; state++) rows.add(pack(name, about, (state & 1) == 0, (state & 2) == 0));
        link.take("{\"is\":\"rows\",\"packs\":[],\"incompatible\":[],\"rows\":[" + String.join(",", rows) + "]}");
        Set<String> wrong = new TreeSet<>();
        for (float[] window : RowCheck.WINDOWS) {
            Paint.pretended = window;
            Paint.roomy(true);
            for (PackLink.Row row : link.state().rows()) {
                link.look(row.path);
                link.take("{\"is\":\"size\",\"path\":\"" + row.path + "\",\"text\":\"100 MB\"}");
                PackLooks.Look plain = new PackLooks.Look(row.path, null, List.of(), List.of(), null);
                for (PackLooks.Look look : new PackLooks.Look[] {null, plain}) {
                    List<Paint.Mark> marks = RowCheck.drawn(() -> PackSide.draw(link, row, look, true));
                    String found = RowCheck.touching(marks, PackSide.LEFT, PackSide.LEFT + PackSide.WIDTH);
                    for (Paint.Mark mark : marks) if (mark.y() + mark.height() > Paint.y(ModsWindow.END)) found = mark.words() + " is below the window";
                    if (found != null) wrong.add((int) window[0] + "x" + (int) window[1] + " " + row.plain() + " active=" + row.active + ": " + found);
                }
            }
        }
        assertTrue(wrong.isEmpty(), wrong.size() + ":\n" + String.join("\n", wrong.stream().limit(30).toList()));
    }
}
