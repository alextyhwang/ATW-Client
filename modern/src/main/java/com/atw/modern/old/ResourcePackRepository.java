package com.atw.modern.old;

import com.atw.modern.game.PackList;
import java.io.File;
import java.util.ArrayList;
import java.util.List;

public final class ResourcePackRepository {
    public static final class Entry {
        private final String name;

        Entry(String name) {
            this.name = name;
        }

        public String getResourcePackName() {
            return name;
        }
    }

    public File getDirResourcepacks() {
        return new File(PackList.folder(), "resourcepacks");
    }

    public void updateRepositoryEntriesAll() {}

    public List<Entry> getRepositoryEntriesAll() {
        List<Entry> out = new ArrayList<>();
        String[] files = getDirResourcepacks().list();
        if (files != null) for (String file : files) out.add(new Entry(file));
        return out;
    }

    public void setRepositories(List<Entry> chosen) {}
}
