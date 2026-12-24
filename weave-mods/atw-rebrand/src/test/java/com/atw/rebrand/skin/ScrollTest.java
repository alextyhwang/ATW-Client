package com.atw.rebrand.skin;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Made-up movements with the values macOS and Windows send. Positions are looked at as they are drawn, in real pixels. */
class ScrollTest {
    private static final long MILLI = 1_000_000;
    private static final float RETINA = 2.1f;
    private float was;

    @BeforeEach void retina() { was = Paint.s; Paint.s = RETINA; }
    @AfterEach void back() { Paint.s = was; }

    /** Points of a swipe at 120 a second: fingers for a third of a second, then the momentum macOS adds, down to a tenth of a point. */
    static List<Double> swipe() {
        List<Double> points = new ArrayList<>();
        for (int i = 0; i < 40; i++) points.add(Math.max(0.1, Math.round(40 * Math.sin(Math.PI * i / 60))) * 1.0);
        for (double v = 34; v >= 0.1; v *= 0.94) points.add(v > 1 ? Math.rint(v) : Math.rint(v * 10) / 10);
        return points;
    }

    private static Scroll list() {
        Scroll scroll = new Scroll();
        scroll.measure(9000, 480, System.nanoTime());
        return scroll;
    }

    @Test void followsTheFingersExactly() {
        Scroll scroll = list();
        long now = System.nanoTime();
        double sent = 0, worst = 0;
        for (double point : swipe()) {
            sent += point * 2;
            Wheel.pixels(-point * 2, false, scroll::wheel);
            scroll.measure(9000, 480, now += 8 * MILLI);
            float drawn = scroll.at() * RETINA;
            assertEquals(Math.rint(drawn), drawn, 0.03, "whole pixels");
            worst = Math.max(worst, Math.abs(drawn - sent));
        }
        assertTrue(worst <= 1.03, "never more than a pixel away: " + worst);
        float end = scroll.at();
        scroll.measure(9000, 480, now + 500 * MILLI);
        assertEquals(end, scroll.at(), "nothing runs on by itself");
    }

    @Test void smallStepsAddUp() {
        Scroll scroll = list();
        for (int i = 0; i < 100; i++) Wheel.pixels(-0.2, false, scroll::wheel);
        scroll.measure(9000, 480);
        assertEquals(20, scroll.at() * RETINA, 0.6);
    }

    @Test void aNotchEasesEvenlyAndArrives() {
        for (int rate : new int[] {30, 60, 120, 240, 1000}) {
            Scroll scroll = list();
            long now = System.nanoTime();
            scroll.measure(9000, 480, now);
            Wheel.units(-120, scroll::wheel);
            float before = 0, step = Float.MAX_VALUE;
            for (int i = 0; i < rate / 2; i++) {
                scroll.measure(9000, 480, now += 1000 * MILLI / rate);
                assertTrue(scroll.at() - before <= step + 1.01 / RETINA, "slower and slower");
                step = scroll.at() - before;
                before = scroll.at();
            }
            assertEquals(108, scroll.at(), 0.3, "at " + rate + " frames a second");
        }
    }

    @Test void tellsTheKindsApart() {
        List<Boolean> small = new ArrayList<>();
        long now = System.nanoTime();
        double[] units = {120, 240, -120, 15, 120, 37, 120, 120};
        long[] after = {900, 50, 50, 900, 20, 20, 900, 20};
        for (int i = 0; i < units.length; i++) Wheel.units(units[i], now += after[i] * MILLI, amount -> small.add(Wheel.follows()));
        assertEquals(List.of(false, false, false, true, true, true, false, false), small);
        List<Integer> told = new ArrayList<>();
        Wheel.units(0.2, told::add);
        Wheel.lines(-0.1, told::add);
        Wheel.lines(12, told::add);
        assertEquals(List.of(1, -120, 360), told, "no step is lost, and a slow notch on the Mac is a whole one");
    }

    @Test void momentumStaysWithItsList() {
        Scroll one = list(), two = list();
        Wheel.pixels(-21, false, one::wheel);
        Wheel.pixels(-21, true, one::wheel);
        Wheel.pixels(-21, true, two::wheel);
        one.measure(9000, 480);
        two.measure(9000, 480);
        assertEquals(20, one.at(), 0.3);
        assertEquals(0, two.at(), 0.02);
    }

    @Test void wholeRowsWaitForEnough() {
        int[] rows = {0};
        for (int i = 0; i < 10; i++) Wheel.pixels(-10 * RETINA, false, amount -> rows[0] += Wheel.rows(amount, 30));
        assertEquals(-3, rows[0]);
        Wheel.units(-120, System.nanoTime() + 900 * MILLI, amount -> rows[0] += Wheel.rows(amount, 30));
        assertEquals(-4, rows[0]);
    }
}
