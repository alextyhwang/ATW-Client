package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

/** Which of Lunar's settings are shown, and that their words never name it. scripts/tests/test_settings_shown.py checks the list itself. */
class OfferedTest {
    @Test void whatIsShutIsNotOffered() {
        for (String id : new String[] {"general/friendsMenu", "controls/friendMenuKey", "general/emote3Keybind", "Emote Wheel", "markers/lunarFriends", "general/popupLocation"}) assertTrue(Offered.out(id), id);
        for (String id : new String[] {"general/renderEmotes", "general/showCloak", "general/cloak", "controls/modMenu", "options.fov", "general/achievements", "general/sortingOptions"}) assertFalse(Offered.out(id), id);
    }

    @Test void noWordsNameLunar() {
        assertTrue(Offered.out("general/nametagLogo") && Offered.out("general/tabLogo"));
        assertEquals("The badge beside the names of some players.", Offered.text("general/nametagBadge", "An option to toggle LC badges in nametags"));
        assertEquals("Show nametag badge", Offered.name("general/nametagBadge", "Show nametag badge"));
        assertEquals("Use it instead of the client's menu", Offered.plain("Use it instead of Lunar Client's menu"));
        assertEquals("Client friends", Offered.name("new/one", "Lunar friends"));
        assertEquals("The client's plugin", Offered.plain("Lunar's plugin"));
        assertEquals("Lunarian CLC", Offered.plain("Lunarian CLC"));
        assertNull(Offered.plain(null));
    }
}
