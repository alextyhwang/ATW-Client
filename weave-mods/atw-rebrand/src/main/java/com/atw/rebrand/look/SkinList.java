package com.atw.rebrand.look;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The skins to pick from: those worn before, then the included ones, without what the player removed. The file
 * "removed" keeps that for both programs and across updates: an included skin by its name, because an update may bring
 * another picture for it, and every skin by its picture, because the one being worn would come back otherwise.
 */
final class SkinList {
    private static final String NAME = "name ";
    private final RecentSkins recents;
    private final IncludedSkins included;
    private final Path folder, file;
    private volatile long seen;

    SkinList(Path folder, IncludedSkins included) {
        this.folder = folder;
        this.included = included;
        recents = new RecentSkins(folder);
        file = folder.resolve("removed");
    }

    /** True when the other program removed something since the last look. */
    boolean changed() { return file.toFile().lastModified() != seen; }

    List<Look.Choice> all() {
        seen = file.toFile().lastModified();
        Set<String> removed = removed();
        List<Look.Choice> list = new ArrayList<>();
        for (SkinImage skin : recents.all()) if (!removed.contains(skin.key()) && included(skin) == null) list.add(new Look.Choice(null, skin));
        for (Look.Choice each : included.all()) if (!removed.contains(NAME + each.name())) list.add(each);
        return List.copyOf(list);
    }

    /** The account wears this skin. It joins the list unless it was removed from it. */
    void seen(SkinImage skin) {
        if (skin.png != null && included(skin) == null && !removed().contains(skin.key())) recents.remember(skin);
    }

    /** The player chose this skin, so it is in the list again whatever was removed before. False when it could not be kept. */
    boolean chosen(SkinImage skin) {
        if (skin.png == null) return true;
        Look.Choice ours = included(skin);
        Set<String> removed = removed();
        if (removed.remove(skin.key()) | (ours != null && removed.remove(NAME + ours.name()))) write(removed);
        return ours != null || recents.remember(skin);
    }

    void remove(Look.Choice choice) {
        Set<String> removed = removed();
        removed.add(choice.skin().key());
        if (choice.name() != null) removed.add(NAME + choice.name());
        write(removed);
        if (choice.name() == null) recents.remove(choice.skin());
    }

    private Look.Choice included(SkinImage skin) {
        for (Look.Choice each : included.all()) if (each.skin().same(skin)) return each;
        return null;
    }

    private Set<String> removed() {
        try { return new LinkedHashSet<>(Files.readAllLines(file)); }
        catch (IOException none) { return new LinkedHashSet<>(); }
    }

    private void write(Set<String> removed) {
        Path temporary = null;
        try {
            Files.createDirectories(folder);
            temporary = Files.createTempFile(folder, "removed", ".tmp");
            Files.write(temporary, removed);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException unwritable) {
            if (temporary != null) try { Files.deleteIfExists(temporary); } catch (IOException ignored) { }
        }
    }
}
