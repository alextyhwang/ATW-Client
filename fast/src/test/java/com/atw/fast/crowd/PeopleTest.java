package com.atw.fast.crowd;

import org.junit.jupiter.api.Test;

import java.nio.IntBuffer;

import static org.junit.jupiter.api.Assertions.*;

class PeopleTest {
    private static final Shape SHAPE = new Shape(1, 2, 3, 4, 6, 8, false, 5, 7, 3, 4, 5);

    private static void write(People people, People.Place place, int solid, int holes, int shines, int shape) { write(people, place, solid, 0, 0, holes, shines, shape); }

    private static void write(People people, People.Place place, int solid, int plain, int both, int holes, int shines, int shape) {
        assertTrue(people.write(place, solid, plain, both, holes, shines, shape));
        for (int i = 0; i < solid + plain + both + holes + shines + shape; i++) people.box(SHAPE, 0, 0, 0, i, 0, 0, i % 6, 0, false, 0, 1, 2);
    }

    private static int[] list(People.Pairs pairs) { int[] all = new int[pairs.count()]; pairs.write(IntBuffer.wrap(all)); return all; }

    @Test
    void eachListHoldsTheBoxesOfItsKindAndWhoseTheyAre() {
        People people = new People();
        People.Place a = new People.Place(), b = new People.Place();
        write(people, a, 2, 1, 0, 1);
        write(people, b, 1, 1, 1, 0);
        people.begin();
        people.person(a, 1, 2, 3, 1, 0, 2, 0, 0, 0, 0, 0, 0, true, false, true, true, true);
        people.person(b, 1, 2, 3, 1, 0, 2, 0, 0, 0, 0, 0, 0, true, true, true, true, false);
        people.person(a, 1, 2, 3, 1, 0, 2, 0, 0, 0, 0, 0, 0, false, false, true, true, true);
        assertArrayEquals(new int[]{0, 1}, list(people.solid));
        // Who is near is drawn from all sides.
        assertArrayEquals(new int[]{4 | 1 << 16}, list(people.sides));
        assertArrayEquals(new int[]{2, 5 | 1 << 16}, list(people.open));
        assertArrayEquals(new int[]{6 | 1 << 16}, list(people.shines));
        assertArrayEquals(new int[]{3, 3 | 2 << 16}, list(people.shape));
        assertEquals(3, people.count());
    }

    @Test
    void aBoxWithBothKindsOfSidesIsInBothLists() {
        People people = new People();
        People.Place a = new People.Place();
        write(people, a, 1, 1, 2, 1, 0, 0);
        people.begin();
        people.person(a, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, true, false, true, true, false);
        assertArrayEquals(new int[]{0}, list(people.solid));
        assertArrayEquals(new int[]{1, 2, 3}, list(people.sides));
        assertArrayEquals(new int[]{2, 3, 4}, list(people.open));
        // Nobody tells sides apart: every box once, whole.
        people.begin();
        people.person(a, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, true, false, false, false, false);
        assertEquals(0, people.solid.count() + people.sides.count());
        assertArrayEquals(new int[]{0, 1, 2, 3, 4}, list(people.open));
    }

    @Test
    void onlyWhatChangedIsSentAgain() {
        People people = new People();
        People.Place a = new People.Place(), b = new People.Place();
        write(people, a, 2, 0, 0, 0);
        write(people, b, 3, 0, 0, 0);
        assertEquals(5 * People.STILL, people.changes().remaining());
        people.sent();
        assertEquals(0, people.changes().remaining());
        People.forget(b);
        assertFalse(people.known(b));
        // Less than before keeps the place, more gets a new one.
        write(people, b, 1, 0, 0, 0);
        assertEquals(2 * People.STILL, people.from());
        assertEquals(People.STILL, people.changes().remaining());
        write(people, a, 4, 0, 0, 0);
        assertEquals(5, a.at);
        people.clear();
        assertFalse(people.known(a) || people.known(b));
        assertEquals(0, people.changes().remaining());
        write(people, b, 1, 0, 0, 0);
        assertEquals(0, b.at);
    }

    @Test
    void tooManyBoxesAreRefusedAndTheOthersStay() {
        People people = new People();
        People.Place a = new People.Place();
        write(people, a, 60_000, 0, 0, 0);
        assertFalse(people.write(new People.Place(), 6_000, 0, 0, 0, 0, 0));
        assertTrue(people.known(a));
        assertTrue(people.size() >= 60_000 * People.STILL);
    }

    /** The shader for people is made out of the other one's text. */
    @Test
    void theShaderReadsPeopleInPlaceOfAttributes() {
        for (String text : new String[]{BoxShader.VERTEX, BoxShader.SHINE_VERTEX, BoxShader.EARLY_VERTEX}) {
            String people = BoxShader.people(text);
            assertTrue(people.startsWith("#version 330 compatibility\n") && people.contains("void main() {\n    read();\n") && people.contains("void read() {"));
            assertFalse(people.contains("attribute vec4 row0") || people.contains("attribute vec4 tint"));
        }
    }
}
