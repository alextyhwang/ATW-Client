package atwcrash.start;

public final class Start {
    public static void begin() {
        throw new IllegalStateException("Crash test: the game cannot start with this mod");
    }
}
