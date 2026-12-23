package com.atw.modern.feature;

import com.atw.modern.Config;
import com.atw.modern.Part;
import com.atw.modern.game.Mc;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/** Players seen through walls, through Minecraft's own glowing outline, so it works with any renderer. */
public final class Outline {
    private static final int INVISIBLE = 0x4DF2FF, FALLBACK = 0xFFFFFF;

    private Outline() {}

    /** A player with a place in the tab list. Server-made figures have none. */
    public static boolean real(AbstractClientPlayer p) {
        return Selftest.real(p) || Mc.info(p) != null && !p.isSpectator() && !Names.npc(Mc.name(p));
    }

    public static boolean glows(Object entity) {
        if (!(entity instanceof AbstractClientPlayer) || Part.OUTLINES.broken()) return false;
        return Part.OUTLINES.ask(() -> shines((AbstractClientPlayer) entity));
    }

    private static boolean shines(AbstractClientPlayer p) {
        Config c = Config.get();
        return p != Mc.mc().player && p.isAlive() && (p.isInvisible() ? c.invis : c.chams) && real(p);
    }

    /** The entity the renderer is deciding on. It asks about the entity first and about the place next. */
    private static Entity asked;

    public static void asked(Entity entity) {
        asked = entity;
    }

    public static boolean askedAt(BlockPos at) {
        return asked != null && asked.blockPosition().equals(at) && glows(asked);
    }

    public static int color(Object entity) {
        int[] color = {FALLBACK};
        Part.OUTLINES.run(() -> color[0] = pick((AbstractClientPlayer) entity));
        return color[0];
    }

    private static int pick(AbstractClientPlayer p) {
        if (p.isInvisible()) return INVISIBLE;
        int team = Mc.teamColor(p);
        return team < 0 ? FALLBACK : bright(team);
    }

    static int bright(int rgb) {
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        return r + (255 - r) / 5 << 16 | g + (255 - g) / 5 << 8 | b + (255 - b) / 5;
    }
}
