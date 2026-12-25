package com.atw.rebrand.skin;

import static com.atw.rebrand.hook.LunarNames.*;

import com.atw.rebrand.ATWRebrand;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiSnooper;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.resources.Language;
import net.minecraft.client.resources.LanguageManager;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.EnumDifficulty;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.storage.WorldInfo;

/** What is in each group of the Settings tab: Minecraft's settings, OptiFine's and Lunar's, sorted by subject. */
final class GameRows {
    /** Lunar's options that belong to another subject than Lunar's own list says: their id, the group, the heading there, and the option of the game they follow, if any. */
    static final Map<String, String[]> MOVED = Map.ofEntries(
            Map.entry("borderlessFullscreen", new String[]{SettingsSide.VIDEO, "Display", "USE_FULLSCREEN"}), moved("minimalViewBobbing", SettingsSide.VIDEO, "Display"),
            moved("redString", SettingsSide.VIDEO, "Details"), moved("clearGlass", SettingsSide.VIDEO, "Details"),
            moved("fireHeight", SettingsSide.VIDEO, "Details"), moved("shieldHeight", SettingsSide.VIDEO, "Details"),
            moved("achievements", SettingsSide.GENERAL, "Game"), moved("mainMenuVolume", SettingsSide.SOUNDS, "Main menu"), moved("mainMenuMuted", SettingsSide.SOUNDS, "Main menu"),
            moved("rawMouseInput", SettingsSide.CONTROLS, "Mouse"), moved("disableHotbarScrolling", SettingsSide.CONTROLS, "Mouse"), moved("modernKeybindHandling", SettingsSide.CONTROLS, "Keyboard"),
            moved("verifyTransfers", SettingsSide.ONLINE, "Servers"), moved("cycleModProfiles", SettingsSide.KEYS, "Client"));

    private static Map.Entry<String, String[]> moved(String id, String group, String heading) { return Map.entry(id, new String[]{group, heading}); }

    /** Lunar's headings by their id, shorter than its own, and those that get a word in the bar. */
    private static final Map<String, String> HEADINGS = Map.ofEntries(Map.entry("generalOptions", "Game"), Map.entry("hudOptions", "HUD"), Map.entry("notificationOptions", "Notifications"), Map.entry("modOptions", "Mods page"),
            Map.entry("cosmeticOptions", "What others wear"), Map.entry("emoteOptions", "Emotes"), Map.entry("globalColorOptions", "Colors of all mods"), Map.entry("globalNumberOptions", "Sizes of all mods"),
            Map.entry("globalBooleanOptions", "Backgrounds and text of all mods"), Map.entry("entityOptions", "Entities"), Map.entry("renderOptions", "Armor"));
    private static final Map<String, String> SHORT = Map.of("generalOptions", "Game", "hudOptions", "HUD", "notificationOptions", "Notifications", "cosmeticOptions", "Others", "globalColorOptions", "All mods", "entityOptions", "Entities", "renderOptions", "Armor");

    /** One of Lunar's options with the list and the heading it came under. */
    private record Placed(Object group, Object component, String id, String heading, String word) {}

    private GameRows() {}

    // ---- Lunar's ----

    private static List<Placed> lunar(Object page) {
        List<Placed> all = new ArrayList<>();
        Map<Object, List<Object>> groups = Lunar.get(page, SETTINGS_ROWS);
        for (Map.Entry<Object, List<Object>> group : groups.entrySet()) {
            List<Object> components = ModsWindow.list(group.getValue());
            OptionsPage.addCompactList(page, components);
            String heading = "", word = null;
            for (Object component : components) {
                Object option = OptionsPage.option(component);
                String id = Lunar.call(option, "getId");
                if (Lunar.is(component, SECTION)) {
                    heading = HEADINGS.getOrDefault(id, OptionsPage.title(component));
                    word = SHORT.get(id);
                } else all.add(new Placed(group.getKey(), component, id, heading, word));
            }
        }
        return all;
    }

    /** Lunar's own group of that name, as its button says it. */
    private static boolean from(Placed option, String group) { return option.group.toString().equalsIgnoreCase(group); }

    private static GameRow row(Placed option) {
        GameRow row = new GameRow(GameRow.Kind.LUNAR, "");
        row.components = List.of(option.component);
        row.group = option.group;
        return row;
    }

