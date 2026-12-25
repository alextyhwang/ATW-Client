package com.atw.rebrand.skin;

import com.atw.modern.game.GameOptions;
import com.atw.modern.game.GamePages;
import com.atw.modern.game.HostWorld;
import com.atw.modern.game.KeyBinds;
import com.atw.modern.game.Languages;
import com.atw.modern.game.Setting;
import com.atw.modern.game.VideoPage;
import com.atw.modern.link.SodiumOptions;
import com.atw.rebrand.skin.OptionRows.Kind;
import com.atw.rebrand.skin.OptionRows.Row;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.resources.language.I18n;

/**
 * Every setting there is, whoever made it, sorted by subject, with one search over all of them. {@link #PLACES} says where Minecraft's options go. One that is
 * missing there, such as a new one, still shows at the end of General.
 */
public final class SettingsPage {
    /** Group, part, and the options in it by the key of their name, mostly without "options." in front. What a version does not have is left out. An option may be in two groups. */
    private static final String[][] PLACES = {
        {SettingsSide.VIDEO, "Display", "fov framerateLimit vsync inactivityFpsLimit guiScale fullscreen exclusiveFullscreen fullscreen.resolution gamma graphicsApi preferDXGIPresent.experimental macFullscreenMenuVisibility"},
        {SettingsSide.VIDEO, "Quality", "graphics.preset graphics renderDistance simulationDistance biomeBlendRadius prioritizeChunkUpdates ao renderClouds renderCloudsDistance particles mipmapLevels entityShadows"
            + " entityDistanceScaling accessibility.menu_background_blurriness cutoutLeaves weatherRadius textureFiltering maxAnisotropy improvedFog improvedTransparency"},
        {SettingsSide.VIDEO, "Preferences", "debugGuiScale autosaveIndicator vignette attackIndicator chunkFade"},
        {SettingsSide.SOUNDS, "Volume", "soundCategory.*"},
        {SettingsSide.SOUNDS, "Sound", "audioDevice showSubtitles directionalAudio"},
        {SettingsSide.SOUNDS, "Music", "music_frequency musicToast showNowPlayingToast"},
        {SettingsSide.CONTROLS, "Mouse", "sensitivity mouseWheelSensitivity discrete_mouse_scroll invertMouse invertMouseX invertMouseY rawMouseInput touchscreen allowCursorChanges ctrlClickEmulatesRightClick"},
        {SettingsSide.CONTROLS, "Movement", "key.sneak key.sprint key.attack key.use autoJump sprintWindow"},
        {SettingsSide.CONTROLS, "Other", "quitShortcuts operatorItemsTab"},
        {SettingsSide.CHAT, "Messages", "chat.visibility chat.color chat.links chat.links.prompt chatPreview autoSuggestCommands hideMatchedNames onlyShowSecureChat chat.drafts reducedDebugInfo narrator"},
        {SettingsSide.CHAT, "Look", "chat.opacity accessibility.text_background_opacity chat.scale chat.line_spacing chat.delay_instant chat.width chat.height.focused chat.height.unfocused"},
        {SettingsSide.SKIN, null, "mainHand"},
        {SettingsSide.ACCESSIBILITY, "Reading", "narrator accessibility.narrator_hotkey showSubtitles accessibility.high_contrast accessibility.high_contrast_block_outline accessibility.text_background_opacity"
            + " accessibility.text_background chat.opacity chat.line_spacing chat.delay_instant notifications.display_time"},
        {SettingsSide.ACCESSIBILITY, "Movement", "viewBobbing screenEffectScale fovEffectScale darknessEffectScale damageTiltStrength rotateWithMinecart"},
        {SettingsSide.ACCESSIBILITY, "Pictures", "glintSpeed glintStrength hideLightningFlashes accessibility.menu_background_blurriness darkMojangStudiosBackgroundColor accessibility.panorama_speed hideSplashTexts"},
        {SettingsSide.LANGUAGE, "Letters", "forceUnicodeFont japaneseGlyphVariants"},
        {SettingsSide.ONLINE, "Servers", "allowServerListing"},
        {SettingsSide.ONLINE, "Realms", "realmsNotifications realmsNotifications.button"},
        {SettingsSide.ONLINE, "Friends", "inGameNotification sharePresence"},
        {SettingsSide.GENERAL, "Minecraft", "telemetry.button"},
    };
    /** Kinds of keys by the end of their name, in the order of the page. Mods' own come before the last. */
    private static final List<String> KEYS = List.of("movement", "gameplay", "inventory", "creative", "multiplayer", "spectator", "misc", "", "debug");
    /** Room for the words in the bar beside the search field. */

