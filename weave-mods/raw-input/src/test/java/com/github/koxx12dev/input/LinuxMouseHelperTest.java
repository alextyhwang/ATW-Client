package com.github.koxx12dev.input;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Which movement counts on Linux. No display is needed. */
class LinuxMouseHelperTest {
    private final LinuxRawMotion motion = new LinuxRawMotion();
    private final LinuxMouseHelper helper = new LinuxMouseHelper(motion);

    /** What Minecraft read, then what the helper makes of it. */
    private String seen(int across, int up) {
        helper.deltaX = across;
        helper.deltaY = up;
        helper.choose();
        return helper.deltaX + "," + helper.deltaY;
    }

    @Test
    void minecraftReadsUntilRawMovementArrives() {
        assertEquals("7,3", seen(7, 3));
        assertFalse(helper.works());
        motion.add(5, 2);
        assertEquals("5,-2", seen(9, -4));      // the desktop made 9 of the 5, and down is up in the game
        assertTrue(helper.works());
    }

    @Test
    void partsOfACountAreKept() {
        motion.add(0.6, -0.6);
        assertEquals("0,0", seen(1, 1));
        motion.add(0.6, -0.6);
        assertEquals("1,1", seen(1, 1));
        assertEquals("0,0", seen(0, 0));
    }

    @Test
    void movementInAMenuDoesNotTurnThePlayer() {
        motion.add(400, 90);
        motion.forget();
        assertEquals("2,1", seen(2, 1));
    }

    @Test
    void minecraftTakesOverWhenRawMovementStops() {
        motion.add(1, 0);
        seen(1, 0);
        String last = "";
        for (int i = 0; i < 30; i++) last = seen(4, 0);
        assertEquals("4,0", last);
        assertFalse(helper.works());
        motion.add(3, 0);
        assertEquals("3,0", seen(4, 0));
        assertTrue(helper.works());
    }
}
