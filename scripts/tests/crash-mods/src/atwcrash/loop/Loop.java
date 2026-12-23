package atwcrash.loop;

public final class Loop implements net.fabricmc.api.ClientModInitializer {
    private static volatile boolean never;

    @Override public void onInitializeClient() {
        while (!never) Thread.onSpinWait();
    }
}
