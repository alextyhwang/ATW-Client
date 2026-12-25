package com.atw.modern.game;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.resources.language.I18n;

/** Minecraft's keys and those of mods. */
public final class KeyBinds {
    private static final java.util.Set<String> ALONE = java.util.Set.of("key.debug.modifier", "key.debug.overlay");

    private KeyBinds() {}

    public static String category(KeyMapping key) {
        //#if MC >= 12109
        return GameOptions.key(key.getCategory().label());
        //#else
        return key.getCategory();
        //#endif
    }

    /** By category, whose name is a key of the language files. Categories and keys are in the order of Minecraft's page. */
    public static Map<String, List<Setting>> all() {
        KeyMapping[] keys = GameOptions.options().keyMappings.clone();
        Arrays.sort(keys);
        Map<String, List<Setting>> all = new LinkedHashMap<>();
        for (KeyMapping key : keys) if (!com.atw.rebrand.skin.Offered.out(key.getName())) all.computeIfAbsent(category(key), ignored -> new ArrayList<>()).add(of(key));
        return all;
    }

    private static Setting of(KeyMapping key) {
        return new Setting(Setting.Kind.KEY, key.getName(), I18n.get(key.getName())) {
            /** Minecraft says only the letter of what is pressed together with F3. */
            private final boolean together = category(key).endsWith("debug") && !ALONE.contains(key.getName());

            @Override public String value() { return key.isUnbound() ? "Not set" : (together ? "F3 + " : "") + key.getTranslatedKeyMessage().getString(); }

            @Override public boolean plain() { return key.isDefault(); }

            @Override public void reset() { put(key.getDefaultKey()); }

            /** As Minecraft sees it: two keys that come the same are meant to be. */
            @Override public String clash() {
                if (key.isUnbound()) return "";
                List<String> others = new ArrayList<>();
                for (KeyMapping each : GameOptions.options().keyMappings) if (each != key && key.same(each) && !(key.isDefault() && each.isDefault())) others.add(I18n.get(each.getName()));
                return String.join(", ", others);
            }

            @Override public void bind(Object to) { put(to == null ? InputConstants.UNKNOWN : (InputConstants.Key) to); }

            private void put(InputConstants.Key to) {
                key.setKey(to);
                KeyMapping.resetMapping();
                GameOptions.options().save();
            }
        };
    }

    public static void resetAll() {
        for (KeyMapping key : GameOptions.options().keyMappings) key.setKey(key.getDefaultKey());
        KeyMapping.resetMapping();
        GameOptions.options().save();
    }

    public static boolean plain() {
        for (KeyMapping key : GameOptions.options().keyMappings) if (!key.isDefault()) return false;
        return true;
    }

    /** Minecraft's object for a mouse button; button is ours, see {@link Keys#mouseFromGame}. */
    public static Object mouse(int button) { return InputConstants.Type.MOUSE.getOrCreate(Keys.mouseToGame(button)); }

    /** Whether this is a key at all, and not one Minecraft has no number for. */
    public static boolean known(Object key) { return key != null && !key.equals(InputConstants.UNKNOWN); }
}
