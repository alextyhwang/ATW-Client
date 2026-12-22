package com.atw.modern.feature;

import com.atw.modern.Config;
import com.atw.modern.game.Mc;
import net.minecraft.client.player.AbstractClientPlayer;

/** Players seen through walls, through Minecraft's own glowing outline, so it works with any renderer. */
public final class Outline {
    private static final int INVISIBLE = 0x4DF2FF, FALLBACK = 0xFFFFFF;

    private Outline() {}

    /** A player with a place in the tab list. Server-made figures have none. */
    public static boolean real(AbstractClientPlayer p) {
        return Selftest.real(p) || Mc.info(p) != null && !p.isSpectator() && !Names.npc(Mc.name(p));
    }

    public static boolean glows(Object entity) {
        if (!(entity instanceof AbstractClientPlayer) || entity == Mc.mc().player) return false;
        AbstractClientPlayer p = (AbstractClientPlayer) entity;
        Config c = Config.get();
        return p.isAlive() && (p.isInvisible() ? c.invis : c.chams) && real(p);
    }

    public static int color(Object entity) {
        AbstractClientPlayer p = (AbstractClientPlayer) entity;
        if (p.isInvisible()) return INVISIBLE;
        int team = Mc.teamColor(p);
        return team < 0 ? FALLBACK : bright(team);
    }

    static int bright(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return r + (255 - r) / 5 << 16 | g + (255 - g) / 5 << 8 | b + (255 - b) / 5;
    }
}
