package com.atw.rebrand.skin;

import com.atw.modern.menu.AtwScreen;
import net.minecraft.client.gui.screens.Screen;

/** Picks the accent shared with the launcher. */
final class AccentScreen extends AtwScreen {
    private boolean failed;

    AccentScreen(Screen parent) { super("Accent color", parent); }

    @Override protected boolean press(int button) { return Press.at(button); }

    @Override protected void paint() {
        Paint.open();
        try {
            float s = Paint.s;
            Backdrop.window();
            Page.begin(this);
            Paint.begin();
            Paint.softShadow(Paint.x(415), Paint.y(222 + 22), 610 * s, 366 * s, 70 * s, 0x6606071E);
            Paint.rect(Paint.x(415), Paint.y(222 + 366), 610 * s, 8 * s, 0xFF151519);
            Paint.rect(Paint.x(415), Paint.y(222), 610 * s, 366 * s, 0xFF252526);
            Paint.end();
            Type.draw(failed ? "Couldn't save the color" : "Pick your color", Type.size(24 * s), Paint.x(445), Paint.y(264), Surface.TEXT, 3 * s, Surface.DROP);
            for (Theme.Accent accent : Theme.all()) {
                int i = accent.ordinal();
                float x = 445 + i % 4 * 140, y = 314 + i / 4 * 86;
                boolean over = Page.area(x, y, 130, 62, button -> { Sounds.play("click"); failed = !Theme.choose(accent); });
                if (accent == Theme.accent()) {
                    Paint.begin();
                    Paint.outline(Paint.x(x) - 6 * s, Paint.y(y) - 6 * s, 142 * s, 79 * s, Math.max(1, Math.round(3 * s)), Surface.TEXT);
                    Paint.end();
                }
                float move = Surface.raised(Paint.x(x), Paint.y(y), 130 * s, 62 * s, Surface.Size.NORMAL, accent, Surface.hover(accent, over), Surface.pressed(over), true);
                Surface.label(accent.label(), Paint.x(x), Paint.y(y) + move, 130 * s, 62 * s, 24, 1, true);
            }
            Page.button("Done", 445, 502, 550, 56, Surface.Size.NORMAL, 24, false, "accent.done", button -> { Sounds.play("click"); close(); });
        } finally { Paint.close(); }
    }
}
