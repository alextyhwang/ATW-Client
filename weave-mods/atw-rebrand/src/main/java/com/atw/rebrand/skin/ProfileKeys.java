package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Every profile has its own keys and mouse speed, which Lunar leaves to Minecraft. When another profile is chosen, those of now are kept in the
 * folder of the one before, and those of the new one are used where it has some. The launcher puts some there for the profiles
 * that come with it (src/core/onboard/sharedprofiles.h). Lines are as in options.txt.
 */
final class ProfileKeys {
    private static final String FILE = "atw-keys.txt";

    private ProfileKeys() {}

    static void switched(Path before, Path now) {
        try {
            if (before == null || now == null || before.equals(now)) return;
            List<String> lines = new ArrayList<>();
            GameKeys.now().forEach((name, value) -> lines.add(name + ":" + value));
            Files.createDirectories(before);
            Files.write(before.resolve(FILE), lines, StandardCharsets.UTF_8);
            if (Files.isRegularFile(now.resolve(FILE))) GameKeys.take(read(Files.readAllLines(now.resolve(FILE), StandardCharsets.UTF_8)));
        } catch (IOException | RuntimeException failed) {
            ATWRebrand.log("The keys of the profile were not used: " + failed);
        }
    }

    static Map<String, String> read(List<String> lines) {
        Map<String, String> found = new LinkedHashMap<>();
        for (String line : lines) {
            int end = line.indexOf(':');
            if (end > 0) found.put(line.substring(0, end), line.substring(end + 1).trim());
        }
        return found;
    }
}
