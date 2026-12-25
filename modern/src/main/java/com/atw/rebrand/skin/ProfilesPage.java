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
        SCROLL.measure((all.size() + (room ? 1 : 0)) * 88 - 12, Room.end - Room.top);
        if (naming != null && !NAME.focused()) done();
        Page.clip(Room.left, Room.top, Room.width, Room.end - Room.top);
        float y = Room.top - SCROLL.at();
        for (Profile each : all) {
            row(each, y);
            y += 88;
        }
        if (room) {
            boolean over = Page.area(Room.left, y, Room.width, 76, then(LunarProfiles::add));
            Page.rect(Room.left, y, Room.width, 76, over ? 0xFF303032 : 0xFF2A2A2C);
            Paint.begin();
            Icon.PLUS.draw(Paint.x(Room.left + 26), Paint.y(y + 26), Icon.BOX * Paint.s, over ? Surface.LIT : Surface.QUIET, true);
            Paint.end();
            Page.text("New profile from these settings", Room.left + 76, Page.top(y + 38, Type.ROW), Type.ROW, over ? Surface.LIT : Surface.QUIET);
        }
        Page.unclip();
        SCROLL.bar( Room.top, Room.end - Room.top);
    }

    private static void use(Profile profile) {
        Profile before = LunarProfiles.all().stream().filter(Profile::active).findFirst().orElse(null);
        LunarProfiles.use(profile);
        ProfileKeys.switched(LunarProfiles.folder(before), LunarProfiles.folder(profile));
    }

    private static void row(Profile profile, float y) {
        if (y > Room.end || y + 76 < Room.top) return;
        Page.rect(Room.left, y, Room.width, 76, 0xFF343435);
        float left = Room.left + 30, width = profile.active() ? 84 : 76, x = Columns.right() - width;
        if (profile.name().equals(naming)) NAME.draw(left, Page.top(y + 38, Type.ROW), Room.width - 290, Type.ROW, false);
        else {
            Page.area(left, y, Room.width - 290, 76, then(() -> {
                naming = profile.name();
                NAME.set(profile.shown());
                NAME.focus(true);
            }));
            Page.name(Page.fit(profile.shown(), Type.ROW, Room.width - 290), left, Page.top(y + 38, Type.ROW), Type.ROW, Surface.TEXT);
        }
        Page.small(profile.active() ? "Active" : "Apply", x, y + 14, width, profile.active(), profile.name(), then(() -> { if (!profile.active()) use(profile); }));
        if (!LunarProfiles.removable(profile)) return;
        boolean sure = profile.name().equals(leaving) && System.nanoTime() - asked < SURE;
        Page.small(sure ? "Sure?" : "Delete", x - 106, y + 14, 94, false, profile.name() + " delete", then(() -> {
            if (sure) LunarProfiles.remove(profile);
            leaving = sure ? null : profile.name();
            asked = System.nanoTime();
        }));
    }
}
