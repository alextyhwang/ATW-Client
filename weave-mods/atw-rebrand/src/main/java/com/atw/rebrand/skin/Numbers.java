package com.atw.rebrand.skin;

import java.util.Locale;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Between the words beside a slider and the number a player types there, for both games. */
public final class Numbers {
    private static final Pattern TYPED = Pattern.compile("([+-]?)(\\d+(?:[.,]\\d*)?|[.,]\\d+)\\s*(?:%|[\\p{L}/]+)?"), SAID = Pattern.compile("[+-]?\\d+(?:[.,]\\d+)?");
    private static final int PLACES = 2000;
    /** What a value of 1 can be in words: itself, or a percentage. Minecraft's sensitivity is 200 % at its end. */
    private static final double[] SCALES = {200, 100, 10, 1};

    private Numbers() {}

    /** What was typed, or NaN. A comma is a point, and a percent sign or a unit behind the number is fine. */
    public static double read(String typed) {
        Matcher number = TYPED.matcher(typed.trim());
        return number.matches() ? Double.parseDouble(number.group(1) + number.group(2).replace(',', '.')) : Double.NaN;
    }

    /** The number in a slider's words as it is written there, or null: "73" of "73%", null of "Off". */
    public static String said(String words) {
        Matcher number = SAID.matcher(words);
        return number.find() ? number.group().replace(',', '.') : null;
    }

    private static double number(String words) {
        String said = said(words);
        return said == null ? Double.NaN : Double.parseDouble(said);
    }

    /** What stands in the field when somebody begins to type. Null where the slider has no numbers at all; empty where only this value has none, and 0 for one at the start, such as "Off". */
    public static <T> String field(T now, double share, DoubleFunction<T> at, Function<T, String> words) {
        String said = said(words.apply(now));
        if (said != null) return said;
        return said(words.apply(at.apply(0.5))) == null ? null : share <= 0 ? "0" : "";
    }

    /**
     * The value whose words come closest to a number. at has the value for a place from 0 to 1, share the place of a value, and words what it says. Where the end of a slider has no
     * number, such as "Unlimited", everything beyond its last number means that end. A value between two steps is taken as it is if the setting keeps it. Null if there are no numbers.
     */
    @SuppressWarnings("unchecked")
    public static <T> T nearest(double wanted, DoubleFunction<T> at, ToDoubleFunction<T> share, Function<T, String> words) {
        T best = null, first = at.apply(0), last = at.apply(1), before = null;
        double off = Double.POSITIVE_INFINITY, least = off, most = -off;
        for (int i = 0; i <= PLACES; i++) {
            T value = at.apply(i / (double) PLACES);
            if (value.equals(before)) continue;
            before = value;
            double number = number(words.apply(value));
            if (Double.isNaN(number)) continue;
            least = Math.min(least, number);
            most = Math.max(most, number);
            if (Math.abs(number - wanted) < off) {
                off = Math.abs(number - wanted);
                best = value;
            }
        }
        if (best == null) return null;
        double start = number(words.apply(first)), end = number(words.apply(last));
        if (wanted < least && Double.isNaN(start) || wanted <= least && start == least) return first;
        if (wanted > most && Double.isNaN(end) || wanted >= most && end == most) return last;
        if (!(best instanceof Double)) return best;
        // Words are rounded: "36%" is any value around 0.18, and the player means that one.
        double low = Math.min((Double) first, (Double) last), high = Math.max((Double) first, (Double) last), near = (high - low) / 100;
        for (double scale : SCALES) {
            Double exact = wanted / scale;
            if (exact < low || exact > high || Math.abs(exact - (Double) best) > near || Math.abs(number(words.apply((T) exact)) - wanted) > 1) continue;
            if (Math.abs((Double) at.apply(share.applyAsDouble((T) exact)) - exact) < 1e-6) return (T) exact;
        }
        return best;
    }

    /** Without needless zeros: 0.5, 73. */
    public static String plain(double number) {
        return String.format(Locale.ROOT, "%.4f", number).replaceFirst("\\.?0+$", "");
    }
}
