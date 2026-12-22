package com.atw.rebrand.skin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.util.ResourceLocation;

/** Menu sounds: our own, listed in atw-rebrand/sounds.json under the master volume. */
public final class Sounds {
    private static final String CLICK = "gui.button.press";

    private Sounds() {}

    static void play(String name) {
        if (Theme.sounds() && !LunarButtons.failed()) Minecraft.getMinecraft().getSoundHandler().playSound(new Note(name));
    }

    /** Minecraft's and Lunar's button click, replaced by the launcher's while interface sounds are on. */
    public static ISound replace(ISound sound) {
        try {
            ResourceLocation name = sound == null ? null : sound.getSoundLocation();
            boolean click = name != null && name.getResourcePath().equals(CLICK) && name.getResourceDomain().equals("minecraft");
            return click && Theme.sounds() && !LunarButtons.failed() ? new Note("click") : sound;
        } catch (RuntimeException | LinkageError error) {
            return sound;
        }
    }

    private static final class Note implements ISound {
        private final ResourceLocation name;

        Note(String name) { this.name = new ResourceLocation("atw", name); }

        @Override public ResourceLocation getSoundLocation() { return name; }
        @Override public boolean canRepeat() { return false; }
        @Override public int getRepeatDelay() { return 0; }
        @Override public float getVolume() { return 1; }
        @Override public float getPitch() { return 1; }
        @Override public float getXPosF() { return 0; }
        @Override public float getYPosF() { return 0; }
        @Override public float getZPosF() { return 0; }
        @Override public AttenuationType getAttenuationType() { return AttenuationType.NONE; }
    }
}
