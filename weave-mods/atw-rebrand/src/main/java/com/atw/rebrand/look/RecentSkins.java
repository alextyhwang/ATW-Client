package com.atw.rebrand.look;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The last few skins worn, as PNG files whose names carry the arms. The newest file is the newest skin. */
final class RecentSkins {
    static final int MOST = 24;
    private static final Pattern NAME = Pattern.compile("([0-9a-f]{24})-(classic|slim)\\.png");
    private final Path folder;

    RecentSkins(Path folder) { this.folder = folder; }

    List<SkinImage> all() {
        List<SkinImage> skins = new ArrayList<>();
        for (Path file : files()) try {
            Matcher name = NAME.matcher(file.getFileName().toString());
            if (!name.matches() || Files.size(file) > SkinImage.MOST_BYTES) continue;
            SkinImage skin = SkinImage.read(Files.readAllBytes(file));
            if (skin.id.equals(name.group(1))) skins.add(skin.withArms(name.group(2).equals("slim")));
        } catch (IOException damaged) {
            // Left out of the list; the file stays for its owner to look at.
        }
        return skins.size() > MOST ? List.copyOf(skins.subList(0, MOST)) : List.copyOf(skins);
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
