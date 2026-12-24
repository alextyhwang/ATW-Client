package com.atw.modern.feature;

import com.atw.modern.Atw;
import com.atw.modern.Config;
import com.atw.modern.game.Mc;
import java.util.Locale;

/** The mods' chat commands. They are answered here and never sent to a server. */
public final class Commands {
    private Commands() {}

    private static String on(boolean on) {
        return on ? "\u00a7aon" : "\u00a7coff";
    }

    public static boolean run(String line) {
        String[] w = (line.startsWith("/") ? line.substring(1) : line).trim().split("\\s+");
        String first = w[0].toLowerCase(Locale.ROOT), what = w.length > 1 ? w[1].toLowerCase(Locale.ROOT) : "";
        Config c = Config.get();
        switch (first) {
            case "safewalk":
                if (what.equals("on") != c.safeWalk && !what.equals("status") && (!what.equals("off") || c.safeWalk)) SafeWalk.toggle();
                else Mc.say("\u00a7bSafe Walk " + on(c.safeWalk));
                return true;
            case "levelhead":
                if (what.equals("apikey") && w.length > 2) Atw.tags.key(w[2]);
                else if (what.equals("on") || what.equals("off")) Atw.tags.enabled(what.equals("on"));
                else if (what.equals("clear")) Atw.tags.clear();
                else Mc.say("\u00a7bLevel Head " + on(Atw.tags.enabled()) + " \u00a77" + Atw.tags.status());
                return true;
            case "toggleminimap": what = "minimap"; break;
            case "togglechams": what = "chams"; break;
            case "togglebigmap": what = "bigmap"; break;
            case "toggleoptimalzone": what = "optimalzone"; break;
            case "toggleinvisoverlay": what = "invis"; break;
            case "atwoverlay": break;
            default: return false;
        }
        switch (what) {
            case "minimap": Atw.minimap.turn(!Minimap.on()); Mc.say("\u00a7bMinimap " + on(Minimap.on())); break;
            case "chams": Mc.say("\u00a7bOutlines " + on(c.chams = !c.chams)); break;
            case "invis": Mc.say("\u00a7bInvisible players " + on(c.invis = !c.invis)); break;
            case "projectiles": Mc.say("\u00a7bProjectile paths " + on(c.projectiles = !c.projectiles)); break;
            case "optimalzone": Mc.say("\u00a7bOptimal zone " + on(c.optimalZone = !c.optimalZone)); break;
            case "mapstyle": {
                String style = w.length > 2 ? w[2].toLowerCase(Locale.ROOT) : "";
                c.map3d = style.equals("diorama") || style.equals("3d") || !style.equals("classic") && !style.equals("flat") && !c.map3d;
                Mc.say("\u00a7bMap style \u00a7f" + (c.map3d ? "3D" : "Flat"));
                break;
            }
            case "bigmap": Atw.minimap.big = !Atw.minimap.big; break;
            default:
                Mc.say("\u00a7bATW Overlay\u00a77: minimap " + on(Minimap.on()) + "\u00a77, outlines " + on(c.chams) + "\u00a77, projectiles " + on(c.projectiles)
                        + "\u00a77, optimal zone " + on(c.optimalZone));
        }
        c.save();
        return true;
    }
}
