package atwcrash.start;

public final class Start implements net.fabricmc.api.ClientModInitializer {
    @Override public void onInitializeClient() {
        throw new IllegalStateException("Crash test: this mod always fails to start");
    }
}
