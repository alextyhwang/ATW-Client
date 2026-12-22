package com.atw.modern.game;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Options;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;

/** The packs the game uses. File names without Minecraft's "file/", the last one on top. */
public final class PackList {
    private static final String FILE = "file/";

    private PackList() {}

    public static File folder() {
        return Mc.mc().gameDirectory;
    }

    public static List<String> chosen() {
        List<String> out = new ArrayList<>();
        for (String id : Mc.mc().getResourcePackRepository().getSelectedIds()) if (id.startsWith(FILE)) out.add(id.substring(FILE.length()));
        return out;
    }

    public static void use(List<String> files) {
        PackRepository all = Mc.mc().getResourcePackRepository();
        List<String> ids = new ArrayList<>();
        for (String id : all.getSelectedIds()) if (!id.startsWith(FILE)) ids.add(id);
        for (String file : files) ids.add(FILE + file);
        all.reload();
        all.setSelected(ids);
        Options options = Mc.mc().options;
        options.resourcePacks.clear();
        options.incompatibleResourcePacks.clear();
        for (Pack pack : all.getSelectedPacks()) {
            if (pack.isFixedPosition()) continue;
            options.resourcePacks.add(pack.getId());
            if (!pack.getCompatibility().isCompatible()) options.incompatibleResourcePacks.add(pack.getId());
        }
        options.save();
        Mc.mc().reloadResourcePacks();
    }
}
