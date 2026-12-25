package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * One search for settings and mods: what a player typed, and how well a name fits it. The other words a thing is known by are in
 * res/search-words.json (docs/SHARED_PAGES.md). src/core/search/search.cpp is the same for the launcher; scripts/tests/search/questions.json holds both to the same answers.
 */
final class Search {
    /** From the best to the least. A page may have more below TEXT, such as a mod that is only here for one of its settings. */
    static final int BEGINS = 0, NAME = 1, WORD = 2, TERM = 3, TEXT = 4, INSIDE = 5;
    /** What stands before the id of a mod, so that it is no setting's. */
    static final String MOD = "mod:";
    /** A mistake is forgiven in a word of this many letters, and this many are looked for in the middle of another word. */
    private static final int FORGIVEN = 5, MIDDLE = 4;
    /** By id, and by what many names have in them, such as "background". */
    private static final Map<String, List<Words>> OTHERS = new HashMap<>(), TERMS = new HashMap<>();
    /** All of these words. One that is known here is no slip of another: "chams" is not "chats". */
    private static final java.util.Set<String> SAID = new java.util.HashSet<>();
    static { read(); }
    /** Every thing that was searched, made ready once: that takes longer than looking through it. */
    private static final Map<Key, Thing> THINGS = new HashMap<>();
    private static final Search NOTHING = new Search("", false);
    private static Search last = NOTHING;

    /** rank sorts, the lowest first. also is the other word that was meant, or empty when the name says it. */
    record Hit(int rank, String also) {}

    /** The words written for a setting, and those of the terms in its name. */
    private record Others(List<Words> own, List<Words> terms) {}

    private record Key(String id, String name, String text) {}

    private record Thing(Words name, Others others, Words text) {}

    /** Letters and digits of a text without spaces and signs, and where its words begin. */
    private record Words(String said, String all, int[] starts) {
        static Words of(String said) {
            String plain = said.toLowerCase(Locale.ROOT);
            if (!plain.chars().allMatch(letter -> letter < 128)) plain = Normalizer.normalize(plain, Normalizer.Form.NFD);
            StringBuilder all = new StringBuilder();
            int[] starts = new int[plain.length()];
            int count = 0;
            boolean inside = false;
            for (int i = 0; i < plain.length(); i++) {
                char letter = plain.charAt(i);
                if (Character.isLetter(letter) || Character.isDigit(letter)) {
                    if (!inside) starts[count++] = all.length();
                    all.append(letter);
                    inside = true;
                // An accent stands behind its letter and ends no word; neither does an apostrophe.
                } else if (Character.getType(letter) != Character.NON_SPACING_MARK && letter != '\'') inside = false;
            }
            return new Words(said, all.toString(), java.util.Arrays.copyOf(starts, count));
        }

        private int end(int word) { return word + 1 < starts.length ? starts[word + 1] : all.length(); }

        /** BEGINS, NAME for somewhere else, or -1. In a sentence only the beginning of a word counts. */
        int find(String typed, boolean sentence) {
            if (sentence) {
                for (int i = 0; i < starts.length; i++) if (typed.length() <= end(i) - starts[i] && all.startsWith(typed, starts[i])) return NAME;
                return -1;
            }
            for (int start : starts) if (all.startsWith(typed, start)) return start == 0 ? BEGINS : NAME;
            if (typed.length() >= MIDDLE) for (int i = 0; i < starts.length; i++) {
                int at = all.indexOf(typed, starts[i]);
                if (at >= 0 && at + typed.length() <= end(i)) return NAME;
            }
            return -1;
        }

        /** The same with one letter wrong, missing or too many, or two that changed places. */
        int guess(String typed) {
            for (int start : starts) if (nearly(typed, start)) return start == 0 ? BEGINS : NAME;
            return -1;
        }

        private boolean nearly(String typed, int from) {
            int i = 0, letters = typed.length();
            while (i < letters && from + i < all.length() && typed.charAt(i) == all.charAt(from + i)) i++;
            if (i == letters) return true;
            int at = from + i;
            String rest = typed.substring(i + 1);
            if (all.startsWith(rest, at) || at < all.length() && (all.startsWith(rest, at + 1) || all.startsWith(typed.substring(i), at + 1))) return true;
            return !rest.isEmpty() && at + 1 < all.length() && typed.charAt(i) == all.charAt(at + 1) && rest.charAt(0) == all.charAt(at) && all.startsWith(rest.substring(1), at + 2);
        }
    }

