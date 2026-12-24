package com.atw.modern.link;

import com.atw.modern.Atw;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Lunar's profiles: a name and a folder with the settings of every mod. com.atw.start.Patch leaves Lunar's own list where this finds it. */
public final class LunarProfiles {
    public static final int MOST = 8;

    /** name is the folder and never changes, shown is what the player calls it. */
    public record Profile(Object own, String name, String shown, boolean active) {}

    private LunarProfiles() {}

    /** Where the settings of the one in use are, or null. */
    public static Path folder(Profile profile) { return profile == null || !(call(profile.own, "getFile") instanceof File folder) ? null : folder.toPath(); }

    private static Object list() { return System.getProperties().get("atw.profiles"); }

    public static boolean there() { return list() != null; }

    public static List<Profile> all() {
        List<Profile> all = new ArrayList<>();
        if (there()) for (Object one : (List<?>) call(list(), "atw$list")) all.add(new Profile(one, (String) call(one, "getName"), (String) call(one, "getDisplayName"), (Boolean) call(one, "isActive")));
        // Lunar keeps them in no order that means anything.
        all.sort(java.util.Comparator.comparing(each -> !each.name.equalsIgnoreCase("default")));
        return all;
    }

    public static void use(Profile profile) {
        call(list(), "atw$use", profile.own);
        save();
        LunarMods.forget();
    }

    public static void rename(Profile profile, String shown) {
        call(profile.own, "setDisplayName", shown);
        save();
    }

    /** The one in use and Lunar's first one stay. */
    public static boolean removable(Profile profile) { return !profile.active && !profile.name.equalsIgnoreCase("default"); }

    public static void remove(Profile profile) {
        if (!removable(profile)) return;
        call(list(), "atw$drop", profile.own);
        save();
    }

    /** A new one with the settings of the one in use, which then goes on from there. */
    public static void add() {
        List<Profile> all = all();
        Profile now = all.stream().filter(Profile::active).findFirst().orElse(null);
        if (now == null || all.size() >= MOST) return;
        save();
        try {
            int number = all.size() + 1;
            while (taken(all, "Profile " + number)) number++;
            Object made = now.own.getClass().getConstructor(String.class, boolean.class, boolean.class).newInstance("Profile " + number, false, false);
            File from = (File) call(now.own, "getFile"), to = (File) call(made, "getFile");
            if (to == null) throw new IOException("a profile without a folder");
            copy(from.toPath(), to.toPath());
            call(list(), "atw$add", made);
            save();
        } catch (ReflectiveOperationException | IOException failed) {
            Atw.log("No new profile: " + failed);
        }
    }

    private static boolean taken(List<Profile> all, String name) { return all.stream().anyMatch(each -> each.name.equalsIgnoreCase(name) || each.shown.equalsIgnoreCase(name)); }

    private static void copy(Path from, Path to) throws IOException {
        if (!Files.isDirectory(from)) return;
        try (Stream<Path> all = Files.walk(from)) {
            for (Path each : (Iterable<Path>) all::iterator) {
                Path target = to.resolve(from.relativize(each).toString());
                if (Files.isDirectory(each)) Files.createDirectories(target);
                else if (!Files.exists(target)) Files.copy(each, target);
            }
        }
    }

    private static void save() { call(list(), "atw$save"); }

    private static Object call(Object target, String name, Object... given) {
        try {
            for (Method method : target.getClass().getMethods()) if (method.getName().equals(name) && method.getParameterCount() == given.length) {
                method.setAccessible(true);
                return method.invoke(target, given);
            }
            throw new IllegalStateException("No method " + name);
        } catch (ReflectiveOperationException failed) {
            throw new IllegalStateException(name, failed);
        }
    }
}
