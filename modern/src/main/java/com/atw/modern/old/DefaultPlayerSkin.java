package com.atw.modern.old;

import com.atw.modern.game.Mc;
import java.util.UUID;

public final class DefaultPlayerSkin {
    private DefaultPlayerSkin() {}

    public static ResourceLocation getDefaultSkin(UUID id) {
        return new ResourceLocation(Mc.stockSkin(id));
    }

    public static String getSkinType(UUID id) {
        return Mc.stockSlim(id) ? "slim" : "default";
    }
}
