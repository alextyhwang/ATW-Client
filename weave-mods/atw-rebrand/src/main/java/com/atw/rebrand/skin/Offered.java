package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Which of Lunar's settings a player sees, and in which words. res/settings-shown.json names those that do nothing here because what they are for is shut
 * (docs/BRANDING.md), and has our words for those that speak of Lunar. An id is "mod/setting", or the setting alone for wherever it is. Saved values stay.
 */
public final class Offered {
    private static final Set<String> OUT = new HashSet<>();
    private static final Map<String, String[]> WORDS = new HashMap<>();
    static { read(GameKeys.NEWER); }

    private Offered() {}

    private static void read(boolean newer) {
        try (InputStream in = Offered.class.getResourceAsStream("/atw-rebrand/settings-shown.json")) {
            if (in == null) return;
            JsonObject file = new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (String part : newer ? new String[] {"out", "out-newer"} : new String[] {"out"})
                for (Map.Entry<String, JsonElement> each : file.getAsJsonObject(part).entrySet()) OUT.addAll(java.util.List.of(each.getValue().getAsString().split(", ")));
            for (Map.Entry<String, JsonElement> each : file.getAsJsonObject("words").entrySet()) {
                JsonArray words = each.getValue().getAsJsonArray();
                WORDS.put(each.getKey(), new String[] {words.get(0).getAsString(), words.get(1).getAsString()});
            }
        } catch (java.io.IOException | RuntimeException unreadable) { ATWRebrand.log("Settings without a use are shown: " + unreadable); }
    }

    private static String alone(String id) { return id.substring(id.indexOf('/') + 1); }

    /** Whether a setting does nothing here. */
    public static boolean out(String id) { return OUT.contains(id) || OUT.contains(alone(id)); }

    private static String word(String id, int which, String theirs) {
        String[] ours = WORDS.getOrDefault(id, WORDS.get(alone(id)));
        return plain(ours == null || ours[which].isEmpty() ? theirs : ours[which]);
    }

    public static String name(String id, String theirs) { return word(id, 0, theirs); }

    public static String text(String id, String theirs) { return word(id, 1, theirs); }

    /** For words nobody has looked at yet, such as those of a new version: they never name Lunar. */
    public static String plain(String words) {
        if (words == null || !words.contains("L")) return words;
        return words.replaceAll("\\b(?:Lunar Client|Lunar|LC)\\b(?=['\u2019]s)", "the client").replaceAll("\\b(?:Lunar Client|LC|Lunar)\\b", "client").replaceFirst("^client\\b", "Client").replaceFirst("^the client\\b", "The client");
    }
}
