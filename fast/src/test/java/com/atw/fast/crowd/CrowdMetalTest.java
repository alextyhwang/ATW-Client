package com.atw.fast.crowd;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CrowdMetalTest {
    private static int[] corner(int i) { return new int[]{CrowdMetal.STRIP_X >> i & 1, CrowdMetal.STRIP_Y >> i & 1, CrowdMetal.STRIP_Z >> i & 1}; }

    /** Two halves on each of the six sides, and never the same half twice. */
    @Test
    void theStripIsAWholeBox() {
        int[][] sides = new int[6][4];
        int[] triangles = new int[6];
        for (int i = 0; i + 2 < CrowdMetal.STRIP_CORNERS; i++) {
            int[] a = corner(i), b = corner(i + 1), c = corner(i + 2);
            int side = -1;
            for (int axis = 0; axis < 3; axis++) if (a[axis] == b[axis] && b[axis] == c[axis]) { assertEquals(-1, side, "a line"); side = axis * 2 + a[axis]; }
            assertTrue(side >= 0, "through the box");
            triangles[side]++;
            for (int[] p : new int[][]{a, b, c}) { int at = 0, bit = 1; for (int axis = 0; axis < 3; axis++) if (axis != side / 2) { at |= p[axis] * bit; bit = 2; } sides[side][at]++; }
        }
        for (int side = 0; side < 6; side++) {
            assertEquals(2, triangles[side]);
            // Two halves of a square share two opposite corners.
            int[] n = sides[side];
            assertTrue(n[0] == 2 && n[3] == 2 && n[1] == 1 && n[2] == 1 || n[1] == 2 && n[2] == 2 && n[0] == 1 && n[3] == 1);
        }
    }

    @Test
    void everyFunctionThatIsAskedForIsThere() {
        for (String name : new String[]{"shapeVertex", "gapVertex", "bodyVertex", "shineVertex", "thingVertex", "thingShineVertex", "faintVertex", "nameVertex", "peopleShapeVertex", "peopleGapVertex", "peopleBodyVertex", "peopleShineVertex", "peopleClosedVertex", "peopleSidesVertex"}) assertTrue(CrowdMetal.TEXT.contains("vertex ") && CrowdMetal.TEXT.contains(" " + name + "("), name);
        for (String name : new String[]{"shapePixel", "bodyPixel", "thingPixel", "namePixel"}) assertTrue(CrowdMetal.TEXT.contains("fragment float4 " + name + "("), name);
    }
}
