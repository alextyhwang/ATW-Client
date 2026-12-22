package com.atw.modern.menu;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;

public final class MainMenu extends AtwScreen {
    public MainMenu() {
        super("ATW Client", null);
    }

    static Screen options(Screen parent) {
        //#if MC >= 260100 && MC < 260300
        return new net.minecraft.client.gui.screens.options.OptionsScreen(parent, Mc.mc().options, false);
        //#elif MC >= 12100
        return new net.minecraft.client.gui.screens.options.OptionsScreen(parent, Mc.mc().options);
        //#else
        return new net.minecraft.client.gui.screens.OptionsScreen(parent, Mc.mc().options);
        //#endif
    }

    static String version() {
        //#if MC >= 12106
        return SharedConstants.getCurrentVersion().name();
        //#else
        return SharedConstants.getCurrentVersion().getName();
        //#endif
    }

    @Override
    protected boolean escapes() {
        return false;
    }

    @Override
    protected void page(Canvas c) {
        // The stack is drawn at 90% of the design page, as on 1.8.9.
        Look.title(c, 720, 220, 427);
        button(c, "Multiplayer", 507, 316, 427, 50, 22, true, () -> Mc.open(new JoinMultiplayerScreen(this)));
        button(c, "Singleplayer", 507, 382, 427, 50, 22, false, () -> Mc.open(new SelectWorldScreen(this)));
        button(c, "ATW Options", 507, 447, 427, 50, 22, false, () -> Mc.open(new ModsPage(this)));
        button(c, "Minecraft Options", 507, 513, 427, 50, 22, false, () -> Mc.open(options(this)));
        button(c, "Packs", 1180, 28, 110, 40, 16, false, () -> Mc.open(new PacksPage(this)));
        button(c, "Quit", 1304, 28, 104, 40, 16, false, () -> Mc.mc().stop());
        Look.text(c, "ATW Client " + version(), 32, 757, 16, Look.TEXT);
        Look.text(c, Mc.mc().getUser().getName(), 32, 40, 16, Look.TEXT);
    }
}
