package com.atw.modern.feature;

import com.atw.modern.game.Mc;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Particles that tell something in a fight always show, at every particle setting and distance: crits, sharpness, and the potion swirls of other players,
 * which give away an invisible one. Only what the server tells is drawn. The same as Sparks of Low Ping Feel on 1.8.9.
 */
public final class Sparks {
    private static boolean always;

    private Sparks() {}

    /** Around one tick of a burst. */
    public static void burst(ParticleOptions kind) { always = kind.getType() == ParticleTypes.CRIT || kind.getType() == ParticleTypes.ENCHANTED_HIT; }
    public static void burstDone() { always = false; }

    /** Around LivingEntity.tickEffects. A world of one's own runs it on a second thread too, so only players that are drawn here count. */
    public static void swirls(LivingEntity who) { if (other(who)) always = true; }
    public static void swirlsDone(LivingEntity who) { if (other(who)) always = false; }
    private static boolean other(LivingEntity who) { return who instanceof net.minecraft.client.player.RemotePlayer && who != Mc.mc().player; }

    /** The game's "past the limit", which passes by the distance and the setting. */
    public static boolean past(boolean own) { return own || always; }
}
