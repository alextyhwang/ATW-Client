package com.atw.measure;

import net.weavemc.api.ModInitializer;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.TickEvent;

/**
 * Names no class of Minecraft. Java checks an entry class at once and loads what it names, and what is loaded before Weave has its hooks stays without them: the
 * game measured would then not be the one people play.
 */
public final class Start implements ModInitializer {
    private Runnable measure;

    @Override public void init() {
        if (System.getProperty("atw.measure") != null) EventBus.subscribe(TickEvent.Post.class, e -> tick());
    }

    private void tick() {
        try {
            if (measure == null) measure = (Runnable) Class.forName("com.atw.measure.Measure").getConstructor().newInstance();
            measure.run();
        } catch (ReflectiveOperationException broken) { throw new IllegalStateException(broken); }
    }
}