    private static String group = SettingsSide.GENERAL;
    /** Minecraft's options, and the rows of the groups that stay as they are during a visit. */
    private static Map<String, Setting> options;
    private static final Map<String, List<Row>> MADE = new java.util.HashMap<>();
    /** What this frame shows. */
    private static List<Row> shown = List.of();

    private SettingsPage() {}

    static void reset() {
        Search.warm();
        group = SettingsSide.GENERAL;
        OptionRows.close();
        forget();
    }

    private static void forget() {
        options = null;
        MADE.clear();
        SodiumOptions.forget();
    }

    /** The window closes, or another tab or page opens. */
    static void leave() {
        if (options == null) return;
        OptionRows.close();
        forget();
        VideoPage.leave();
    }

    static void choose(String next) {
        OptionRows.close();
        group = next;
    }

    // ---- Drawing ----

    static List<Row> rows() { return shown; }

    static void draw() {
        OptionRows.embed();
        VideoPage.visit();
        String wanted = OptionRows.wanted();
        List<String> groups = groups();
        if (!groups.contains(group)) group = groups.get(0);
        int[] hits = null;
        if (wanted.isEmpty()) shown = of(group);
        else {
            hits = new int[groups.size()];
            int[] count = hits;
            shown = Search.rows(wanted, search -> found(groups, search, count));
        }
        Page.rect(Room.left, Room.top, Room.width, Room.BAR, 0xFF1B1B1E);
        OptionRows.draw();
        OptionRows.searchField(Room.left + Room.INSET, 270);
        SettingsSide.draw(groups, groups.indexOf(group), hits, index -> { Sounds.play("click"); choose(groups.get(index)); });
        if (hits == null) parts();
    }

    /** The parts of a long group. A click goes there. */
    private static void parts() {
        List<Row> rows = shown, parts = new ArrayList<>();
        float from = Room.left + Room.INSET + 34 + 270, room = Room.right - 8 - from;
        for (Row row : rows) if (row.part != null && (room -= Page.width(row.part, Type.BAR) + 20) > 0) parts.add(row);
        if (parts.size() < 2) return;
        List<String> names = new ArrayList<>();
        for (Row part : parts) names.add(part.part);
        Page.filters(names, OptionRows.part(rows, parts), from, Room.right - 8, chosen -> { Sounds.play("click"); OptionRows.go(rows, parts.get(chosen)); });
    }

    /** Settings that fit, below the name of their group, the best first. One that is in two groups counts in the first. */
    private static List<Row> found(List<String> groups, Search wanted, int[] hits) {
        List<Row> all = new ArrayList<>();
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (int i = 0; i < hits.length; i++) {
            List<Row> here = new ArrayList<>();
            for (Row row : of(groups.get(i))) if (row.kind != Kind.HEADING && row.fits(wanted) && seen.add(row.setting != null ? row.setting : row.option)) here.add(row);
            hits[i] = here.size();
            if (here.isEmpty()) continue;
            all.add(OptionRows.heading(groups.get(i), ""));
            all.addAll(here);
        }
        all = Search.sorted(all, Row::level, Row::rank);
        List<FoundMods.Entry> mods = FoundMods.find(wanted, ModsPage.mods(), ModsPage.inside());
        if (!mods.isEmpty()) all.add(OptionRows.heading(FoundMods.HEADING, ""));
        for (FoundMods.Entry mod : mods) all.add(OptionRows.of(mod));
        return all;
    }

    // ---- What is in the groups ----

    static List<String> groups() {
        List<String> groups = new ArrayList<>();
        for (String each : SettingsSide.ALL) if (!of(each).isEmpty()) groups.add(each);
        return groups;
    }

    /** Lunar answers a moment later and shows and hides its own, so its rows are made anew each time. */
    static List<Row> of(String group) {
        List<Row> rows = new ArrayList<>(), ours = MADE.computeIfAbsent(group, SettingsPage::made);
        String lunar = group.equals(SettingsSide.GENERAL) ? "general" : group.equals(SettingsSide.PERFORMANCE) ? "performance" : group.equals(SettingsSide.KEYS) ? "controls" : null;
        if (lunar == null) return ours;
        List<Row> theirs = OptionRows.lunar(lunar);
        boolean last = group.equals(SettingsSide.KEYS);
        if (last) rows.addAll(ours);
        if (!theirs.isEmpty()) {
            if (theirs.get(0).kind == Kind.HEADING) theirs.get(0).part = "Client";
            else rows.add(head("Client", "Client"));
            rows.addAll(theirs);
        }
        if (!last) rows.addAll(ours);
        return rows;
    }

