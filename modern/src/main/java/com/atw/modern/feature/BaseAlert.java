package com.atw.modern.feature;

import com.atw.modern.Config;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.phys.Vec3;

/** Bed Wars: warns when an enemy near your base keeps walking towards it. Same limits as on 1.8.9. */
public final class BaseAlert {
    static final double OUTER = 55, INNER = 24;
    private static final double LOOK = 0.86;
    private static final long CONFIRM = 1250, COOLDOWN = 30000, SHOWN = 2500;
    private static final Map<UUID, double[]> tracks = new HashMap<>();
    private static final Map<UUID, Long> alerted = new HashMap<>();
    static Vec3 base;
    private static Object world;
    private static int wait, active;
    private static String text = "";
    private static int color;
    private static long until;

    private BaseAlert() {}

    public static void reset() {
        tracks.clear();
        alerted.clear();
        base = null;
        active = 0;
        until = 0;
    }

    static boolean hypixel() {
        String ip = Mc.server().toLowerCase(Locale.ROOT);
        return ip.contains("hypixel.net") || ip.contains("hypixel.io");
    }

    /** 0 no game, 1 bed alive or unknown, 2 bed gone. */
    static int state(List<String> lines) {
        boolean bedwars = false, teams = false, gone = false;
        for (String raw : lines) {
            String line = raw.toUpperCase(Locale.ROOT);
            bedwars |= line.contains("BED WARS") || line.contains("BEDWARS");
            if (!Names.teamLine(line)) continue;
            teams = true;
            boolean mine = line.endsWith(" YOU") || line.contains(" YOU ");
            if (mine && (line.matches(".*[\u2718\u2716\u2717\u2715].*") || line.substring(line.indexOf(':') + 1).trim().startsWith("X"))) gone = true;
        }
        return !bedwars || !teams ? 0 : gone ? 2 : 1;
    }

    public static void tick() {
        if (world != Mc.mc().level) {
            reset();
            world = Mc.mc().level;
        }
        if (!Config.get().baseAlert || ++wait % 5 != 0 || !hypixel()) return;
        int now = state(Mc.sidebar());
        if (now != 1) {
            reset();
            return;
        }
        // The spawn point is the base; a short pause lets the server finish moving the player.
        if (base == null) {
            if (++active > 4) base = Mc.at(Mc.mc().player, 1);
            return;
        }
        check(System.currentTimeMillis());
    }

    static void check(long now) {
        int mine = Names.team(Mc.teamColor(Mc.mc().player));
        for (AbstractClientPlayer p : Mc.others()) {
            UUID id = p.getUUID();
            int team = Names.team(Mc.teamColor(p));
            double dx = base.x - p.getX(), dz = base.z - p.getZ(), away = Math.sqrt(dx * dx + dz * dz), yaw = Math.toRadians(Mc.bodyYaw(p));
            boolean towards = away > 0.01 && (-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / away >= LOOK;
            if (!p.isAlive() || !Outline.real(p) || mine != 0 && mine == team || away > OUTER || !towards) {
                tracks.remove(id);
                continue;
            }
            double[] track = tracks.computeIfAbsent(id, k -> new double[] {now, away});
            if (now - track[0] < CONFIRM || track[1] - away < 1 || now - alerted.getOrDefault(id, 0L) < COOLDOWN) continue;
            alerted.put(id, now);
            show(Names.teamName(team).toUpperCase(Locale.ROOT) + " INCOMING", Names.teamRgb(team));
        }
    }

    static void show(String words, int rgb) {
        text = words;
        color = rgb;
        until = System.currentTimeMillis() + SHOWN;
    }

    public static void draw(Canvas canvas) {
        if (System.currentTimeMillis() > until) return;
        canvas.push();
        canvas.translate(Canvas.width() / 2.0, Canvas.height() * 0.62);
        canvas.scale(2, 2);
        canvas.centered(text, 0, 0, 0xFF000000 | color, true);
        canvas.pop();
    }
}
