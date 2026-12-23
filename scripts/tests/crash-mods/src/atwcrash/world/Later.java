package atwcrash.world;

public final class Later {
    private static int ticks;

    public static void tick() {
        if (++ticks > 100) throw new IllegalStateException("Crash test: five seconds in a world are over");
    }
}
