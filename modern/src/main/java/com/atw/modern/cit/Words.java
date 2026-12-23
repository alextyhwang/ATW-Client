package com.atw.modern.cit;

import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** One text condition of a rule: plain words, pattern:, ipattern:, regex: or iregex:, against text with color codes. */
final class Words implements Predicate<String> {
    private final boolean not, ignoreCase;
    private final String mask;
    private final Pattern regex;

    private Words(boolean not, boolean ignoreCase, String mask, Pattern regex) {
        this.not = not;
        this.ignoreCase = ignoreCase;
        this.mask = mask;
        this.regex = regex;
    }

    static Words of(String text) {
        boolean not = text.startsWith("!");
        if (not) text = text.substring(1);
        if (text.startsWith("pattern:")) return new Words(not, false, text.substring(8), null);
        if (text.startsWith("ipattern:")) return new Words(not, true, text.substring(9).toLowerCase(Locale.ROOT), null);
        try {
            if (text.startsWith("regex:")) return new Words(not, false, null, Pattern.compile(text.substring(6)));
            if (text.startsWith("iregex:")) return new Words(not, false, null, Pattern.compile(text.substring(7), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));
        } catch (PatternSyntaxException e) {
            throw new IllegalArgumentException("the regular expression " + text + " is broken");
        }
        return new Words(not, false, null, Pattern.compile(Pattern.quote(text)));
    }

    @Override
    public boolean test(String text) {
        boolean fits = regex != null ? regex.matcher(text).matches() : wild(ignoreCase ? text.toLowerCase(Locale.ROOT) : text, mask);
        return fits != not;
    }

    /** * stands for any text and ? for one letter; everything else for itself. */
    static boolean wild(String text, String mask) {
        int t = 0, m = 0, star = -1, back = 0;
        while (t < text.length()) {
            if (m < mask.length() && mask.charAt(m) == '*') {
                star = m++;
                back = t;
            } else if (m < mask.length() && (mask.charAt(m) == '?' || mask.charAt(m) == text.charAt(t))) {
                m++;
                t++;
            } else if (star >= 0) {
                m = star + 1;
                t = ++back;
            } else {
                return false;
            }
        }
        while (m < mask.length() && mask.charAt(m) == '*') m++;
        return m == mask.length();
    }
}
