package com.atw.rebrand.skin;

import com.atw.modern.link.LunarProfiles;
import com.atw.modern.link.LunarProfiles.Profile;
import java.util.List;

/** Lunar's profiles in the list of 1.8.9's page: use, rename, delete, and a new one from the settings of now. */
final class ProfilesPage {
    private static final Scroll SCROLL = new Scroll();
    private static final TextBox NAME = new TextBox();
    private static final long SURE = 3_000_000_000L;
    /** The profile whose name is being written, and the one that is deleted with a second click. */
    private static String naming, leaving;
    private static long asked;

    private ProfilesPage() {}

    static void reset() {
        SCROLL.reset();
        naming = leaving = null;
        NAME.focus(false);
    }

    static void wheel(int amount) { SCROLL.wheel(amount); }

    /** True when a name was being written. */
    static boolean typed() {
        if (naming == null) return false;
        NAME.key(com.atw.modern.old.Keyboard.letter, com.atw.modern.old.Keyboard.key);
        if (!NAME.focused()) done();
        return true;
    }

    private static void done() {
        String wanted = NAME.text().trim();
        for (Profile each : LunarProfiles.all()) if (each.name().equals(naming) && !wanted.isEmpty() && !wanted.equals(each.shown())) LunarProfiles.rename(each, wanted);
        naming = null;
        NAME.focus(false);
    }

    private static Page.Action then(Runnable work) {
        return button -> {
            Sounds.play("click");
            if (naming != null) done();
            work.run();
        };
    }

    static void draw() {
        List<Profile> all = LunarProfiles.all();
        boolean room = LunarProfiles.there() && all.size() < LunarProfiles.MOST;
        SCROLL.measure((all.size() + (room ? 1 : 0)) * 89 - 12, ModsWindow.END - ModsWindow.TOP);
        if (naming != null && !NAME.focused()) done();
        Page.clip(ModsWindow.LEFT, ModsWindow.TOP, ModsWindow.WIDTH, ModsWindow.END - ModsWindow.TOP);
        float y = ModsWindow.TOP - SCROLL.at();
        for (Profile each : all) {
            row(each, y);
            y += 89;
        }
        if (room) {
            boolean over = Page.area(ModsWindow.LEFT, y, ModsWindow.WIDTH, 77, then(LunarProfiles::add));
            Page.rect(ModsWindow.LEFT, y, ModsWindow.WIDTH, 77, over ? 0xFF303032 : 0xFF2A2A2C);
            Paint.begin();
            Icon.PLUS.draw(Paint.x(223), Paint.y(y + 29.5f), 18 * Paint.s, over ? Surface.LIT : Surface.QUIET, true);
            Paint.end();
            Page.text("New profile from these settings", 269, Page.top(y + 38.5f, 22), 22, over ? Surface.LIT : Surface.QUIET);
        }
        Page.unclip();
        SCROLL.bar(1256, ModsWindow.TOP, ModsWindow.END - ModsWindow.TOP);
    }

    private static void use(Profile profile) {
        Profile before = LunarProfiles.all().stream().filter(Profile::active).findFirst().orElse(null);
        LunarProfiles.use(profile);
        ProfileKeys.switched(LunarProfiles.folder(before), LunarProfiles.folder(profile));
    }

    private static void row(Profile profile, float y) {
        if (y > ModsWindow.END || y + 77 < ModsWindow.TOP) return;
        Page.rect(ModsWindow.LEFT, y, ModsWindow.WIDTH, 77, 0xFF343435);
        float left = 223, width = profile.active() ? 82.2f : 73.9f, x = 1227 - width;
        if (profile.name().equals(naming)) NAME.draw(left, Page.top(y + 38.5f, 22), 560, 22, false);
        else {
            Page.area(left, y, 560, 77, then(() -> {
                naming = profile.name();
                NAME.set(profile.shown());
                NAME.focus(true);
            }));
            Page.text(Page.fit(profile.shown(), 22, 560), left, Page.top(y + 38.5f, 22), 22, Surface.TEXT);
        }
        Page.small(profile.active() ? "Active" : "Apply", x, y + 17, width, profile.active(), profile.name(), then(() -> { if (!profile.active()) use(profile); }));
        if (!LunarProfiles.removable(profile)) return;
        boolean sure = profile.name().equals(leaving) && System.nanoTime() - asked < SURE;
        Page.small(sure ? "Sure?" : "Delete", x - 106, y + 17, 94, false, profile.name() + " delete", then(() -> {
            if (sure) LunarProfiles.remove(profile);
            leaving = sure ? null : profile.name();
            asked = System.nanoTime();
        }));
    }
}
