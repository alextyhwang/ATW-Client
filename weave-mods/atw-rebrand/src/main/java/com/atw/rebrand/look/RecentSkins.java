package com.atw.rebrand.look;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The last few skins worn, as PNG files whose names carry the skin and the arms. The newest file is the newest skin. */
final class RecentSkins {
    static final int MOST = 24;
    private static final Pattern NAME = Pattern.compile("([0-9a-f]{24})-(classic|slim)\\.png");
    private final Path folder;
    /** By file name, which says what is in it. */
    private final Map<String, SkinImage> known = new HashMap<>();

    RecentSkins(Path folder) { this.folder = folder; }

    List<SkinImage> all() {
        List<SkinImage> skins = new ArrayList<>();
        Set<String> there = new HashSet<>();
        for (Path file : files()) {
            SkinImage skin = read(file);
            if (skin != null && there.add(skin.id)) skins.add(skin);
        }
        return skins.size() > MOST ? List.copyOf(skins.subList(0, MOST)) : List.copyOf(skins);
    }

    /** Null for a damaged file, which stays for its owner to look at. */
    private SkinImage read(Path file) {
        Matcher name = NAME.matcher(file.getFileName().toString());
        if (!name.matches()) return null;
        SkinImage skin = known.get(name.group());
        if (skin == null) try {
            if (Files.size(file) > SkinImage.MOST_BYTES) return null;
            byte[] bytes = Files.readAllBytes(file);
            skin = SkinImage.read(bytes);
            // Until 1.0 the name came from the file and not from the picture.
            if (!skin.id.equals(name.group(1)) && !SkinImage.hash(bytes).equals(name.group(1))) return null;
            known.put(name.group(), skin = skin.withArms(name.group(2).equals("slim")));
        } catch (IOException damaged) { return null; }
        return skin;
    }

    void remove(SkinImage skin) {
        for (Path file : files()) {
            SkinImage here = read(file);
            if (here != null && here.id.equals(skin.id)) try { Files.deleteIfExists(file); } catch (IOException inUse) { /* The list leaves it out all the same. */ }
        }
    }

    /** Puts the skin first. False when it could not be kept. */
    boolean remember(SkinImage skin) {
        if (skin.png == null) return true;
        Path temporary = null;
        try {
            Files.createDirectories(folder);
            List<Path> before = files();
            // Later than every other file, even when the clock is coarse.
            long newest = System.currentTimeMillis();
            if (!before.isEmpty()) newest = Math.max(newest, Files.getLastModifiedTime(before.get(0)).toMillis() + 10);
            Path file = folder.resolve(skin.id + (skin.slim ? "-slim.png" : "-classic.png"));
            temporary = Files.createTempFile(folder, "skin", ".tmp");
            Files.write(temporary, skin.png);
            Files.setLastModifiedTime(temporary, FileTime.fromMillis(newest));
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(folder.resolve(skin.id + (skin.slim ? "-classic.png" : "-slim.png")));
            List<Path> now = files();
            for (int i = MOST; i < now.size(); i++) Files.deleteIfExists(now.get(i));
            return true;
        } catch (IOException failed) {
            if (temporary != null) try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
            return false;
        }
    }

    /** Only files this class names, newest first. */
    private List<Path> files() {
        List<Path> found = new ArrayList<>();
        try (DirectoryStream<Path> all = Files.newDirectoryStream(folder, "*.png")) {
            for (Path file : all) if (NAME.matcher(file.getFileName().toString()).matches()) found.add(file);
        } catch (IOException | DirectoryIteratorException none) { }
        found.sort(Comparator.comparingLong((Path file) -> file.toFile().lastModified()).reversed());
        return found;
    }
}
