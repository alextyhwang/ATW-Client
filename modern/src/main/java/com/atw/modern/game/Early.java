package com.atw.modern.game;

import com.atw.rebrand.skin.Pictures;

/** What the game does while it starts and nobody needs then. Uses no class of the game, because the first call comes before all of them. */
public final class Early {
    /** -Datw.early=false leaves the start as it was, to compare or to look for a fault. */
    private static final boolean ON = !"false".equals(System.getProperty("atw.early"));
    private static boolean aside, seen, drawn;
    private static int surfaces;

    private Early() {}

    /**
     * Minecraft writes a crash report for nobody first of all, so that a real one finds its classes ready. For that it asks the system for every program
     * that runs, half a second on Windows. Another thread can do that. False on that thread.
     */
    public static synchronized boolean aside(Runnable report) {
        if (aside || !ON) return false;
        aside = true;
        Pictures.ahead();
        Thread thread = new Thread(report, "ATW crash report");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
        return true;
    }

    /** ModernFix gives back Minecraft's reserve of 10 MB while the game starts, and Minecraft clears all of the memory three times for that. */
    public static boolean clears() { return drawn || !ON; }

    /**
     * The loading screen has set up the window's surface, and Minecraft's first frame would throw it away for one that is the same. The driver
     * takes up to a second for it. True once at most: later on the same settings can mean that something has to be made again.
     */
    public static boolean same(boolean settings) { return surfaces++ == 1 && settings && ON; }

    /** Before each frame. The one before this showed the menu, or a world. */
    public static void frame(boolean menu) {
        if (seen || !menu) return;
        if (!drawn) { drawn = true; return; }
        seen = true;
        System.out.println("[ATW] Menu " + (System.currentTimeMillis() - ProcessHandle.current().info().startInstant().map(java.time.Instant::toEpochMilli).orElse(0L)) + " ms after Java");
    }
}
