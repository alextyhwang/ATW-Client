package com.atw.renderboost.tick;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.*;

public class PicturesTest {
    private static final class One implements Pictures.Picture {
        int work, updates;
        @Override public boolean atw$idle() { return work == 0; }
        void begin(int ticks) { work = ticks; Pictures.wake(this); }
    }

    private final WeakHashMap<One, String> all = new WeakHashMap<>();
    private void tick() { Pictures.walk(all, (one, about) -> { assertEquals("about", about); one.updates++; if (one.work > 0) one.work--; }); }

    @BeforeEach void on() { Pictures.few = false; tick(); Pictures.few = true; }
    @AfterEach void back() { Pictures.few = true; }

    @Test void onlyTheBusyAreAskedAndEachUntilItIsDone() {
        List<One> kept = new ArrayList<>();
        for (int i = 0; i < 500; i++) { One one = new One(); kept.add(one); all.put(one, "about"); }
        for (int i = 0; i < 200; i++) tick();
        int before = kept.get(0).updates;
        assertTrue(before <= 3, "asked " + before + " times");
        One loading = kept.get(7);
        int was = loading.updates;
        loading.begin(30);
        loading.begin(30);
        for (int i = 0; i < 30; i++) tick();
        assertEquals(0, loading.work, "as many ticks as before");
        assertTrue(loading.updates - was <= 31);
        // What nobody else holds goes, as in the game's own list.
        assertEquals(500, all.size());
    }

    @Test void deletedOnesAreNotAskedAndCanComeBack() {
        One one = new One();
        all.put(one, "about");
        one.begin(1000);
        tick(); tick();
        all.remove(one);
        int was = one.updates;
        for (int i = 0; i < 20; i++) tick();
        assertEquals(was, one.updates);
        all.put(one, "about");
        one.begin(1000);
        tick();
        assertEquals(was + 1, one.updates);
    }

    @Test void offAsksAllInEachTick() {
        One one = new One();
        all.put(one, "about");
        Pictures.few = false;
        for (int i = 0; i < 5; i++) tick();
        assertEquals(5, one.updates);
    }
}
