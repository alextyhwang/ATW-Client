package atwcrash.entry;

/** Lunar writes this into the log and starts without the mod, so nobody has to hear of it. */
public final class Entry implements net.fabricmc.api.ClientModInitializer {
    @Override public void onInitializeClient() {
        throw new IllegalStateException("Crash test: this mod does not start");
    }
}
