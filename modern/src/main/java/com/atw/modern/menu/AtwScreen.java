package com.atw.modern.menu;

import com.atw.modern.Atw;
import com.atw.modern.game.Canvas;
import com.atw.modern.game.Keys;
import com.atw.modern.game.Mc;
import com.atw.modern.old.Keyboard;
import com.atw.modern.old.Minecraft;
import com.atw.modern.old.Mouse;
import net.minecraft.client.gui.screens.Screen;
//#if MC >= 260100
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 12000
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
//#endif
//#if MC >= 12109
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//#endif

/** One of our screens: passes the frame, the pointer and the keys on to the pages, which work in real pixels. */
public abstract class AtwScreen extends Screen {
    public static final int ESC = 256;
    /** Right Shift, which opens the options everywhere. */
    /** Lunar's key for its menu, which the player can change. */
    protected static boolean menuKey(int code) {
        return code != 0 && code == com.atw.modern.link.LunarMods.menuCode();
    }
    protected final Screen parent;
    /** The places to click come from the last frame, which until then is another screen's. */
    private boolean drawn;
    /** The last frame is the plain one of {@link Safe}, because this page could not be drawn. */
    private boolean safe;

    protected AtwScreen(String title, Screen parent) {
        super(Mc.words(title));
        this.parent = parent;
    }

    protected abstract void paint();

    protected abstract boolean press(int button);

    protected void released() {}

    /** In steps of 120, one notch of the wheel, as LWJGL 2 counted. What it really was, {@link com.atw.rebrand.skin.Wheel} knows. */
    protected void wheel(int amount) {}

    protected boolean key(int code) {
        return false;
    }

    protected void typed() {}

    protected boolean escapes() {
        return true;
    }

    public void close() {
        Mc.open(parent);
    }

    private static void pointer(double x, double y) {
        double s = Canvas.scale();
        Mouse.x = (float) (x * s);
        Mouse.y = (float) (y * s);
    }

    private void draw(Canvas canvas, double x, double y) {
        pointer(x, y);
        Minecraft.canvas = canvas;
        drawn = true;
        safe = !Atw.tried(getClass().getSimpleName(), () -> {
            canvas.above();
            com.atw.modern.feature.Selftest.fail(this);
            paint();
        });
        if (safe) Atw.guard("Safe menu", () -> Safe.draw(canvas, this, x, y));
    }

    public boolean drawn() {
        return drawn;
    }

    public boolean safe() {
        return safe;
    }

    /** Also for tests: x and y are the game's interface units, raw is the game's number of the button. */
    public boolean click(double x, double y, int raw) {
        int button = Keys.mouseFromGame(raw);
        if (!drawn) return false;
        pointer(x, y);
        if (button == 0) Mouse.left = true;
        boolean[] done = {false};
        Atw.guard("Click", () -> done[0] = safe ? Safe.press(this, x, y) : press(button));
        return done[0];
    }

    private boolean release(int raw) {
        if (Keys.mouseFromGame(raw) == 0) Mouse.left = false;
        Atw.guard("Release", this::released);
        return true;
    }

    private boolean pressed(int raw, int mods, Object key) {
        Keyboard.held = Keys.heldFromGame(mods);
        Keyboard.key = Keys.fromGame(raw);
        Keyboard.game = key;
        Keyboard.letter = 0;
        boolean[] done = {false};
        Atw.guard("Key", () -> done[0] = key(Keyboard.key));
        Keyboard.held = 0;
        if (!done[0] && Keyboard.key == ESC && escapes()) close();
        return done[0] || Keyboard.key == ESC;
    }

    private boolean letter(char c) {
        Keyboard.key = 0;
        Keyboard.letter = c;
        Atw.guard("Typing", this::typed);
        return true;
    }

    private boolean scrolled(double by) {
        Atw.guard("Wheel", () -> com.atw.modern.game.Turns.tell(by, this::wheel));
        return true;
    }

    @Override
    public void onClose() {
        close();
    }

    @Override
    public void removed() {
        drawn = false;
        Mouse.left = false;
        Mc.stopTyping();
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    //#if MC >= 260400
    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        draw(new Canvas(g), g.mouseX(), g.mouseY());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {}
    //#elif MC >= 260100
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        draw(new Canvas(g), mx, my);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partial) {}
    //#elif MC >= 12000
    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        draw(new Canvas(g), mx, my);
    }
    //#else
    @Override
    public void render(PoseStack g, int mx, int my, float partial) {
        draw(new Canvas(g), mx, my);
    }
    //#endif
    //#if MC >= 12002 && MC < 260100
    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {}
    //#endif

    //#if MC >= 12109
    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean twice) {
        return click(e.x(), e.y(), e.button());
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        return release(e.button());
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        return pressed(e.key(), e.modifiers(), com.mojang.blaze3d.platform.InputConstants.getKey(e));
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        boolean done = false;
        // Signs beyond the first 65536, such as emoji, are two letters for Java.
        for (char c : Character.toChars(e.codepoint())) done |= letter(c);
        return done;
    }
    //#else
    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return click(x, y, button);
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        return release(button);
    }

    @Override
    public boolean keyPressed(int code, int scan, int mods) {
        return pressed(code, mods, com.mojang.blaze3d.platform.InputConstants.getKey(code, scan));
    }

    @Override
    public boolean charTyped(char c, int mods) {
        return letter(c);
    }
    //#endif

    //#if MC >= 12002
    @Override
    public boolean mouseScrolled(double x, double y, double across, double by) {
        return scrolled(by);
    }
    //#else
    @Override
    public boolean mouseScrolled(double x, double y, double by) {
        return scrolled(by);
    }
    //#endif
}
