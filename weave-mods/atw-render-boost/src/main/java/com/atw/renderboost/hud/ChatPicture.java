package com.atw.renderboost.hud;

import com.atw.renderboost.MacOptions;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ChatLine;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

/**
 * The chat as a finished picture. Lunar keeps the rest of the HUD for 50 ms, but the chat's lines, each a draw of its own, are drawn in every frame. Here the game draws them into a
 * picture as often as the rest, and at once when something about the lines changed; all other frames lay it over. It is made before the world, where a pass of its own splits no other.
 * While a new line slides in, a line is scrambled or a screen is open, everything is drawn as before.
 */
public final class ChatPicture {
    /** Can change while the game runs. Off on Macs, where it brought nothing. */
    public static boolean kept = Boolean.parseBoolean(System.getProperty("atw.renderboost.chatPicture", String.valueOf(!MacOptions.mac())));
    private static final long GOOD = 50_000_000;
    private static final int BOUND = 0x8CA6, SHOWN = 200;
    /** Room around the lines, in the chat's own pixels: Lunar moves them up by a line at most, icons can stand behind them. */
    private static final int BESIDE = 60, ABOVE = 14, BELOW = 6;

    private static final FloatBuffer model = BufferUtils.createFloatBuffer(16), lens = BufferUtils.createFloatBuffer(16);
    private static final IntBuffer window = BufferUtils.createIntBuffer(16);
    private static int frame, texture, width, height;
    private static boolean broken, drawing;
    private static Method lock, unlock;
    private static Object mixing;

    /** The chat as it was painted last, and what the next picture is made for. */
    private static GuiNewChat chat;
    private static int tick;
    private static boolean asked;

    // What the picture shows, and where.
    private static boolean ready, still;
    private static Object first;
    private static int lines, scroll, wide, high, scale;
    private static double left, top, right, bottom;
    private static boolean empty;
    private static long drawn;

    /** When Lunar last drew the rest of the HUD anew. */
    private static long hud;
    /** How often it was drawn, for the test mod. */
    static int made;

    private ChatPicture() {}

    /** Lunar draws its HUD anew now. */
    public static void hud() { hud = System.nanoTime(); }

    /**
     * Whether a picture of this age is drawn anew, that long after the HUD. Both come every 50 ms: once in the same frame they would stay together, and that frame would pay for both. So the
     * chat waits until the HUD is neither just done nor about to come. One that has waited for too long comes anyway.
     */
    static boolean due(long age, long afterHud) {
        if (age < GOOD) return false;
        return age >= GOOD + GOOD / 2 || afterHud >= 2 * GOOD || afterHud >= GOOD / 4 && afterHud <= GOOD * 3 / 4;
    }

    /** In GuiNewChat.drawChat, before anything else. True when the picture stands for it. slid is how far Lunar has moved the lines, 1 when they are in their place. */
    public static boolean lay(GuiNewChat of, int now, List<ChatLine> all, int from, float slid) {
        if (drawing || !kept || broken) return false;
        Minecraft game = Minecraft.getMinecraft();
        chat = of;
        tick = now;
        boolean same = same(game, all, from);
        if (!same) note(game, all, from);
        asked = slid >= 1 && game.currentScreen == null;
        // On a screen the chat can be scrolled, moved and set up anew. Look again afterwards.
        if (game.currentScreen != null) lines = -1;
        if (!asked || !same || !ready || !still || System.nanoTime() - drawn > 4 * GOOD) return false;
        if (empty) return true;
        GlStateManager.enableTexture2D();
        GlStateManager.bindTexture(texture);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(1, 771, 0, 1);
        GlStateManager.disableAlpha();
        GlStateManager.color(1, 1, 1, 1);
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer to = tessellator.getWorldRenderer();
        to.begin(7, DefaultVertexFormats.POSITION_TEX);
        to.pos(left, bottom, 0).tex(0, 0).endVertex();
        to.pos(right, bottom, 0).tex(1, 0).endVertex();
        to.pos(right, top, 0).tex(1, 1).endVertex();
        to.pos(left, top, 0).tex(0, 1).endVertex();
        tessellator.draw();
        // As the chat itself leaves it.
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableBlend();
        return true;
    }