    private static Row head(String name, String part) {
        Row row = OptionRows.heading(name, "");
        row.part = part;
        return row;
    }

    private static void part(List<Row> rows, String name, List<Setting> settings) {
        if (settings.isEmpty()) return;
        if (name != null) rows.add(head(name, name));
        for (Setting setting : settings) {
            Row row = OptionRows.of(setting);
            // For the search.
            row.text = setting.text();
            rows.add(row);
        }
    }

    private static List<Row> made(String group) {
        if (options == null) options = GameOptions.all();
        List<Row> rows = new ArrayList<>();
        if (group.equals(SettingsSide.SKIN)) part(rows, null, com.atw.modern.game.SkinParts.all());
        if (group.equals(SettingsSide.KEYS)) keys(rows);
        for (String[] place : PLACES) if (place[0].equals(group)) {
            List<Setting> settings = placed(place[2]);
            if (group.equals(SettingsSide.GENERAL)) settings.addAll(GamePages.general());
            if (group.equals(SettingsSide.ONLINE) && place[1].equals("Friends")) settings.addAll(0, GamePages.online());
            part(rows, place[1], settings);
        }
        switch (group) {
            case SettingsSide.GENERAL -> {
                part(rows, "Names", List.of(com.atw.modern.feature.NameMarks.row()));
                part(rows, "New in this version", lost());
            }
            case SettingsSide.PERFORMANCE -> {
                part(rows, "Shaders", com.atw.modern.link.ShaderSize.rows());
                SodiumOptions.all().forEach((mod, settings) -> {
                    int at = rows.size();
                    part(rows, mod, settings);
                    // "BBE" is short enough for the bar, but nobody knows what it is.
                    if (!settings.isEmpty()) rows.get(at).name = SodiumOptions.title(mod);
                });
            }
            case SettingsSide.LANGUAGE -> part(rows, "Language", Languages.all());
            case SettingsSide.WORLD -> {
                part(rows, "Host World", HostWorld.host());
                part(rows, "World", HostWorld.world());
            }
            default -> { }
        }
        return rows;
    }

    private static List<Setting> placed(String keys) {
        List<Setting> found = new ArrayList<>();
        for (String key : keys.split(" ")) {
            if (key.endsWith("*")) for (Map.Entry<String, Setting> each : options.entrySet()) {
                if (each.getKey().startsWith(key.substring(0, key.length() - 1))) found.add(each.getValue());
            }
            Setting setting = options.getOrDefault("options." + key, options.get(key));
            if (setting != null && !GameOptions.elsewhere(setting.id)) found.add(setting);
        }
        return found;
    }

    /** Options of Minecraft that no group names. */
    static List<Setting> lost() {
        if (options == null) options = GameOptions.all();
        Set<String> known = new HashSet<>();
        for (String[] place : PLACES) for (Setting setting : placed(place[2])) known.add(setting.id);
        List<Setting> lost = new ArrayList<>();
        for (Setting setting : options.values()) if (!known.contains(setting.id) && !GameOptions.elsewhere(setting.id)) lost.add(setting);
        return lost;
    }

    private static void keys(List<Row> rows) {
        Map<String, List<Setting>> all = KeyBinds.all();
        List<String> kinds = new ArrayList<>(all.keySet());
        kinds.sort(java.util.Comparator.comparingInt(SettingsPage::order));
        boolean others = false;
        for (String kind : kinds) {
            int order = order(kind);
            String name = I18n.get(kind), word = order < 3 || order == KEYS.size() - 1 ? Surface.sentenceCase(KEYS.get(order).toUpperCase(Locale.ROOT)) : others ? null : "Other";
            if ("Other".equals(word)) others = true;
            part(rows, name, all.get(kind));
            rows.get(rows.size() - all.get(kind).size() - 1).part = word;
        }
        part(rows, null, List.of(new Setting(Setting.Kind.BUTTON, "controls.resetAll", "All of Minecraft's keys") {
            @Override public String value() { return "Reset"; }

            @Override public String text() { return "The mods' keys stay."; }

            @Override public boolean usable() { return !KeyBinds.plain(); }

            @Override public void press() { KeyBinds.resetAll(); }
        }));
    }

    private static int order(String kind) {
        int at = KEYS.indexOf(kind.substring(kind.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT));
        return at < 0 ? KEYS.indexOf("") : at;
    }
}
