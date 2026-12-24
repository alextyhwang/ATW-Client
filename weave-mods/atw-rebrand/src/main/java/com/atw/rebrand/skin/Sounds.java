package com.atw.rebrand.skin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.util.ResourceLocation;

/** ATW menu actions follow the interface sounds setting. */
public final class Sounds {
    private Sounds() {}

    static void play(String name) {
        if (!Theme.sounds() || LunarButtons.failed()) return;
        ISound sound = "click".equals(name)
                ? PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1)
                : PositionedSoundRecord.create(new ResourceLocation("atw", name));
        Minecraft.getMinecraft().getSoundHandler().playSound(sound);
    }

    /** The sound hook leaves Minecraft and Lunar buttons alone. */
    public static ISound replace(ISound sound) { return sound; }
}
