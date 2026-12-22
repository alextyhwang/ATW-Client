package com.atw.levelhead;

import com.atw.levelhead.command.LevelHeadCommand;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;

/** Level Head's page in the ATW menu, which finds it at runtime. The format is in weave-mods/MODULE_SETTINGS.md. */
public final class LevelHeadSettings {
    private static final List<String> MODES = List.of("Bed Wars stats", "Network level");
    private static volatile String keyCheck = "";

    private LevelHeadSettings() {}

    public static Map<String, Object> describe() {
        ATWLevelHead mod = ATWLevelHead.getInstance();
        return mod == null ? null : describe(mod);
    }

    static Map<String, Object> describe(ATWLevelHead mod) {
        return Map.of("id", "atw-levelhead", "name", "Level Head",
                "about", "Shows levels and Bed Wars stats above players and in the player list on Hypixel.",
                "get", (Supplier<Object>) () -> mod.getConfig().isEnabled(), "set", (Consumer<Object>) on -> mod.setEnabled((Boolean) on),
                "settings", List.of(
                        Map.of("type", "choice", "name", "Show", "text", "Bed Wars stats appear during a game; everywhere else you see the network level.",
                                "choices", MODES, "default", MODES.get(0), "get", (Supplier<Object>) () -> MODES.get(mod.getConfig().isBedwarsMode() ? 0 : 1),
                                "set", (Consumer<Object>) mode -> mod.setDisplayMode(MODES.get(0).equals(mode) ? "bedwars" : "level")),
                        Map.of("type", "switch", "name", "Dark box behind tags", "text", "Makes the tag above a player easier to read.", "default", false,
                                "get", (Supplier<Object>) () -> mod.getConfig().isBackgroundEnabled(), "set", (Consumer<Object>) on -> {
                                    mod.getConfig().setBackgroundEnabled((Boolean) on);
                                    mod.getConfig().save();
                                }),
                        Map.of("type", "group", "name", "Hypixel API key"),
                        Map.of("type", "secret", "name", "API key", "text", "Needed for Bed Wars stats. Get your own from Hypixel's developer site.",
                                "get", (Supplier<Object>) () -> mod.hasHypixelApiKey() ? "************" : "", "set", (Consumer<Object>) key -> chooseKey(mod, (String) key)),
                        Map.of("type", "button", "name", "Test the key", "text", "Asks Hypixel once whether the saved key works.", "label", "Test key",
                                "note", (Supplier<Object>) () -> keyCheck, "press", (Supplier<Object>) () -> testKey(mod)),
                        Map.of("type", "fold", "name", "Advanced"),
                        chat("Stats of people in chat", "Looks up everyone who talked in the last two minutes.", mod::requestRecentChatStats),
                        chat("Level Head status", "Writes the current mode, saved players and lookups to chat.", () -> new LevelHeadCommand(mod).sendStatus()),
                        chat("Where am I", "Writes what Level Head thinks this lobby or game is.", () -> {
                            mod.logHypixelContextDebug();
                            mod.sendChat(mod.hypixelContextSummary());
                        }),
                        Map.of("type", "button", "name", "Look everyone up again", "text", "Forgets who is shown now and starts over.", "label", "Reload", "press", (Supplier<Object>) () -> {
                            mod.reload();
                            return "Reloaded";
                        }),
                        Map.of("type", "button", "name", "Saved levels and stats", "text", "Deletes the levels and stats kept from earlier games.", "label", "Clear", "press", (Supplier<Object>) () -> {
                            mod.clearCache();
                            return "Cleared";
                        })));
    }

    private static void chooseKey(ATWLevelHead mod, String key) {
        keyCheck = "";
        if (key.isEmpty()) mod.clearHypixelApiKey();
        else if (LevelHeadCommand.looksLikeApiKey(key)) mod.setHypixelApiKey(key);
        else throw new IllegalArgumentException("That is not a Hypixel key");
    }

    private static String testKey(ATWLevelHead mod) {
        if (!mod.hasHypixelApiKey()) return "Add a key first";
        keyCheck = "Checking...";
        mod.checkHypixelApiKey(answer -> keyCheck = answer);
        return "";
    }

    private static Map<String, Object> chat(String name, String text, Runnable action) {
        return Map.of("type", "button", "name", name, "text", text, "label", "Write to chat", "press", (Supplier<Object>) () -> {
            if (Minecraft.getMinecraft().thePlayer == null) return "Join a world first";
            action.run();
            return "Written to chat";
        });
    }
}
