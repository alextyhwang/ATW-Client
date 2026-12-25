package com.atw.lunarenable;

import java.lang.instrument.Instrumentation;

public final class Agent {
    private Agent() {
    }

    public static void premain(String option, Instrumentation instrumentation) {
        cached();
        instrumentation.addTransformer(new MetadataTransformer());
        instrumentation.addTransformer(new BukkitTransformer());
        instrumentation.addTransformer(new SoundTransformer());
    }

    /**
     * We are the first here that changes classes. When Java loads Long's cache only after that, and somebody who looks at the class uses a Long meanwhile, Java
     * remembers the circle, and every later Long ends the start: "ClassCircularityError: java/lang/Long$LongCache", seen once in hundreds of starts of 1.8.9.
     */
    private static void cached() {
        Object[] all = {Long.valueOf(0), Integer.valueOf(0), Short.valueOf((short) 0), Byte.valueOf((byte) 0), Character.valueOf('0')};
        if (all.length == 0) throw new IllegalStateException();
    }
}
