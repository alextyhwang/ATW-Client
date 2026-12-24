package com.atw.modern.game;

import com.mojang.blaze3d.platform.Monitor;
import com.mojang.blaze3d.platform.VideoMode;
import com.mojang.blaze3d.platform.Window;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GpuWarnlistManager;
import net.minecraft.client.resources.language.I18n;

/** What Minecraft's Video Settings and Language pages do besides changing an option: when they open, when they close, and the warning for weak graphics cards. */
public final class VideoPage {
    /** What was set when the player came, or null while nobody looks at the settings. */
    private static List<Object> before;
    private static boolean resolution;

    private VideoPage() {}

    /** The pictures of the world are loaded anew when one of these has changed. */
    private static List<Object> pictures() {
        var o = GameOptions.options();
        List<Object> now = new ArrayList<>();
        //#if MC >= 11900
        now.add(o.mipmapLevels().get());
        //#else
        now.add(o.mipmapLevels);
        //#endif
        //#if MC >= 12111
        now.add(o.maxAnisotropyBit().get());
        now.add(o.textureFiltering().get());
        //#endif
        return now;
    }

    /** Every frame the settings are open. */
    public static void visit() {
        if (before != null) return;
        before = pictures();
        GpuWarnlistManager cards = Mc.mc().getGpuWarnlistManager();
        cards.resetWarnings();
        //#if MC >= 12111
        if (GameOptions.options().improvedTransparency().get()) cards.dismissWarning();
        //#endif
    }

    /** The settings are left. Whatever takes a moment to load waited for this. */
    public static void leave() {
        if (before == null) return;
        List<Object> old = before;
        before = null;
        GameOptions.options().save();
        if (resolution) Mc.mc().getWindow().changeFullscreenVideoMode();
        resolution = false;
        boolean language = Languages.apply();
        if (pictures().equals(old)) return;
        Mc.mc().updateMaxMipLevel((Integer) pictures().get(0));
        // A new language loads everything anyway.
        if (!language) Mc.mc().delayTextureReload();
    }

    // ---- The size of the screen in full screen

    /** Minecraft's words if this version has them. */
    private static String words(String key, String otherwise) {
        String words = I18n.get(key);
        return words.equals(key) ? otherwise : words;
    }

    /** From the smallest the screen can do to the largest; the first place is what the desktop has. */
    static Setting resolution() {
        Window window = Mc.mc().getWindow();
        String name = I18n.get("options.fullscreen.resolution");
        String tip = words("options.fullscreen.exclusive.mode.tooltip", "Counts in full screen, once you leave the settings.");
        return new Setting(Setting.Kind.SLIDER, "options.fullscreen.resolution", name) {
            private Monitor screen() { return window.findBestMonitor(); }

            private int count() {
                //#if MC >= 260200
                return screen() == null ? 0 : screen().modeCount();
                //#else
                return screen() == null ? 0 : screen().getModeCount();
                //#endif
            }

            private VideoMode mode(int index) {
                //#if MC >= 260200
                return screen().mode(index);
                //#else
                return screen().getMode(index);
                //#endif
            }

            /** -1 is the size the desktop has. */
            private int now() {
                Optional<VideoMode> chosen = window.getPreferredFullscreenVideoMode();
                if (screen() == null || !chosen.isPresent()) return -1;
                //#if MC >= 260200
                return screen().indexOfMode(chosen.get());
                //#else
                return screen().getVideoModeIndex(chosen.get());
                //#endif
            }

            /** The desktop's own resolution stays except where Minecraft takes the screen for itself. */
            @Override public boolean usable() {
                //#if MC >= 260300
                if (!GameOptions.options().exclusiveFullscreen().get()) return false;
                //#endif
                return count() > 0 && Mc.fullScreenWanted();
            }

            @Override public String text() { return usable() ? tip : why(); }

            @Override public String value() {
                int now = now();
                if (now < 0) return "Same as desktop";
                VideoMode mode = mode(now);
                return mode.getWidth() + " x " + mode.getHeight() + ", " + Math.round(mode.getRefreshRate()) + " Hz";
            }

            @Override public double share() { return count() == 0 ? 0 : (now() + 1.0) / count(); }

            @Override public void slide(double share, boolean done) {
                int index = (int) Math.round(share * count()) - 1;
                if (index == now()) return;
                window.setPreferredFullscreenVideoMode(index < 0 ? Optional.empty() : Optional.of(mode(index)));
                resolution = true;
            }

            @Override public boolean plain() { return now() < 0; }

            @Override public void reset() { slide(0, true); }
        };
    }

    private static String why() {
        //#if MC >= 260300
        return "Only in exclusive fullscreen.";
        //#else
        return "Only in fullscreen.";
        //#endif
    }

    // ---- The warning

    /** Minecraft asks before a graphics card that is known to fail draws its best graphics. */
    static void warn() {
        GpuWarnlistManager cards = Mc.mc().getGpuWarnlistManager();
        if (!cards.isShowingWarning()) return;
        Screen back = Mc.screen();
        String what = words("options.improvedTransparency", I18n.get("options.graphics.fabulous"));
        StringBuilder words = new StringBuilder(I18n.get("options.graphics.warning.message", what, what));
        String[][] parts = {{"renderer", cards.getRendererWarnings()}, {"vendor", cards.getVendorWarnings()}, {"version", cards.getVersionWarnings()}};
        for (String[] part : parts) if (part[1] != null) words.append("\n").append(I18n.get("options.graphics.warning." + part[0], part[1]));
        Mc.open(new ConfirmScreen(yes -> {
            var o = GameOptions.options();
            //#if MC >= 12111
            cards.dismissWarning();
            if (yes) Mc.rebuildWorld();
            else o.improvedTransparency().set(false);
            //#else
            if (yes) {
                cards.dismissWarning();
                //#if MC >= 11900
                o.graphicsMode().set(net.minecraft.client.GraphicsStatus.FABULOUS);
                //#else
                o.graphicsMode = net.minecraft.client.GraphicsStatus.FABULOUS;
                //#endif
                Mc.rebuildWorld();
            } else cards.dismissWarningAndSkipFabulous();
            //#endif
            o.save();
            Mc.open(back);
        }, Mc.words(I18n.get("options.graphics.warning.title")), Mc.words(words.toString()), Mc.words(I18n.get("options.graphics.warning.accept")), Mc.words(I18n.get("options.graphics.warning.cancel"))));
    }
}
