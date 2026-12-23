package com.atw.audiofollow;

import java.util.Map;

/** Audio Follow's page in the ATW menu, which finds it at runtime. The format is in weave-mods/MODULE_SETTINGS.md. */
public final class AudioFollowSettings {
    private AudioFollowSettings() {}

    public static Map<String, Object> describe() {
        return Map.of("id", "atw-audio-follow", "name", "Audio Follow",
                "about", "Moves the game's sound along when you switch headphones or speakers. It works by itself; there may be a short silence during the change.");
    }
}