    /** What stays of one of Lunar's groups, under Lunar's headings. The first gets the given one, if any. */
    private static List<GameRow> rest(List<Placed> lunar, String group, String word) {
        List<GameRow> rows = new ArrayList<>();
        String heading = null;
        for (Placed option : lunar) {
            if (!from(option, group) || MOVED.containsKey(option.id)) continue;
            if (!option.heading.equals(heading)) {
                heading = option.heading;
                boolean first = rows.isEmpty() && word != null;
                rows.add(GameRow.heading(first ? word : heading.isEmpty() ? "Client" : heading, first ? word : option.word));
            }
            rows.add(row(option));
        }
        return rows;
    }

    /** Lunar's options that were moved here go to the end of what is under that heading, or get the heading. */
    private static void merge(List<GameRow> rows, List<Placed> lunar, String group) {
        for (Placed option : lunar) {
            String[] to = MOVED.get(option.id);
            if (to == null || !to[0].equals(group)) continue;
            int at = -1;
            boolean here = false;
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).kind == GameRow.Kind.HEADING) here = rows.get(i).name.equals(to[1]);
                if (here) at = i;
                if (here && to.length > 2 && rows.get(i).name.equals(GameOptions.named(to[2]))) break;
            }
            if (at < 0) {
                rows.add(GameRow.heading(to[1], null));
                at = rows.size() - 1;
            }
            rows.add(at + 1, row(option));
            if (option.id.equals("borderlessFullscreen")) GameOptions.borderless = () -> Boolean.TRUE.equals(Lunar.call(OptionsPage.option(option.component), "get"));
        }
    }

    // ---- The groups ----

    static List<String> groups() {
        List<String> names = new ArrayList<>(SettingsSide.ALL);
        // 1.8.9 has nothing for it: its few such settings are with the others of their kind.
        names.remove(SettingsSide.ACCESSIBILITY);
        if (!GameActions.ownWorld()) names.remove(SettingsSide.WORLD);
        return names;
    }

    static List<GameRow> of(String group, Object page) {
        List<Placed> lunar = lunar(page);
        List<GameRow> rows = new ArrayList<>();
        switch (group) {
            case SettingsSide.GENERAL: rows.addAll(rest(lunar, "General", null)); break;
            case SettingsSide.KEYS: keys(rows, lunar); rows.addAll(rest(lunar, "Controls", "Client")); break;
            case SettingsSide.SOUNDS: sounds(rows); break;
            case SettingsSide.SKIN: skin(rows); break;
            case SettingsSide.WORLD: world(rows); break;
            default: break;
        }
        for (GameOptions.Part part : GameOptions.PARTS) if (part.group().equals(group)) rows.addAll(GameOptions.rows(part));
        switch (group) {
            case SettingsSide.GENERAL: general(rows); break;
            case SettingsSide.VIDEO: video(rows); break;
            case SettingsSide.PERFORMANCE: metal(rows); rows.addAll(rest(lunar, "Performance", "Client")); break;
            case SettingsSide.LANGUAGE: language(rows); break;
            case SettingsSide.ONLINE: online(rows); break;
            default: break;
        }
        merge(rows, lunar, group);
        return rows;
    }

    static GameRow button(String name, String text, String label, Runnable press) {
        GameRow row = new GameRow(GameRow.Kind.BUTTON, name) { @Override void press() { press.run(); } };
        row.label = label;
        return row.says(text);
    }

    private static boolean after(List<GameRow> rows, String heading, GameRow... more) {
        for (int i = 0; i < rows.size(); i++) if (rows.get(i).kind == GameRow.Kind.HEADING && rows.get(i).name.equals(heading)) return rows.addAll(i + 1, List.of(more));
        return false;
    }

    /** One of the game's own pages. It leads back here. */
    static void open(GuiScreen page) { Minecraft.getMinecraft().displayGuiScreen(page); }

    private static GuiScreen here() { return Minecraft.getMinecraft().currentScreen; }

    private static void general(List<GameRow> rows) {
        Minecraft game = Minecraft.getMinecraft();
        GameRow marks = new GameRow(GameRow.Kind.SWITCH, MarkRow.NAME) {
            @Override boolean on() { return Theme.marks(); }

            @Override void flip() { Theme.marks(!Theme.marks()); }

            @Override boolean plain() { return Theme.marks(); }

            @Override void reset() { Theme.marks(true); }
        }.called(MarkRow.ID).says(MarkRow.TEXT);
        if (!after(rows, "What others wear", marks)) rows.add(marks);
        rows.add(button("Snooper data", "What Minecraft knows about your computer.", "Show", () -> open(new GuiSnooper(here(), game.gameSettings))));
        GameRow secret = new GameRow(GameRow.Kind.BUTTON, "Super secret settings") {
            @Override void press() { game.entityRenderer.activateNextShader(); }

            @Override boolean enabled() { return game.theWorld != null && OpenGlHelper.shadersSupported; }

            @Override String note() { return !enabled() ? "Only in a world" : game.entityRenderer.isShaderActive() ? "On" : ""; }
        };
        secret.label = "Next effect";
        rows.add(secret.says("After the last effect the world is normal again."));
        rows.add(GameRow.heading("More pages", null));
        rows.add(button("Waypoints", "", "Open", () -> SettingsPage.lunarPage(WINDOW_WAYPOINTS, 2)));
        if (SettingsPage.staff()) rows.add(button("Staff tools", "", "Open", () -> SettingsPage.lunarPage(WINDOW_STAFF, 3)));
    }

    /** Where the launcher has our own Metal: 1.8.9 on a Mac. */
    private static void metal(List<GameRow> rows) {
        if (!Boolean.getBoolean("atw.metal.offered")) return;
        rows.add(new GameRow(GameRow.Kind.SWITCH, "Metal (new)") {
            @Override boolean on() { return Theme.metal(); }

            @Override void flip() { Theme.metal(!Theme.metal()); }

            @Override String note() { return Theme.metal() != Boolean.getBoolean("atw.gl.on") ? "Next start" : ""; }

            @Override boolean plain() { return !Theme.metal(); }

            @Override void reset() { Theme.metal(false); }
        }.called("atw.metal").says("Draws faster. Without shaders."));
    }

    private static void video(List<GameRow> rows) {
        if (!GameOptions.optifine()) return;
        after(rows, "Animations", button("Everything that moves", "", "All on", () -> GameOptions.optifine("setAllAnimations", true)),
                button("Nothing that moves", "", "All off", () -> GameOptions.optifine("setAllAnimations", false)));
        after(rows, "Quality", button("Shaders", "", "Shaders", ModsWindow::showShaders),
                button("Resource packs", "", "Packs", ModsWindow::showPacks));
        GameRow all = button("All video settings", "Resets OptiFine's too and switches shaders off.", "Reset", () -> {
            GameOptions.optifine("resetSettings");
            GameOptions.measureAgain();
        });
        all.asks = true;
        rows.add(all);
    }

    private static void sounds(List<GameRow> rows) {
        GameSettings settings = GameOptions.settings();
        rows.add(GameRow.heading("Volume", null));
        for (SoundCategory category : SoundCategory.values()) rows.add(new GameRow(GameRow.Kind.SLIDER, GameOptions.words("soundCategory." + category.getCategoryName())) {
            @Override double share() { return settings.getSoundLevel(category); }

            @Override void share(double to, boolean done) {
                if ((float) to != settings.getSoundLevel(category)) settings.setSoundLevel(category, (float) to);
                if (!done) return;
                settings.saveOptions();
                Minecraft.getMinecraft().getSoundHandler().playSound(PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1));
            }

            @Override String value() { return share() == 0 ? "Off" : Math.round(share() * 100) + "%"; }

            @Override String digits() { return String.valueOf(Math.round(share() * 100)); }

            @Override void type(double number) { share(Math.max(0, Math.min(1, number / 100)), true); }

            @Override boolean plain() { return share() == 1; }

            @Override void reset() { share(1, true); }
        }.called("soundCategory." + category.getCategoryName()));
    }

    private static void skin(List<GameRow> rows) {
        GameSettings settings = GameOptions.settings();
        rows.add(GameRow.heading("What others see of your skin", null));
        for (EnumPlayerModelParts layer : EnumPlayerModelParts.values()) rows.add(new GameRow(GameRow.Kind.SWITCH, Surface.quiet(layer.func_179326_d().getUnformattedText())) {
            @Override boolean on() { return settings.getModelParts().contains(layer); }

            @Override void flip() {
                settings.switchModelPartEnabled(layer);
                settings.saveOptions();
            }
        }.called("skin." + layer.getPartName()));
        rows.add(GameRow.heading("Skins and capes", null));
        rows.add(button("Your skin and cape", "", "Skin", ModsWindow::showSkin));
        try {
            Class<?> cape = Class.forName("net.optifine.gui.GuiScreenCapeOF");
            rows.add(button("OptiFine cape", "", "Open", () -> {
                try { open((GuiScreen) cape.getConstructors()[0].newInstance(here())); }
                catch (ReflectiveOperationException error) { ATWRebrand.log("No cape page: " + error); }
            }));
        } catch (ClassNotFoundException | LinkageError none) { }
    }

    private static void language(List<GameRow> rows) {
        Minecraft game = Minecraft.getMinecraft();
        LanguageManager languages = game.getLanguageManager();
        rows.add(GameRow.heading("Language", null));
        int first = rows.size();
        for (Language language : languages.getLanguages()) {
            // "English (US)"
            String[] words = language.toString().split(" \\(", 2);
            // The one in use comes first.
            rows.add(language.equals(languages.getCurrentLanguage()) ? first : rows.size(), new GameRow(GameRow.Kind.PICK, words[0]) {
                @Override boolean on() { return language.equals(languages.getCurrentLanguage()); }

                @Override String value() { return words.length < 2 ? "" : words[1].replaceFirst("\\)$", ""); }

                /** The steps Minecraft's own list takes. */
                @Override void press() {
                    languages.setCurrentLanguage(language);
                    game.gameSettings.language = language.getLanguageCode();
                    game.refreshResources();
                    game.fontRendererObj.setUnicodeFlag(languages.isCurrentLocaleUnicode() || game.gameSettings.forceUnicodeFont);
                    game.fontRendererObj.setBidiFlag(languages.isCurrentLanguageBidirectional());
                    game.gameSettings.saveOptions();
                    GameOptions.measureAgain();
                }
            }.called("language." + language.getLanguageCode()).says(language.getLanguageCode()));
        }
    }

    private static void online(List<GameRow> rows) { rows.add(0, GameRow.heading("Servers", null)); }

    // ---- Key binds ----

    private static final List<String> FIRST = List.of("key.categories.movement", "key.categories.gameplay", "key.categories.inventory", "key.categories.multiplayer", "key.categories.misc");

    static KeyBinding[] sorted(KeyBinding[] keys) {
        KeyBinding[] sorted = keys.clone();
        Arrays.sort(sorted, Comparator.comparingInt((KeyBinding key) -> { int at = FIRST.indexOf(key.getKeyCategory()); return at < 0 ? FIRST.size() : at; }).thenComparing(KeyBinding::getKeyCategory).thenComparing(Comparator.naturalOrder()));
        return sorted;
    }

    private static void keys(List<GameRow> rows, List<Placed> lunar) {
        // Lunar also hands some of its own keys to Minecraft's list. Once is enough.
        Set<String> twice = new HashSet<>();
        for (Placed option : lunar) if (from(option, "Controls")) twice.add(OptionsPage.name(option.component).toLowerCase(Locale.ROOT));
        GameSettings settings = GameOptions.settings();
        GameRow all = new GameRow(GameRow.Kind.BUTTON, "All key binds") {
            @Override boolean enabled() { return Arrays.stream(settings.keyBindings).anyMatch(key -> key.getKeyCode() != key.getKeyCodeDefault()); }

            @Override String note() { return enabled() ? "" : "All as they were"; }

            @Override void press() {
                for (KeyBinding key : settings.keyBindings) key.setKeyCode(key.getKeyCodeDefault());
                KeyBinding.resetKeyBindingArrayAndHash();
                settings.saveOptions();
            }
        };
        all.label = "Reset all";
        all.asks = true;
        rows.add(all.called("controls.resetAll").says("The client's own keys stay."));
        String category = "";
        for (KeyBinding key : sorted(settings.keyBindings)) {
            if (Offered.out(key.getKeyDescription())) continue;
            if (!FIRST.contains(key.getKeyCategory()) && twice.contains(GameOptions.words(key.getKeyDescription()).toLowerCase(Locale.ROOT))) continue;
            if (!key.getKeyCategory().equals(category)) {
                category = key.getKeyCategory();
                int at = FIRST.indexOf(category);
                rows.add(GameRow.heading(GameOptions.words(category), at < 0 ? null : List.of("Movement", "Gameplay", "Inventory", "Multiplayer", "Other").get(at)));
            }
            rows.add(new Key(key));
        }
    }

    private static final class Key extends GameRow {
        private final KeyBinding key;

        Key(KeyBinding key) {
            super(Kind.KEY, GameOptions.words(key.getKeyDescription()));
            this.key = key;
            id = key.getKeyDescription();
        }

        @Override String value() { return named(key.getKeyCode()); }

        @Override void bind(int code) {
            GameOptions.settings().setOptionKeyBinding(key, code);
            KeyBinding.resetKeyBindingArrayAndHash();
        }

        @Override boolean clash() {
            if (key.getKeyCode() != 0) for (KeyBinding other : GameOptions.settings().keyBindings) if (other != key && other.getKeyCode() == key.getKeyCode()) return true;
            return false;
        }

        @Override boolean plain() { return key.getKeyCode() == key.getKeyCodeDefault(); }

        @Override void reset() { bind(key.getKeyCodeDefault()); }
    }

    /** A key in words: Minecraft counts the mouse from -100, and letters without a key of their own from 256. */
    static String named(int code) {
        if (code == 0) return "Not set";
        if (code < 0) return code == -100 ? "Left click" : code == -99 ? "Right click" : code == -98 ? "Middle click" : "Mouse button " + (code + 101);
        return code < 256 ? OptionsPage.keys(String.valueOf(org.lwjgl.input.Keyboard.getKeyName(code))) : String.valueOf((char) (code - 256)).toUpperCase(Locale.ROOT);
    }

    // ---- The world ----

    static final String HOST = "Host World";
    private static final List<String> MODES = List.of("survival", "creative", "adventure", "spectator");
    private static int mode;
    private static boolean commands;

    private static void world(List<GameRow> rows) {
        Minecraft game = Minecraft.getMinecraft();
        rows.add(GameRow.heading("Difficulty", "Difficulty"));
        GameRow difficulty = new GameRow(GameRow.Kind.CHOICE, GameOptions.words("options.difficulty")) {
            private WorldInfo info() { return game.theWorld.getWorldInfo(); }

            @Override String value() { return info().isHardcoreModeEnabled() ? "Hardcore" : GameOptions.plain(game.theWorld.getDifficulty().getDifficultyResourceKey()); }

            @Override void step(int by) { info().setDifficulty(EnumDifficulty.getDifficultyEnum(Math.floorMod(game.theWorld.getDifficulty().getDifficultyId() + by, 4))); }

            @Override boolean enabled() { return !info().isHardcoreModeEnabled() && !info().isDifficultyLocked(); }
        };
        rows.add(difficulty.called("options.difficulty").says("Peaceful has no monsters and no hunger."));
        GameRow lock = new GameRow(GameRow.Kind.BUTTON, "Lock the difficulty") {
            @Override void press() { game.theWorld.getWorldInfo().setDifficultyLocked(true); }

            @Override boolean enabled() { return difficulty.enabled(); }

            @Override String note() { return enabled() ? "" : "Locked"; }
        };
        lock.label = "Lock";
        lock.asks = true;
        rows.add(lock.called("difficulty.lock").says("This cannot be undone."));

        rows.add(GameRow.heading(HOST, HOST));
        rows.add(new GameRow(GameRow.Kind.CHOICE, "Game mode of others") {
            @Override String value() { return GameOptions.plain("selectWorld.gameMode." + MODES.get(mode)); }

            @Override void step(int by) { mode = Math.floorMod(mode + by, MODES.size()); }

            @Override boolean enabled() { return !hosted(); }
        }.called("host.mode"));
        rows.add(new GameRow(GameRow.Kind.SWITCH, "Others can use commands") {
            @Override boolean on() { return commands; }

            @Override void flip() { commands = !commands; }

            @Override boolean enabled() { return !hosted(); }
        }.called("host.commands"));
        GameRow open = new GameRow(GameRow.Kind.BUTTON, "Open to your network") {
            @Override void press() { share(); }

            @Override boolean enabled() { return !hosted(); }

            @Override String note() { return hosted() ? "Open" : ""; }
        };
        open.label = "Open world";
        rows.add(open.called("host.open").says("Players on the same network can join until you leave."));
        rows.add(button("Host for friends", "Friends can join from anywhere. Needs a sign-in.", "Open", () -> GameActions.lunarHost()).called("host.friends"));
    }

    private static boolean hosted() {
        IntegratedServer server = Minecraft.getMinecraft().getIntegratedServer();
        return server != null && server.getPublic();
    }

    /** The steps of Minecraft's own page. */
    private static void share() {
        Minecraft game = Minecraft.getMinecraft();
        game.displayGuiScreen(null);
        String port = game.getIntegratedServer().shareToLAN(WorldSettings.GameType.getByName(MODES.get(mode)), commands);
        IChatComponent answer = port != null ? new ChatComponentTranslation("commands.publish.started", port) : new ChatComponentText("commands.publish.failed");
        game.ingameGUI.getChatGUI().printChatMessage(answer);
    }
}
