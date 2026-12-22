package com.atw.modern.old;

import com.atw.modern.game.PackList;

public final class GuiScreenResourcePacks extends GuiScreen {
    public GuiScreenResourcePacks(GuiScreen parent) {
        super(PackList::openGameScreen);
    }
}
