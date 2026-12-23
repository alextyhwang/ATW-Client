package atwcrash.memory;

import java.util.ArrayList;
import java.util.List;

public final class Full {
    private static final List<byte[]> kept = new ArrayList<>();
    private static int ticks;

    public static void tick() {
        if (++ticks <= 40) return;
        try {
            while (true) kept.add(new byte[8 << 20]);
        } catch (OutOfMemoryError full) {
            kept.clear();   // the game needs some to say so; it gives up at the second time
            throw full;
        }
    }
}
