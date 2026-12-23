package atwcrash.memory;

import java.util.ArrayList;
import java.util.List;

/**
 * While the game starts, because once its menu is up Minecraft survives the first time with a page of its own.
 * It lets go of the memory, or the game could not even say what happened.
 */
public final class Full {
    private static final List<byte[]> kept = new ArrayList<>();

    public static void fill() {
        try {
            while (true) kept.add(new byte[8 << 20]);
        } catch (OutOfMemoryError full) {
            kept.clear();
            throw full;
        }
    }
}
