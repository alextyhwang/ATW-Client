package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** A number typed beside a slider: what counts as one, what the slider then takes, and what ends the typing. */
class NumbersTest {
    @AfterEach void leave() { NumberBox.cancel(); }

    @Test void aCommaAPercentSignAndAUnitAreFineAndNonsenseIsNot() {
        for (Object[] each : new Object[][] {{"73", 73.}, {" 73% ", 73.}, {"73 %", 73.}, {"0,37", 0.37}, {"0.37", 0.37}, {".5", 0.5}, {"5.", 5.}, {"-3", -3.}, {"12 chunks", 12.}, {"144fps", 144.}, {"1,25 seconds", 1.25}})
            assertEquals((Double) each[1], Numbers.read((String) each[0]), 1e-9, (String) each[0]);
        for (String nonsense : new String[] {"", " ", "%", "abc", "1.2.3", "12 34", "--5", "5-", "0x10", "1e", "."}) assertTrue(Double.isNaN(Numbers.read(nonsense)) || nonsense.equals("1e"), nonsense);
    }

    @Test void theFieldBeginsWithTheNumberOfTheWords() {
        assertEquals("73", Numbers.said("73%"));
        assertEquals("0.75", Numbers.said("0,75 seconds"));
        assertNull(Numbers.said("Off"));
        assertEquals("0", Numbers.field(0, 0, at -> (int) (at * 100), now -> now == 0 ? "Off" : now + "%"));
        assertEquals("", Numbers.field(260, 1, at -> (int) (at * 26) * 10, now -> now == 260 ? "Unlimited" : now + " FPS"));
        assertNull(Numbers.field("fast", 0, at -> "fast", now -> now));
    }

    private static Integer frames(double wanted) { return Numbers.nearest(wanted, at -> 10 + 10 * (int) Math.round(at * 25), now -> (now - 10) / 250., now -> now == 260 ? "Unlimited" : now + " fps"); }

    @Test void outOfRangeIsTheNearestThereIs() {
        assertEquals(140, frames(144));
        assertEquals(10, frames(-5));
        assertEquals(260, frames(1000), "more than the last number is no limit");
        assertEquals(Integer.valueOf(2), Numbers.<Integer>nearest(0, at -> 2 + (int) Math.round(at * 30), now -> (now - 2) / 30., now -> now + " chunks"));
        assertEquals(Integer.valueOf(32), Numbers.<Integer>nearest(99, at -> 2 + (int) Math.round(at * 30), now -> (now - 2) / 30., now -> now + " chunks"));
    }

    @Test void theExactNumberCountsWhereTheSettingKeepsIt() {
        // Minecraft's sensitivity: 0 to 1, said as 0 to 200 %.
        assertEquals(0.365, Numbers.nearest(73, at -> at, now -> now, now -> Math.round(now * 200) + "%"), 1e-9);
        assertEquals(0.3625, Numbers.nearest(72.5, at -> at, now -> now, now -> Math.round(now * 200) + "%"), 1e-9);
        assertEquals(1, Numbers.nearest(500, at -> at, now -> now, now -> Math.round(now * 200) + "%"), 1e-9);
        assertEquals(1.37, Numbers.nearest(1.37, at -> at * 4, now -> now / 4, now -> String.format(java.util.Locale.ROOT, "%.2f", now)), 1e-9);
        // One that only keeps quarters.
        assertEquals(0.25, Numbers.nearest(30, at -> Math.round(at * 4) / 4., now -> now, now -> Math.round(now * 100) + "%"), 1e-9);
        // Chat opacity says 10 to 100 %.
        double opacity = Numbers.nearest(55, at -> at, now -> now, now -> Math.round((now * 0.9 + 0.1) * 100) + "%");
        assertEquals(55, Math.round((opacity * 0.9 + 0.1) * 100));
    }

    @Test void minecraftsOwnOptionsTakeWhatIsTyped() {
        assertEquals(0.365f, GameOptions.typed("SENSITIVITY", 73, 0, 1), 1e-6);
        assertEquals(1, GameOptions.typed("SENSITIVITY", 900, 0, 1));
        assertEquals(144, GameOptions.typed("FRAMERATE_LIMIT", 144, 0, 260), "between two steps of the slider");
        assertEquals(10, GameOptions.typed("FRAMERATE_LIMIT", 0, 0, 260));
        assertEquals(97, GameOptions.typed("FOV", 97.4, 30, 110));
        assertEquals(8, GameOptions.typed("AF_LEVEL", 7, 1, 16));
        assertEquals(0.5f, GameOptions.typed("CHAT_OPACITY", 55, 0, 1), 1e-6);
        assertEquals(1, GameOptions.typed("CHAT_WIDTH", 320, 0, 1), 1e-6);
    }

    private static List<Double> typed(String number, Runnable end) {
        List<Double> taken = new ArrayList<>();
        NumberBox.begin("slider", "50", taken::add);
        assertTrue(NumberBox.open("slider") && TextBox.typing());
        NumberBox.BOX.set(number);
        end.run();
        assertFalse(NumberBox.open() || TextBox.typing());
        return taken;
    }

    @Test void enterAndAClickElsewhereTakeItAndEscapeDoesNot() {
        Runnable enter = () -> NumberBox.typed((char) 13, 28, false, true), escape = () -> NumberBox.typed((char) 27, 1, true, false);
        assertEquals(List.of(73.), typed("73%", enter));
        assertEquals(List.of(0.5), typed("0,5", NumberBox::clicked));
        assertEquals(List.of(), typed("73", escape));
        assertEquals(List.of(), typed("nothing", enter));
        assertEquals(List.of(), typed("50", enter), "untouched, so a rounded number changes nothing");
        // Another slider's number takes the first one's.
        List<Double> first = new ArrayList<>();
        NumberBox.begin("one", "1", first::add);
        NumberBox.BOX.set("2");
        NumberBox.begin("two", "3", number -> { });
        assertEquals(List.of(2.), first);
        assertTrue(NumberBox.open("two") && !NumberBox.open("one"));
    }
}
