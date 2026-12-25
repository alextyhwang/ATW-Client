package com.atw.feel;

import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.EnumParticleTypes;

/**
 * Particles that tell something in a fight always show: crits and sharpness, which are the first thing to be seen of a hit, and the potion swirls of
 * other players, which give away an invisible one. Minecraft drops all of them with Particles on Minimal, a third on Decreased and swirls further than 16
 * blocks away, also those that Lunar's Particle Changer adds. Only what the server tells is drawn, and every other particle keeps the settings.
 */
public final class Sparks {
    private static boolean always;

    private Sparks() {}

    /** Around EntityParticleEmitter.onUpdate, one tick of a burst. */
    public static void burst(EnumParticleTypes type) { always = (type == EnumParticleTypes.CRIT || type == EnumParticleTypes.CRIT_MAGIC) && Feel.on("sparks"); }
    public static void burstDone() { always = false; }

    /** Around EntityLivingBase.updatePotionEffects. A world of one's own runs it on a second thread too, but not with this kind of player. */
    public static void swirls(EntityLivingBase who) { if (who instanceof EntityOtherPlayerMP) always = Feel.on("sparks"); }
    public static void swirlsDone(EntityLivingBase who) { if (who instanceof EntityOtherPlayerMP) always = false; }

    /** RenderGlobal's "at any distance", which also passes by the particle setting. */
    public static boolean anywhere(boolean own) { return own || always; }
    /** OptiFine's switch for potions. */
    public static boolean potions(boolean chosen) { return chosen || always; }
}
