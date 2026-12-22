package com.atw.modern.menu;

import com.atw.modern.game.Canvas;
import com.atw.modern.game.Mc;
import java.util.ArrayList;
import java.util.List;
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

/** A page laid out on 1440 x 810 and scaled to the window, like the menus of the 1.8.9 client. */
public abstract class AtwScreen extends Screen {
    static final int ESC = 256, ENTER = 257, BACKSPACE = 259;
    protected final Screen parent;
    protected double unit, left, top, mouseX, mouseY;
    private final List<Spot> spots = new ArrayList<>();

    record Spot(String name, double x, double y, double w, double h, Runnable press) {}

    protected AtwScreen(String title, Screen parent) {
        super(Mc.words(title));
        this.parent = parent;
    }

    protected abstract void page(Canvas canvas);

    protected void scrolled(double by) {}

    protected boolean key(int code) {
        return false;
    }

    protected void typed(char c) {}

    protected boolean escapes() {
        return true;
    }

    public void close() {
        Mc.open(parent);
    }

    private void paint(Canvas canvas, double mx, double my) {
        unit = Math.min(Canvas.width() / 1440.0, Canvas.height() / 810.0);
        left = (Canvas.width() - 1440 * unit) / 2;
        top = (Canvas.height() - 810 * unit) / 2;
        mouseX = (mx - left) / unit;
        mouseY = (my - top) / unit;
        spots.clear();
        com.atw.modern.Atw.guard(getClass().getSimpleName(), () -> {
            Look.background(canvas, Mc.mc().level != null);
            canvas.above();
            canvas.push();
            canvas.translate(left, top);
            canvas.scale(unit, unit);
            page(canvas);
            canvas.pop();
        });
    }

    /** A place that reacts to a click. The last one added wins. */
    protected boolean spot(String name, double x, double y, double w, double h, Runnable press) {
        spots.add(new Spot(name, x, y, w, h, press));
        return over(x, y, w, h);
    }

    protected boolean over(double x, double y, double w, double h) {
        return mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
    }

    protected void button(Canvas canvas, String label, int x, int y, int w, int h, int size, boolean accent, Runnable press) {
        boolean hot = press != null && spot(label, x, y, w, h, press);
        Look.raised(canvas, x, y, w, h, accent, hot, press != null);
        Look.label(canvas, label, x + w / 2.0, y + h / 2.0, size, press == null ? 0xFF96979F : hot ? 0xFFFFFFFF : 0xFFE8E9EE);
    }

    /** What can be pressed right now, for tests. */
    public List<String> labels() {
        List<String> out = new ArrayList<>();
        for (Spot s : spots) out.add(s.name);
        return out;
    }

    public boolean press(String label) {
        for (Spot s : new ArrayList<>(spots)) {
            if (!s.name.equals(label)) continue;
            s.press.run();
            return true;
        }
        return false;
    }

    private boolean click(double x, double y, int button) {
        if (button != 0) return false;
        double px = (x - left) / unit, py = (y - top) / unit;
        for (int i = spots.size() - 1; i >= 0; i--) {
            Spot s = spots.get(i);
            if (px < s.x || px >= s.x + s.w || py < s.y || py >= s.y + s.h) continue;
            Look.click();
            com.atw.modern.Atw.guard("Click", s.press);
            return true;
        }
        return false;
    }

    private boolean pressed(int raw) {
        int code = com.atw.modern.game.Keys.fromGame(raw);
        if (key(code)) return true;
        if (code == ESC && escapes()) {
            close();
            return true;
        }
        return code == ESC;
    }

    @Override
    public void onClose() {
        close();
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }

    //#if MC >= 260400
    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        paint(new Canvas(g), g.mouseX(), g.mouseY());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g) {}
    //#elif MC >= 260100
    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float partial) {
        paint(new Canvas(g), mx, my);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float partial) {}
    //#elif MC >= 12000
    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        paint(new Canvas(g), mx, my);
    }
    //#else
    @Override
    public void render(PoseStack g, int mx, int my, float partial) {
        paint(new Canvas(g), mx, my);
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
    public boolean keyPressed(KeyEvent e) {
        return pressed(e.key());
    }

    @Override
    public boolean charTyped(CharacterEvent e) {
        typed((char) e.codepoint());
        return true;
    }
    //#else
    @Override
    public boolean mouseClicked(double x, double y, int button) {
        return click(x, y, button);
    }

    @Override
    public boolean keyPressed(int code, int scan, int mods) {
        return pressed(code);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        typed(c);
        return true;
    }
    //#endif

    //#if MC >= 12002
    @Override
    public boolean mouseScrolled(double x, double y, double across, double by) {
        scrolled(by);
        return true;
    }
    //#else
    @Override
    public boolean mouseScrolled(double x, double y, double by) {
        scrolled(by);
        return true;
    }
    //#endif
}
