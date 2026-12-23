package atwcrash.classic;

import java.lang.instrument.Instrumentation;
import net.weavemc.api.ModInitializer;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.TickEvent;

public final class Classic implements ModInitializer {
    private int ticks;

    @Override public void preInit(Instrumentation instrumentation) {}

    @Override public void init() {
        EventBus.subscribe(TickEvent.Post.class, event -> {
            if (++ticks > 60) throw new IllegalStateException("Crash test: a Weave mod that fails");
        });
    }
}
