package com.atw.modern.game;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.player.PlayerModelPart;

/** The outer layer of the player's skin, part by part. */
public final class SkinParts {
    private SkinParts() {}

    public static List<Setting> all() {
        List<Setting> all = new ArrayList<>();
        for (PlayerModelPart part : PlayerModelPart.values()) all.add(new Setting(Setting.Kind.SWITCH, "skin." + part.getId(), part.getName().getString()) {
            @Override public boolean on() {
                //#if MC >= 11700
                return GameOptions.options().isModelPartEnabled(part);
                //#else
                return GameOptions.options().getModelParts().contains(part);
                //#endif
            }

            @Override public void flip() {
                //#if MC >= 11700 && MC < 12103
                GameOptions.options().toggleModelPart(part, !on());
                //#else
                GameOptions.options().setModelPart(part, !on());
                //#endif
                GameOptions.options().save();
            }
        });
        return all;
    }
}
