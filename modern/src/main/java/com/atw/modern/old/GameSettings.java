package com.atw.modern.old;

import com.atw.modern.game.PackList;
import java.util.ArrayList;
import java.util.List;

public final class GameSettings {
    /** The packs in use, by file name, the last one on top. */
    public List<String> resourcePacks = PackList.chosen(), incompatibleResourcePacks = new ArrayList<>();

    /** The game writes its options itself while it loads the packs. */
    public void saveOptions() {}
}
