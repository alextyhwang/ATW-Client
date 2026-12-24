package com.atw.feel;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** A made-up server with ticks of 50 ms that takes a hit every ten ticks. The ping has to come out of the hurts alone, and hits called sure have to count. */
class PingTest {
    /** Called sure and counted, called sure and refused, all that counted; after the first ten hurts. */
    private static int[] fight(double ping, double jitter, double clicks, long seed, int hurts, int ticks) {
        Ping.clear();
        Random random = new Random(seed);
        double phase = random.nextDouble() * ticks, t = 0, seen = -1e6, arrived = 0, answered = 0;
        long last = -100;
        List<Double> sent = new ArrayList<>(), answers = new ArrayList<>(), open = new ArrayList<>();
        int got = 0, right = 0, wrong = 0, counted = 0;
        while (got < hurts) {
            // A click waits for our next tick, which comes with a frame.
            t = Math.ceil((t + Math.max(50, 1000 / clicks + random.nextGaussian() * 120 / clicks)) / 50) * 50;
            double now = t + random.nextDouble() * 6;
            while (!answers.isEmpty() && answers.get(0) <= now) {
                double at = answers.remove(0);
                Ping.answer(sent.stream().filter(one -> one < at && at - one < 700).mapToDouble(one -> at - one).toArray(), at - seen);
                seen = at;
                open.removeIf(one -> at - one > Ping.ms() - 20);
                got++;
            }
            open.removeIf(one -> now - one > Ping.longest() + 45);
            if (random.nextDouble() < .25) continue;
            sent.add(now);
            arrived = Math.max(arrived, now + ping / 2 + random.nextDouble() * jitter);
            long tick = (long) Math.floor((arrived - phase) / ticks) + 1;
            boolean counts = tick - last >= 500 / ticks;
            if (Ping.ms() >= 0) {
                int kind = Hits.kind(now - seen);
                boolean sure = kind == Hits.SURE && open.isEmpty() && Ping.steady();
                if (kind != Hits.POINTLESS) open.add(now);
                if (got >= 10) { if (sure) { if (counts) right++; else wrong++; } if (counts) counted++; }
            }
            if (!counts) continue;
            last = tick;
            answered = Math.max(answered, tick * ticks + phase + ping / 2 + random.nextDouble() * jitter);
            answers.add(answered);
        }
        return new int[]{right, wrong, counted, Ping.ms() < 0 ? 1 : 0};
    }

    @Test void sureHitsCount() {
        for (int ticks = 50; ticks <= 100; ticks += 50) {
        int[] all = new int[4];
        for (double jitter : new double[]{2, 8, 15}) for (double ping : new double[]{5, 30, 60, 75, 100, 180, 250}) {
            int[] sum = new int[4];
            for (double clicks : new double[]{6, 9, 13}) for (long seed = 1; seed <= 12; seed++) {
                int[] one = fight(ping, jitter, clicks, seed, 60, ticks);
                for (int i = 0; i < 4; i++) { sum[i] += one[i]; all[i] += one[i]; }
            }
            System.out.printf("ticks of " + ticks + ", jitter %.0f ping %.0f: wrong %.2f%% of the sure ones, sure %.0f%% of all that count, ping unknown in %d of 36%n", jitter, ping, 100.0 * sum[1] / Math.max(1, sum[0] + sum[1]), 100.0 * sum[0] / Math.max(1, sum[2]), sum[3]);
        }
        assertTrue(all[1] < .02 * all[0], Arrays.toString(all));
        assertTrue(all[0] > .4 * all[2], Arrays.toString(all));
        }
    }

    @Test void oneThingAlone() {
        Ping.clear();
        for (double took : new double[]{70, 95, 81, 110, 66, 100}) Ping.answer(took);
        assertEquals(62, Ping.ms(), 10);
    }
}
