package com.atw.renderboost.ground;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Random;
import org.junit.jupiter.api.Test;

class GroundTest {
    @Test void piecesSideBySideBecomeOneDraw() {
        Ground.Ranges group = new Ground.Ranges();
        group.add(100, 40, false);
        group.add(140, 60, false);
        group.add(60, 40, false);
        group.add(300, 4, false);
        assertEquals(2, group.n);
        assertEquals(60, group.first[0]);
        assertEquals(140, group.count[0]);
        assertEquals(300, group.first[1]);
    }

    @Test void waterKeepsItsOrder() {
        Ground.Ranges group = new Ground.Ranges();
        group.add(100, 40, true);
        // Lies before the last one in memory, but has to be drawn after it.
        group.add(60, 40, true);
        assertEquals(2, group.n);
        group.add(100, 8, true);
        assertEquals(2, group.n);
        assertEquals(48, group.count[1]);
    }

    @Test void manyPiecesFit() {
        Ground.Ranges group = new Ground.Ranges();
        for (int i = 0; i < 5000; i++) group.add(i * 100, 4, false);
        assertEquals(5000, group.n);
        assertEquals(499_900, group.first[4999]);
    }

    /** Along any line of sight the number of region cells away from the camera's never falls. That makes it an order for water too. */
    @Test void cellsAreInOrderAlongEveryLineOfSight() {
        Random random = new Random(7);
        for (int line = 0; line < 2000; line++) {
            double x = random.nextDouble() * 1000 - 500, z = random.nextDouble() * 1000 - 500, angle = random.nextDouble() * Math.PI * 2;
            int cellX = (int) Math.floor(x / 256), cellZ = (int) Math.floor(z / 256), last = 0;
            for (double way = 0; way < 600; way += 3) {
                int far = Math.abs((int) Math.floor((x + Math.cos(angle) * way) / 256) - cellX) + Math.abs((int) Math.floor((z + Math.sin(angle) * way) / 256) - cellZ);
                assertTrue(far >= last);
                last = far;
            }
        }
    }
}
