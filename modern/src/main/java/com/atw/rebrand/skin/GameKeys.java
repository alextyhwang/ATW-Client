package com.atw.rebrand.skin;

import com.atw.modern.game.GameOptions;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;

/** The newer versions' keys and mouse speed, named as in options.txt. */
final class GameKeys {
    /** For the few things shared code does differently in the versions after 1.8.9. */
    static final boolean NEWER = true;

    private GameKeys() {}

    static Map<String, String> now() {
        Options game = GameOptions.options();
        Map<String, String> keys = new LinkedHashMap<>();
        for (KeyMapping key : game.keyMappings) keys.put("key_" + key.getName(), key.saveString());
        //#if MC >= 11900
        keys.put("mouseSensitivity", String.valueOf(game.sensitivity().get()));
        //#else
        keys.put("mouseSensitivity", String.valueOf(game.sensitivity));
        //#endif
        return keys;
    }

    static void take(Map<String, String> keys) {
        Options game = GameOptions.options();
        for (KeyMapping key : game.keyMappings) {
            String name = keys.get("key_" + key.getName());
            if (name != null && name.startsWith("key.")) key.setKey(InputConstants.getKey(name));
        }
        KeyMapping.resetMapping();
        String mouse = keys.get("mouseSensitivity");
        if (mouse != null && mouse.matches("[0-9]+([.][0-9]+)?")) {
            double speed = Math.min(1, Double.parseDouble(mouse));
            //#if MC >= 11900
            game.sensitivity().set(speed);
            //#else
            game.sensitivity = speed;
            //#endif
        }
        game.save();
    }
}
