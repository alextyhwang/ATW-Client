package com.atw.rebrand.skin;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;

/** Minecraft 1.8.9's keys and mouse speed, named as in options.txt. */
final class GameKeys {
    /** For the few things shared code does differently in the versions after 1.8.9. */
    static final boolean NEWER = false;

    private GameKeys() {}

    static Map<String, String> now() {
        GameSettings game = Minecraft.getMinecraft().gameSettings;
        Map<String, String> keys = new LinkedHashMap<>();
        for (KeyBinding key : game.keyBindings) keys.put("key_" + key.getKeyDescription(), String.valueOf(key.getKeyCode()));
        keys.put("mouseSensitivity", String.valueOf(game.mouseSensitivity));
        return keys;
    }

    static void take(Map<String, String> keys) {
        GameSettings game = Minecraft.getMinecraft().gameSettings;
        for (KeyBinding key : game.keyBindings) {
            String code = keys.get("key_" + key.getKeyDescription());
            if (code != null && code.matches("-?[0-9]{1,4}")) key.setKeyCode(Integer.parseInt(code));
        }
        KeyBinding.resetKeyBindingArrayAndHash();
        String mouse = keys.get("mouseSensitivity");
        if (mouse != null && mouse.matches("[0-9]+([.][0-9]+)?")) game.mouseSensitivity = Math.min(1, Float.parseFloat(mouse));
        game.saveOptions();
    }
}
