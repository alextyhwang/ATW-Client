package com.atw.feel;

import java.util.ArrayDeque;

/**
 * How long this server takes to answer, in ms: the way there and back and whatever it always adds. Minecraft's own number is of no use, a server counts it up
 * from 0 and sends it every half minute. So it is worked out from the answers themselves: a hurt answers the first hit that could count again, and only
 * some pings explain all the last ones. An answer comes that much later, and up to a tick more. Both sides have ticks of 50 ms, so it stays a range.
 * Some servers do two ticks at once every 100 ms (seen with PaperSpigot 1.8.8). Which kind this one is comes out the same way.
 */
public final class Ping {
    private static final int KEEP = 20, ENOUGH = 5, STEP = 3, MOST = 420;
    /** Ten ticks: how long somebody who was hurt takes no new hit. */
    private static final double PAUSE = 500, EARLY = 7, LATE = 14;

    /** One answer: how long before it each thing was sent that may have caused it, the oldest first, and how long before it the last hurt was seen. */
    private static final class Answer {
        final double[] sent; final double last;
        Answer(double[] sent, double last) { this.sent = sent; this.last = last; }

        boolean explains(double ping, int tick) {
            for (double took : sent) if (took < last - PAUSE + tick + ping) return took > ping - EARLY && took < ping + tick + LATE;
            return false;
        }
    }

    private static final ArrayDeque<Answer> answers = new ArrayDeque<>();
    private static double low = -1, high = -1;
    private static int tick = 50, doubtful;

    private Ping() {}

    static void clear() { answers.clear(); low = high = -1; tick = 50; doubtful = 0; }

    /** The answer to one thing alone, a block or a throw. */
    static void answer(double took) { add(new Answer(new double[]{took}, Double.MAX_VALUE)); }
    static void answer(double[] sent, double last) { if (sent.length > 0) add(new Answer(sent, last)); }

    private static void add(Answer answer) {
        answers.add(answer);
        if (answers.size() > KEEP) answers.poll();
        if (answers.size() < ENOUGH) return;
        int most = 0, from = 0, to = 0, kind = 50;
        for (int ticks = 50; ticks <= 100; ticks += 50) {
            int best = 0, start = 0, end = 0;
            for (int ping = 0; ping <= MOST; ping += STEP) {
                int count = 0;
                for (Answer one : answers) if (one.explains(ping, ticks)) count++;
                // The lowest that explains the most: hits half a second older would fit as well.
                if (count > best) { best = count; start = end = ping; }
                else if (count == best && ping - end <= 2 * STEP) end = ping;
            }
            // Pairs explain more by nature, so they have to do clearly better.
            if (ticks == 50 || best > most + answers.size() / 8) { most = best; from = start; to = end; kind = ticks; }
        }
        // Somebody else's hits and a line that jumps explain nothing: then the last sure number stays for a while.
        if (most * 4 >= answers.size() * 3 && to - from <= kind + 30) { low = from; high = to; tick = kind; doubtful = 0; }
        else doubtful++;
    }

    /** -1 while unknown. */
    public static double ms() { return low < 0 ? -1 : (low + high) / 2; }
    /** The longest a true answer takes. */
    static double longest() { return high + tick + LATE; }
    /** Whether a hit counts that is sent so long after the last hurt was seen: 1 for every ping of the range, -1 for none, 0 for some. */
    static int counts(double since, double margin) {
        double needed = PAUSE - tick;
        return since + low > needed + margin ? 1 : since + high < needed - margin ? -1 : 0;
    }
    /** The first few answers only give a first idea. */
    static boolean settled() { return answers.size() >= 9; }
    static boolean steady() { return low >= 0 && doubtful < KEEP; }
    public static String show() { return Math.round(low) + ".." + Math.round(high) + "/" + tick; }
}
