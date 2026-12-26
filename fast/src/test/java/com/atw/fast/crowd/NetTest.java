package com.atw.fast.crowd;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NetTest {
    /** As Iris in a version whose class is there without the method we ask. */
    private static final class Shaded {
        static int asked;
        static boolean pack() { asked++; throw new NoSuchMethodError("Iris.getPipelineManager()"); }
    }

    @Test
    void aShaderModWeDoNotKnowEndsOurPartOnceAndNotTheGame() {
        List<Throwable> told = new ArrayList<>();
        Net net = new Net(told::add);
        Shaded.asked = 0;
        for (int frame = 0; frame < 5; frame++) assertTrue(net.ask(Shaded::pack, true));
        assertTrue(net.broken());
        assertEquals(1, Shaded.asked);
        assertEquals(1, told.size());
        assertInstanceOf(NoSuchMethodError.class, told.get(0));
        net.run(() -> fail("nothing of ours runs any more"));
    }

    @Test
    void aMissingClassAndAnOrdinaryErrorCountTheSame() {
        for (Throwable error : new Throwable[] {new NoClassDefFoundError("net/irisshaders/iris/Iris"), new IllegalStateException("closed")}) {
            List<Throwable> told = new ArrayList<>();
            Net net = new Net(told::add);
            net.run(() -> { if (error instanceof Error) throw (Error) error; throw (RuntimeException) error; });
            assertTrue(net.broken());
            assertEquals(List.of(error), told);
        }
    }

    @Test
    void withoutAnErrorItOnlyPassesTheAnswerOn() {
        Net net = new Net(error -> fail(error));
        assertTrue(net.ask(() -> true, false));
        assertFalse(net.ask(() -> false, true));
        assertFalse(net.broken());
    }
}
