package com.atw.renderboost.tick;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiConsumer;

/**
 * On every tick Lunar asks each picture it has ever loaded, thousands of them, whether it is still loading or moving. Almost none is. Here the few that have something to do are kept in
 * a list. A picture gets on it when it begins to load or to move (PictureHook), and off when it is done.
 */
public final class Pictures {
    /** Can change while the game runs. */
    public static boolean few = Boolean.parseBoolean(System.getProperty("atw.renderboost.tick.pictures", "true"));
    /** So often all are asked all the same, in ticks. */
    private static final int ALL = 100;

    /** What the hook adds to Lunar's pictures. */
    public interface Picture { boolean atw$idle(); }

    private static final ArrayList<WeakReference<Object>> BUSY = new ArrayList<>();
    private static final ConcurrentLinkedQueue<Object> WOKEN = new ConcurrentLinkedQueue<>();
    private static int tick;

    private Pictures() {}

    /** From any thread. */
    public static void wake(Object picture) { WOKEN.add(picture); }

    /** In place of WeakHashMap.forEach in Lunar's tick. */
    public static <K, V> void walk(WeakHashMap<K, V> pictures, BiConsumer<K, V> update) {
        if (!few || tick++ % ALL == 0) {
            WOKEN.clear();
            BUSY.clear();
            pictures.forEach((picture, about) -> {
                update.accept(picture, about);
                if (busy(picture)) BUSY.add(new WeakReference<>(picture));
            });
            return;
        }
        for (Object picture; (picture = WOKEN.poll()) != null; ) if (!listed(picture)) BUSY.add(new WeakReference<>(picture));
        int kept = 0;
        // What an update wakes waits in the queue for the next tick, so the list does not change meanwhile.
        for (int i = 0; i < BUSY.size(); i++) {
            WeakReference<Object> one = BUSY.get(i);
            @SuppressWarnings("unchecked") K picture = (K) one.get();
            if (picture == null) continue;
            V about = pictures.get(picture);
            // Not among them yet, or deleted. If it comes back it wakes again.
            if (about == null && !pictures.containsKey(picture)) continue;
            update.accept(picture, about);
            if (busy(picture)) BUSY.set(kept++, one);
        }
        BUSY.subList(kept, BUSY.size()).clear();
    }

    private static boolean busy(Object picture) { return !(picture instanceof Picture) || !((Picture) picture).atw$idle(); }

    private static boolean listed(Object picture) {
        for (int i = 0; i < BUSY.size(); i++) if (BUSY.get(i).get() == picture) return true;
        return false;
    }
}