    private static boolean same(Minecraft game, List<ChatLine> all, int from) {
        return first == (all.isEmpty() ? null : all.get(0)) && lines == all.size() && scroll == from && wide == game.displayWidth && high == game.displayHeight && scale == game.gameSettings.guiScale;
    }

    private static void note(Minecraft game, List<ChatLine> all, int from) {
        ready = false;
        first = all.isEmpty() ? null : all.get(0);
        lines = all.size();
        scroll = from;
        wide = game.displayWidth;
        high = game.displayHeight;
        scale = game.gameSettings.guiScale;
        look(all, from);
    }

    /** Whether a line in view is scrambled. */
    private static void look(List<ChatLine> all, int from) {
        still = true;
        for (int i = from; i < Math.min(all.size(), from + 100); i++) if (all.get(i).getChatComponent().getFormattedText().contains("\u00a7k")) still = false;
        // How the HUD lies on the screen, once for each change of the lines or of the window.
        model.clear();
        lens.clear();
        window.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, model);
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, lens);
        GL11.glGetInteger(GL11.GL_VIEWPORT, window);
        if (model.get(1) != 0 || model.get(4) != 0 || lens.get(1) != 0 || lens.get(4) != 0 || model.get(0) <= 0 || lens.get(0) <= 0) still = false;
    }

    /** Right before the world is drawn. */
    public static void before() {
        if (!asked || !kept || broken || !still) return;
        asked = false;
        long now = System.nanoTime();
        if (ready && !due(now - drawn, now - hud)) return;
        Minecraft game = Minecraft.getMinecraft();
        if (game.theWorld == null || !locks()) return;
        int bound = GL11.glGetInteger(BOUND), had = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D), mode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), alpha = GL11.glIsEnabled(GL11.GL_ALPHA_TEST), light = GL11.glIsEnabled(GL11.GL_LIGHTING), fog = GL11.glIsEnabled(GL11.GL_FOG), pictures = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        IntBuffer place = BufferUtils.createIntBuffer(16);
        GL11.glGetInteger(GL11.GL_VIEWPORT, place);
        GlStateManager.matrixMode(GL11.GL_PROJECTION);
        GlStateManager.pushMatrix();
        lens.rewind();
        GL11.glLoadMatrix(lens);
        GlStateManager.matrixMode(GL11.GL_MODELVIEW);
        GlStateManager.pushMatrix();
        model.rewind();
        GL11.glLoadMatrix(model);
        boolean locked = false;
        try {
            // One of the chat's pixels on the screen, and where its corner is.
            double sx = model.get(0) * lens.get(0) * window.get(2) / 2, sy = -model.get(5) * lens.get(5) * window.get(3) / 2;
            double mx = (model.get(12) * lens.get(0) + lens.get(12) + 1) * window.get(2) / 2, my = (1 - model.get(13) * lens.get(5) - lens.get(13)) * window.get(3) / 2;
            float size = chat.getChatScale();
            int x1 = 0, x2 = Math.min(window.get(2), (int) Math.ceil((chat.getChatWidth() + BESIDE) * sx + mx));
            int y1 = Math.max(0, (int) Math.floor((20 - chat.getLineCount() * 9 * size - ABOVE) * sy + my)), y2 = Math.min(window.get(3), (int) Math.ceil((20 + BELOW) * sy + my));
            if (x2 <= x1 || y2 <= y1 || !room(x2 - x1, y2 - y1)) return;
            left = (x1 - mx) / sx;
            right = (x2 - mx) / sx;
            top = (y1 - my) / sy;
            bottom = (y2 - my) / sy;
            OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, frame);
            // The same pixels as on the screen, counted from the picture's own corner.
            GL11.glViewport(-x1, y2 - window.get(3), window.get(2), window.get(3));
            GlStateManager.clearColor(0, 0, 0, 0);
            GlStateManager.clear(GL11.GL_COLOR_BUFFER_BIT);
            GlStateManager.disableDepth();
            GlStateManager.disableLighting();
            GlStateManager.disableFog();
            GlStateManager.enableTexture2D();
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.disableAlpha();
            // Whoever draws sets the usual mixing, which forgets how much of the picture is covered. Held like this it stays known.
            lock.invoke(null, mixing);
            locked = true;
            drawing = true;
            chat.drawChat(tick);
            empty = true;
            for (Object line : lines(chat)) if (tick - ((ChatLine) line).getUpdatedCounter() < SHOWN) { empty = false; break; }
            ready = true;
            made++;
            drawn = now;
        } catch (ReflectiveOperationException wrong) {
            broken = true;
            System.out.println("[ATW Render Boost] The chat is drawn as before: " + wrong);
        } finally {
            drawing = false;
            if (locked) try { unlock.invoke(null); } catch (ReflectiveOperationException wrong) { broken = true; }
            GlStateManager.matrixMode(GL11.GL_MODELVIEW);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(GL11.GL_PROJECTION);
            GlStateManager.popMatrix();
            GlStateManager.matrixMode(mode);
            if (blend) GlStateManager.enableBlend(); else GlStateManager.disableBlend();
            if (alpha) GlStateManager.enableAlpha(); else GlStateManager.disableAlpha();
            if (light) GlStateManager.enableLighting(); else GlStateManager.disableLighting();
            if (fog) GlStateManager.enableFog(); else GlStateManager.disableFog();
            if (depth) GlStateManager.enableDepth(); else GlStateManager.disableDepth();
            if (pictures) GlStateManager.enableTexture2D(); else GlStateManager.disableTexture2D();
            GlStateManager.bindTexture(had);
            GlStateManager.color(1, 1, 1, 1);
            OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, bound);
            GL11.glViewport(place.get(0), place.get(1), place.get(2), place.get(3));
        }
    }

    /** What the hook adds: the lines the chat draws. */
    public interface Lines { List<ChatLine> atw$lines(); }

    private static List<ChatLine> lines(GuiNewChat chat) { return ((Lines) (Object) chat).atw$lines(); }

    /** OptiFine can hold the mixing of colors while others draw. */
    private static boolean locks() {
        if (mixing != null) return true;
        try {
            Class<?> state = Class.forName("net.optifine.render.GlBlendState");
            lock = GlStateManager.class.getMethod("lockBlend", state);
            unlock = GlStateManager.class.getMethod("unlockBlend");
            mixing = state.getConstructor(boolean.class, int.class, int.class, int.class, int.class).newInstance(true, 770, 771, 1, 771);
            return true;
        } catch (ReflectiveOperationException | LinkageError none) {
            broken = true;
            System.out.println("[ATW Render Boost] The chat is drawn as before: " + none);
            return false;
        }
    }

    private static boolean room(int w, int h) {
        if (w == width && h == height) return true;
        if (frame == 0) {
            frame = OpenGlHelper.glGenFramebuffers();
            texture = GL11.glGenTextures();
        }
        GlStateManager.bindTexture(texture);
        for (int filter : new int[]{GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_TEXTURE_MAG_FILTER}) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, filter, GL11.GL_NEAREST);
        for (int edge : new int[]{GL11.GL_TEXTURE_WRAP_S, GL11.GL_TEXTURE_WRAP_T}) GL11.glTexParameteri(GL11.GL_TEXTURE_2D, edge, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        OpenGlHelper.glBindFramebuffer(OpenGlHelper.GL_FRAMEBUFFER, frame);
        OpenGlHelper.glFramebufferTexture2D(OpenGlHelper.GL_FRAMEBUFFER, OpenGlHelper.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0);
        width = w;
        height = h;
        broken = OpenGlHelper.glCheckFramebufferStatus(OpenGlHelper.GL_FRAMEBUFFER) != OpenGlHelper.GL_FRAMEBUFFER_COMPLETE;
        return !broken;
    }
}