    private final String typed, whole;
    private final List<String> words = new ArrayList<>();
    private final boolean forgives;
    private final Map<Key, Hit> known = new HashMap<>();
    /** The same search for when nothing fits, or null when too little is typed to guess. */
    private final Search forgiving;

    private Search(String typed, boolean forgives) {
        this.typed = typed;
        this.forgives = forgives;
        // "hit-box" and "sneak/sprint" are one word each, as if they were written together.
        for (String part : typed.trim().split("\\s+")) {
            String word = Words.of(part).all;
            if (!word.isEmpty()) words.add(word);
        }
        whole = String.join("", words);
        forgiving = !forgives && whole.length() >= FORGIVEN && !SAID.contains(whole) ? new Search(typed, true) : null;
    }

    private static void read() {
        try (InputStream in = Search.class.getResourceAsStream("/atw-rebrand/search-words.json")) {
            if (in == null) return;
            JsonObject file = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String part : List.of("mods", "settings", "terms")) for (Map.Entry<String, JsonElement> each : file.getAsJsonObject(part).entrySet()) {
                List<Words> others = new ArrayList<>();
                for (String word : each.getValue().getAsString().split(", ")) {
                    others.add(Words.of(word));
                    SAID.add(others.get(others.size() - 1).all);
                }
                (part.equals("terms") ? TERMS : OTHERS).put(part.equals("mods") ? MOD + each.getKey() : each.getKey(), others);
            }
        } catch (java.io.IOException | RuntimeException unreadable) { ATWRebrand.log("Only names can be searched: " + unreadable); }
    }

    /** The search for what is typed now. It keeps its answers, so asking in every frame costs nothing. */
    static Search of(String typed) {
        if (typed.isEmpty()) return NOTHING;
        if (!last.typed.equals(typed)) last = new Search(typed, false);
        return last;
    }

    /** Reads the words on a thread of its own, so that the first letter does not wait for them. */
    static void warm() {
        Thread reader = new Thread(() -> of(""), "ATW search words");
        reader.setDaemon(true);
        reader.start();
    }

    /** The rows that fit. Only when there are none is a mistake in the typing forgiven. */
    static <T> List<T> rows(String typed, Function<Search, List<T>> look) {
        Search search = of(typed);
        List<T> found = look.apply(search);
        return found.isEmpty() && search.forgiving != null ? look.apply(search.forgiving) : found;
    }

    /** What is typed as one word of small letters and digits. */
    String plain() { return whole; }

    boolean empty() { return words.isEmpty(); }

    /**
     * The other words of a setting: those of its own id, "crosshair/scale", of every setting called so, "scale", and of its whole mod, "sound_changer/*".
     * Those of terms come from the name and the id, because the id is English in every language.
     */
    private static Others others(String id, String name) {
        List<Words> own = new ArrayList<>(OTHERS.getOrDefault(id, List.of())), terms = new ArrayList<>();
        if (id.isEmpty() || id.startsWith(MOD)) return new Others(own, terms);
        int slash = id.indexOf('/'), dot = id.indexOf('.');
        if (slash >= 0) own.addAll(OTHERS.getOrDefault(id.substring(slash + 1), List.of()));
        own.addAll(OTHERS.getOrDefault(id.substring(0, Math.max(0, (slash >= 0 ? slash : dot) + 1)) + "*", List.of()));
        for (String said : List.of(name, id.substring(slash + 1))) {
            List<String> parts = parts(said);
            for (int from = 0; from < parts.size(); from++) for (int to = from + 1; to <= Math.min(from + 2, parts.size()); to++)
                for (Words word : TERMS.getOrDefault(to == from + 1 ? parts.get(from) : parts.get(from) + " " + parts.get(from + 1), List.of())) if (terms.stream().noneMatch(there -> there.said.equals(word.said))) terms.add(word);
        }
        return new Others(own, terms);
    }

    /** "showBackgroundColors" and "Show background colors" as show, background, color. */
    static List<String> parts(String said) {
        List<String> parts = new ArrayList<>();
        StringBuilder part = new StringBuilder();
        boolean small = false;
        for (int i = 0; i <= said.length(); i++) {
            char letter = i < said.length() ? said.charAt(i) : ' ';
            boolean large = letter >= 'A' && letter <= 'Z', plain = letter >= 'a' && letter <= 'z' || letter >= '0' && letter <= '9';
            if ((!plain && !large || large && small) && part.length() > 0) {
                parts.add(singular(part.toString()));
                part.setLength(0);
            }
            if (plain || large) part.append(Character.toLowerCase(letter));
            small = plain;
        }
        return parts;
    }

    private static String singular(String part) {
        int end = part.length();
        if (part.endsWith("ies") && end > 4) return part.substring(0, end - 3) + "y";
        if (part.endsWith("xes")) return part.substring(0, end - 2);
        return end > 3 && part.endsWith("s") && "sui".indexOf(part.charAt(end - 2)) < 0 ? part.substring(0, end - 1) : part;
    }

    /** How many other words there are for it. */
    static int known(String id, String name) {
        Others others = others(id, name);
        return others.own.size() + others.terms.size();
    }

    /** How well this fits, or null. Everything fits an empty search. text is what it says about itself. */
    Hit fit(String id, String name, String text) {
        if (empty()) return new Hit(0, "");
        Key key = new Key(id, name, text);
        if (known.containsKey(key)) return known.get(key);
        Thing thing = THINGS.computeIfAbsent(key, ignored -> new Thing(Words.of(name), others(id, name), Words.of(text)));
        Hit hit = look(thing.name, thing.others, thing.text);
        known.put(key, hit);
        return hit;
    }

    private Hit look(Words name, Others others, Words text) {
        Hit together = one(whole, name, others, null);
        if (words.size() == 1) return together != null ? together : one(whole, name, others, text);
        int worst = 0, slip = 0;
        String also = "";
        for (String word : words) {
            Hit hit = one(word, name, others, text);
            if (hit == null) return together;
            worst = Math.max(worst, hit.rank / 4);
            slip |= hit.rank & 2;
            if (also.isEmpty()) also = hit.also;
        }
        Hit apart = new Hit(worst * 4 + slip + 1, also);
        return together != null && together.rank <= apart.rank ? together : apart;
    }

    private Hit one(String word, Words name, Others others, Words text) {
        for (int slip = 0; slip < (forgives && word.length() >= FORGIVEN ? 2 : 1); slip++) {
            int at = slip == 0 ? name.find(word, false) : name.guess(word);
            if (at >= 0) return new Hit(at * 4 + 2 * slip + (name.all.equals(word) ? 0 : 1), "");
            for (int tier = WORD; tier <= TERM; tier++) {
                Words best = null;
                for (Words other : tier == WORD ? others.own : others.terms) if ((slip == 0 ? other.find(word, false) : other.guess(word)) >= 0 && (best == null || other.all.equals(word) && !best.all.equals(word))) best = other;
                if (best != null) return new Hit(tier * 4 + 2 * slip + (best.all.equals(word) ? 0 : 1), best.said);
            }
            if (slip == 0 && text != null && text.find(word, true) >= 0) return new Hit(TEXT * 4 + 1, "");
        }
        return null;
    }

    /**
     * The best first, and what belongs together stays together. level is 0 for the uppermost headings and larger for what is below them; rank is only
     * asked for rows that can be found, so a heading gives a large number.
     */
    static <T> List<T> sorted(List<T> rows, ToIntFunction<T> level, ToIntFunction<T> rank) {
        List<T> sorted = new ArrayList<>(rows.size());
        sort(rows, level, rank, sorted);
        return sorted;
    }

    private static <T> int sort(List<T> rows, ToIntFunction<T> level, ToIntFunction<T> rank, List<T> into) {
        int top = Integer.MAX_VALUE, best = Integer.MAX_VALUE;
        for (T row : rows) top = Math.min(top, level.applyAsInt(row));
        record Block<T>(List<T> rows, int rank) {}
        List<Block<T>> blocks = new ArrayList<>();
        for (int from = 0, to; from < rows.size(); from = to) {
            to = from + 1;
            while (to < rows.size() && level.applyAsInt(rows.get(to)) > top) to++;
            List<T> block = new ArrayList<>();
            boolean headed = level.applyAsInt(rows.get(from)) == top;
            if (headed) block.add(rows.get(from));
            int here = headed ? rank.applyAsInt(rows.get(from)) : Integer.MAX_VALUE;
            List<T> below = rows.subList(headed ? from + 1 : from, to);
            if (!below.isEmpty()) here = Math.min(here, sort(below, level, rank, block));
            blocks.add(new Block<>(block, here));
            best = Math.min(best, here);
        }
        blocks.sort(Comparator.comparingInt(Block::rank));
        for (Block<T> block : blocks) into.addAll(block.rows);
        return best;
    }
}
