package com.atw.modern.feature;

import com.atw.modern.Config;
import com.atw.modern.Part;
import com.atw.modern.game.Mc;
import net.minecraft.client.player.LocalPlayer;

/** Minecraft's own edge check while sneaking, without the sneaking. */
public final class SafeWalk {
    private SafeWalk() {}

    public static boolean holds(Object player) {
        if (!Config.get().safeWalk || !(player instanceof LocalPlayer)) return false;
        LocalPlayer p = (LocalPlayer) player;
        return Part.SAFE_WALK.ask(() -> Mc.grounded(p) && !Mc.flying(p) && !p.isPassenger() && !p.isSpectator());
    }

    public static void toggle() {
        Config.get().safeWalk = !Config.get().safeWalk;
        Mc.say("\u00a7bSafe Walk \u00a7f" + (Config.get().safeWalk ? "on" : "off"));
    }
}
