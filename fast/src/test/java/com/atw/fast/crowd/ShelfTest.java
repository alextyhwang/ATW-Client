package com.atw.fast.crowd;

import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ShelfTest {
    @Test
    void aThingIsKnownByItsListAndItsColors() {
        Shelf<String, String> shelf = new Shelf<>();
        List<String> sword = new ArrayList<>(), other = new ArrayList<>();
        Shelf.Look plain = shelf.look(sword, "plain", new int[]{1});
        assertSame(plain, shelf.look(sword, "plain", new int[]{1}));
        assertNotSame(plain, shelf.look(sword, "plain", new int[]{2}));
        assertNotSame(plain, shelf.look(sword, "shines", new int[]{1}));
        // Two empty lists are equal, and still two things.
        assertNotSame(plain, shelf.look(other, "plain", new int[]{1}));
        assertFalse(plain.wanted());
        assertFalse(plain.wanted());
        assertTrue(plain.wanted());
    }

    /** 1.21.11: one list for each holder, filled anew in every frame. */
    @Test
    void aListThatIsFilledAnewIsWhatIsInIt() {
        Shelf<String, String> shelf = new Shelf<>();
        Object blade = new Object(), grip = new Object(), gem = new Object();
        List<Object> hand = new ArrayList<>(List.of(blade, grip));
        Shelf.Look sword = shelf.lookInto(hand, "", new int[0]);
        assertSame(sword, shelf.lookInto(new ArrayList<>(List.of(blade, grip)), "", new int[0]));
        hand.set(1, gem);
        assertNotSame(sword, shelf.lookInto(hand, "", new int[0]));
        hand.set(1, grip);
        hand.add(gem);
        assertNotSame(sword, shelf.lookInto(hand, "", new int[0]));
    }

    @Test
    void aThingInEveryColorIsNotKept() {
        Shelf<String, String> shelf = new Shelf<>();
        Object cap = new Object();
        for (int i = 0; i < 60; i++) assertFalse(shelf.look(cap, "", new int[]{i}).never);
        assertTrue(shelf.look(cap, "", new int[]{99}).never);
    }

    @Test
    void modelsOfOneLayoutLieBehindEachOther() {
        Shelf<String, String> shelf = new Shelf<>();
        assertEquals(0, shelf.put("a", "layout", 4, ByteBuffer.allocate(16), new float[6]));
        assertEquals(1, shelf.put("b", "layout", 4, ByteBuffer.allocate(80000), new float[6]));
        assertEquals(4, shelf.model(1).first);
        assertEquals(20000, shelf.longest());
        Shelf.Store<String> store = shelf.stores().get(0);
        assertEquals(80016, store.fresh().remaining());
        assertFalse(store.waiting());
        shelf.put("c", "layout", 4, ByteBuffer.allocate(8), new float[6]);
        assertEquals(80016, store.sent());
        assertEquals(8, store.fresh().remaining());
    }

    @Test
    void whatNobodySeesGoesAfterAWhile() {
        Shelf<String, String> shelf = new Shelf<>();
        shelf.look(new Object(), "", new int[0]);
        boolean stale = false;
        for (int i = 0; i < 2400; i++) stale |= shelf.stale();
        assertTrue(stale);
    }
}
