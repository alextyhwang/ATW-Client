package com.atw.rebrand.skin;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

/** Picks the accent shared with the launcher. */
final class AccentScreen extends GuiScreen {
    private static final int DONE = 100;
    private final GuiScreen parent;
    private boolean failed;

    AccentScreen(GuiScreen parent) { this.parent = parent; }

    @Override public void initGui() {
        buttonList.clear();
        for (Theme.Accent accent : Theme.all()) buttonList.add(new Swatch(accent));
        buttonList.add(new GuiButton(DONE, 0, 0, "Done"));
    }

    @Override protected void actionPerformed(GuiButton button) {
        if (button instanceof Swatch) failed = !Theme.choose(((Swatch) button).accent);
        else mc.displayGuiScreen(parent);
    }

    @Override protected void keyTyped(char typed, int key) {
        if (key == 1) mc.displayGuiScreen(parent);
    }

    @Override public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        float unit = Paint.open(), s = Paint.s;
        Backdrop.window();
        Paint.begin();
        Paint.softShadow(Paint.x(415), Paint.y(222 + 22), 610 * s, 366 * s, 70 * s, 0x6606071E);
        Paint.rect(Paint.x(415), Paint.y(222 + 366), 610 * s, 8 * s, 0xFF151519);
        Paint.rect(Paint.x(415), Paint.y(222), 610 * s, 366 * s, 0xFF252526);
        Paint.end();
        float size = Type.size(24 * s);
        Type.draw(failed ? "Couldn't save the color" : "Pick your color", size, Paint.x(445), Paint.y(264), Surface.TEXT, 3 * s, Surface.DROP);
        for (Object item : buttonList) {
            GuiButton button = (GuiButton) item;
            boolean swatch = button instanceof Swatch, done = button.id == DONE;
            int column = button.id % 4, row = button.id / 4;
            float x = Paint.x(done ? 445 : 445 + column * 140), y = Paint.y(done ? 502 : 314 + row * 86), w = (done ? 550 : 130) * s, h = (done ? 56 : 62) * s;
            button.xPosition = Math.round(x / unit); button.yPosition = Math.round(y / unit);
            button.setWidth(Math.round(w / unit)); GameButtons.setHeight(button, Math.round(h / unit));
            boolean over = mouseX * unit >= x && mouseX * unit < x + w && mouseY * unit >= y && mouseY * unit < y + h, pressed = Surface.pressed(over);
            Theme.Accent accent = swatch ? ((Swatch) button).accent : null;
            if (swatch && accent == Theme.accent()) {
                Paint.begin();
                Paint.outline(x - 6 * s, y - 6 * s, w + 12 * s, h + 17 * s, Math.max(1, Math.round(3 * s)), Surface.TEXT);
                Paint.end();
            }
            float move = Surface.raised(x, y, w, h, Surface.Size.NORMAL, accent, Surface.hover(button, over), pressed, true);
            Surface.label(button.displayString, x, y + move, w, h, 24, 1, true);
        }
        Paint.close();
    }

    private static final class Swatch extends GuiButton {
        private final Theme.Accent accent;

        Swatch(Theme.Accent accent) {
            super(accent.ordinal(), 0, 0, accent.label());
            this.accent = accent;
        }
    }
}
