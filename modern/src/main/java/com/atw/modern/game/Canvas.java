package com.atw.modern.game;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
//#if MC >= 260100
import net.minecraft.client.gui.GuiGraphicsExtractor;
//#elif MC >= 12000
import net.minecraft.client.gui.GuiGraphics;
//#else
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiComponent;
//#endif
//#if MC >= 260400
import net.minecraft.client.gui.GuiPipeline;
//#elif MC >= 12106
import net.minecraft.client.renderer.RenderPipelines;
//#elif MC >= 12102
import net.minecraft.client.renderer.RenderType;
//#endif
//#if MC >= 12111
import net.minecraft.resources.Identifier;
//#else
import net.minecraft.resources.ResourceLocation;
//#endif
//#if MC < 11700
import com.mojang.blaze3d.systems.RenderSystem;
//#elif MC < 12000
import com.mojang.blaze3d.systems.RenderSystem;
//#endif

//#if MC >= 12106
import net.minecraft.client.gui.render.TextureSetup;
//#elif MC < 12102
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.GameRenderer;
//#endif
//#if MC >= 12000 && MC < 12102
import com.mojang.blaze3d.systems.RenderSystem;
//#endif

/** Everything the client draws in two dimensions, the same on every Minecraft. */
public class Canvas {
    /** Without the game, see {@link Raster}. */
    Canvas() {
        g = null;
    }

    //#if MC >= 260100
    private final GuiGraphicsExtractor g;

    public Canvas(GuiGraphicsExtractor g) {
        this.g = g;
    }
    //#elif MC >= 12000
    private final GuiGraphics g;

    public Canvas(GuiGraphics g) {
        this.g = g;
    }
    //#else
    private final PoseStack g;

    public Canvas(PoseStack g) {
        this.g = g;
    }
    //#endif

    //#if MC >= 12106
    private net.minecraft.client.gui.navigation.ScreenRectangle clip;
    private static final java.lang.reflect.Field[] GAME_CLIP = gameClip();

    /** Where the game keeps the areas its own lists clip to. Their class is closed, so they are found by type. */
    private static java.lang.reflect.Field[] gameClip() {
        //#if MC >= 260100
        Class<?> graphics = GuiGraphicsExtractor.class;
        //#else
        Class<?> graphics = GuiGraphics.class;
        //#endif
        for (java.lang.reflect.Field stack : graphics.getDeclaredFields()) for (java.lang.reflect.Field areas : stack.getType().getDeclaredFields()) {
            if (stack.getType().getDeclaredFields().length > 2 || areas.getType() != java.util.Deque.class) continue;
            stack.setAccessible(true);
            areas.setAccessible(true);
            return new java.lang.reflect.Field[]{stack, areas};
        }
        return null;
    }

    private net.minecraft.client.gui.navigation.ScreenRectangle area() {
        if (clip != null || GAME_CLIP == null) return clip;
        try {
            return (net.minecraft.client.gui.navigation.ScreenRectangle) ((java.util.Deque<?>) GAME_CLIP[1].get(GAME_CLIP[0].get(g))).peekLast();
        } catch (IllegalAccessException closed) {
            throw new IllegalStateException(closed);
        }
    }
    //#endif

    /** The pointer's shape over a control. */
    public void pointer(boolean allowed, boolean sideways) {
        //#if MC >= 12109
        g.requestCursor(!allowed ? com.mojang.blaze3d.platform.cursor.CursorTypes.NOT_ALLOWED
                : sideways ? com.mojang.blaze3d.platform.cursor.CursorTypes.RESIZE_EW : com.mojang.blaze3d.platform.cursor.CursorTypes.POINTING_HAND);
        //#endif
    }

    /** The same for everything drawn in one frame, on versions before 1.20.5. */
    public Object frame() {
        return g;
    }

    private static Font font() {
        return Minecraft.getInstance().font;
    }

    public static int width() {
        return Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    public static int height() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    public static double scale() {
        // The first picture of the loading screen is begun before the game knows its window. It counts in pixels.
        var window = Minecraft.getInstance().getWindow();
        return window == null ? 1 : window.getGuiScale();
    }

    public static int textWidth(String text) {
        return font().width(text);
    }

    public void fill(int x1, int y1, int x2, int y2, int argb) {
        //#if MC >= 12000
        g.fill(x1, y1, x2, y2, argb);
        //#else
        GuiComponent.fill(g, x1, y1, x2, y2, argb);
        //#endif
    }

    public void text(String text, int x, int y, int argb, boolean shadow) {
        //#if MC >= 260100
        g.text(font(), text, x, y, argb, shadow);
        //#elif MC >= 12000
        g.drawString(font(), text, x, y, argb, shadow);
        //#else
        if (letters != null) {
            //#if MC >= 11904
            font().drawInBatch(text, x, y, argb, shadow, g.last().pose(), letters, Font.DisplayMode.NORMAL, 0, 15728880);
            //#else
            font().drawInBatch(text, x, y, argb, shadow, g.last().pose(), letters, false, 0, 15728880);
            //#endif
            return;
        }
        if (shadow) font().drawShadow(g, text, x, y, argb);
        else font().draw(g, text, x, y, argb);
        //#endif
    }

    //#if MC < 12000
    private static net.minecraft.client.renderer.MultiBufferSource.BufferSource letters;
    //#endif

    /** All words written meanwhile are sent in one go. Up to 1.21.1 each would be a draw of its own. Nothing but words may be drawn in there. */
    public void together(Runnable words) {
        //#if MC >= 12102
        words.run();
        //#elif MC >= 12000
        g.drawManaged(words);
        //#else
        //#if MC < 11700
        RenderSystem.enableAlphaTest();
        //#endif
        letters = net.minecraft.client.renderer.MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
        try {
            words.run();
        } finally {
            letters.endBatch();
            letters = null;
        }
        //#endif
    }

    /** A label with a shadow of its own color one row below. Older versions send every text on its own, so there both go in one. */
    public void label(String text, int shadow, int argb) {
        //#if MC >= 12102
        text(text, 0, 1, shadow, false);
        text(text, 0, 0, argb, false);
        //#else
        //#if MC >= 12000
        var out = g.bufferSource();
        var pose = g.pose().last().pose();
        //#elif MC >= 11700
        var out = net.minecraft.client.renderer.MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
        var pose = g.last().pose();
        //#else
        RenderSystem.enableAlphaTest();
        var out = net.minecraft.client.renderer.MultiBufferSource.immediate(Tesselator.getInstance().getBuilder());
        var pose = g.last().pose();
        //#endif
        //#if MC >= 11904
        font().drawInBatch(text, 0, 1, shadow, false, pose, out, Font.DisplayMode.NORMAL, 0, 15728880);
        font().drawInBatch(text, 0, 0, argb, false, pose, out, Font.DisplayMode.NORMAL, 0, 15728880);
        //#else
        font().drawInBatch(text, 0, 1, shadow, false, pose, out, false, 0, 15728880);
        font().drawInBatch(text, 0, 0, argb, false, pose, out, false, 0, 15728880);
        //#endif
        out.endBatch();
        //#endif
    }

    /** Part of a texture, stretched to w by h. The size of the whole texture is tw by th. */
    public void image(Object id, int x, int y, int w, int h, int u, int v, int uw, int vh, int tw, int th) {
        //#if MC >= 260400
        g.blit(GuiPipeline.TEXTURED, (Identifier) id, x, y, (float) u, (float) v, w, h, uw, vh, tw, th);
        //#elif MC >= 12111
        g.blit(RenderPipelines.GUI_TEXTURED, (Identifier) id, x, y, (float) u, (float) v, w, h, uw, vh, tw, th);
        //#elif MC >= 12106
        g.blit(RenderPipelines.GUI_TEXTURED, (ResourceLocation) id, x, y, (float) u, (float) v, w, h, uw, vh, tw, th);
        //#elif MC >= 12102
        g.blit(RenderType::guiTextured, (ResourceLocation) id, x, y, (float) u, (float) v, w, h, uw, vh, tw, th);
        //#elif MC >= 12000
        RenderSystemBlend.on();
        g.blit((ResourceLocation) id, x, y, w, h, (float) u, (float) v, uw, vh, tw, th);
        //#elif MC >= 11700
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderTexture(0, (ResourceLocation) id);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        GuiComponent.blit(g, x, y, w, h, u, v, uw, vh, tw, th);
        //#else
        RenderSystem.color4f(1, 1, 1, 1);
        Minecraft.getInstance().getTextureManager().bind((ResourceLocation) id);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        GuiComponent.blit(g, x, y, w, h, u, v, uw, vh, tw, th);
        //#endif
    }

    public void push() {
        //#if MC >= 12106
        g.pose().pushMatrix();
        //#elif MC >= 12000
        g.pose().pushPose();
        //#else
        g.pushPose();
        //#endif
    }

    public void pop() {
        //#if MC >= 12106
        g.pose().popMatrix();
        //#elif MC >= 12000
        g.pose().popPose();
        //#else
        g.popPose();
        //#endif
    }

    public void translate(double x, double y) {
        //#if MC >= 12106
        g.pose().translate((float) x, (float) y);
        //#elif MC >= 12000
        g.pose().translate(x, y, 0);
        //#else
        g.translate(x, y, 0);
        //#endif
    }

    public void scale(double x, double y) {
        //#if MC >= 12106
        g.pose().scale((float) x, (float) y);
        //#elif MC >= 12000
        g.pose().scale((float) x, (float) y, 1);
        //#else
        g.scale((float) x, (float) y, 1);
        //#endif
    }

    public void rotate(double radians) {
        //#if MC >= 12106
        g.pose().rotate((float) radians);
        //#elif MC >= 12000
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotation((float) radians));
        //#elif MC >= 11903
        g.mulPose(com.mojang.math.Axis.ZP.rotation((float) radians));
        //#else
        g.mulPose(com.mojang.math.Vector3f.ZP.rotation((float) radians));
        //#endif
    }

    /** Everything drawn later lands on top, also on versions that sort by depth. */
    public void above() {
        //#if MC >= 12106
        g.nextStratum();
        //#elif MC >= 12000
        g.pose().translate(0, 0, 60);
        //#else
        g.translate(0, 0, 60);
        //#endif
    }

    /** Everything drawn until pop lies under what the HUD draws later, also on versions that sort by depth: the hotbar is at -90 there. */
    public void below() {
        //#if MC >= 12106
        //#elif MC >= 12000
        g.pose().translate(0, 0, -500);
        //#else
        g.translate(0, 0, -500);
        //#endif
    }

    /** Sends what is drawn so far, before somebody changes where drawing goes. Newest versions collect the whole frame, older ones send at once. */
    public void flush() {
        //#if MC >= 12000 && MC < 12106
        g.flush();
        //#endif
    }

    /** In window coordinates. Newer versions move the area by the current drawing position, so that is set aside. */
    public void clip(int x1, int y1, int x2, int y2) {
        //#if MC >= 12106
        g.pose().pushMatrix();
        g.pose().identity();
        g.enableScissor(x1, y1, x2, y2);
        g.pose().popMatrix();
        clip = new net.minecraft.client.gui.navigation.ScreenRectangle(x1, y1, Math.max(0, x2 - x1), Math.max(0, y2 - y1));
        //#elif MC >= 12000
        g.pose().pushPose();
        g.pose().setIdentity();
        g.enableScissor(x1, y1, x2, y2);
        g.pose().popPose();
        //#else
        double s = scale();
        int bottom = Minecraft.getInstance().getWindow().getHeight();
        RenderSystem.enableScissor((int) (x1 * s), (int) (bottom - y2 * s), (int) ((x2 - x1) * s), (int) ((y2 - y1) * s));
        //#endif
    }

    public void unclip() {
        //#if MC >= 12106
        clip = null;
        //#endif
        //#if MC >= 12000
        g.disableScissor();
        //#else
        RenderSystem.disableScissor();
        //#endif
    }

    /** Textures that are drawn larger than they are, without steps. Older versions have none. */
    private static final java.util.Set<Object> SOFT = new java.util.HashSet<>();

    public static void smooth(Object id) { SOFT.add(id); }

    //#if MC >= 12111
    public static final boolean SMOOTH = true;

    //#if MC >= 260300
    private static com.mojang.renderpearl.api.textures.GpuSampler soft() {
        return com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getClampToEdge(com.mojang.renderpearl.api.textures.FilterMode.LINEAR);
    }
    //#else
    private static com.mojang.blaze3d.textures.GpuSampler soft() {
        return com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getClampToEdge(com.mojang.blaze3d.textures.FilterMode.LINEAR);
    }
    //#endif
    //#else
    public static final boolean SMOOTH = false;
    //#endif

    /** Any shapes in one go. id is a texture, or null for plain colors. */
    public void draw(Batch batch, Object id) {
        if (batch.empty()) return;
        com.atw.modern.old.Textures.ready(id);
        //#if MC >= 12106
        TextureSetup texture = TextureSetup.noTexture();
        if (id != null) {
            //#if MC >= 260400
            var handle = Minecraft.getInstance().getTextureManager().getTexture((Identifier) id);
            texture = TextureSetup.singleTexture(handle.textureView(), SOFT.contains(id) ? soft() : handle.sampler());
            //#elif MC >= 12111
            var handle = Minecraft.getInstance().getTextureManager().getTexture((Identifier) id);
            texture = TextureSetup.singleTexture(handle.getTextureView(), SOFT.contains(id) ? soft() : handle.getSampler());
            //#else
            texture = TextureSetup.singleTexture(Minecraft.getInstance().getTextureManager().getTexture((ResourceLocation) id).getTextureView());
            //#endif
        }
        Shape shape = new Shape(batch, new org.joml.Matrix3x2f(g.pose()), texture, area());
        if (shape.bounds() == null) return;
        //#if MC >= 260100
        ((com.atw.modern.mixin.GuiStateAccess) (Object) g).atw$state().addGuiElement(shape);
        //#else
        ((com.atw.modern.mixin.GuiStateAccess) (Object) g).atw$state().submitGuiElement(shape);
        //#endif
        //#elif MC >= 12102
        g.drawSpecial(source -> {
            var out = source.getBuffer(id == null ? RenderType.gui() : RenderType.guiTextured((ResourceLocation) id));
            var pose = g.pose().last().pose();
            for (int i = 0; i < batch.corners; i++) {
                var corner = out.addVertex(pose, batch.at[4 * i], batch.at[4 * i + 1], 0);
                if (id != null) corner = corner.setUv(batch.at[4 * i + 2], batch.at[4 * i + 3]);
                corner.setColor(batch.colors[i]);
            }
        });
        //#else
        //#if MC >= 12000
        g.flush();
        var pose = g.pose().last().pose();
        //#else
        var pose = g.last().pose();
        //#endif
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        VertexFormat format = id == null ? DefaultVertexFormat.POSITION_COLOR : DefaultVertexFormat.POSITION_TEX_COLOR;
        //#if MC >= 11700
        var shader = id == null ? GameRenderer.getPositionColorShader() : GameRenderer.getPositionTexColorShader();
        // While the game starts, its shaders are not there yet.
        if (shader == null) return;
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        if (id != null) RenderSystem.setShaderTexture(0, (ResourceLocation) id);
        //#else
        RenderSystem.color4f(1, 1, 1, 1);
        RenderSystem.disableAlphaTest();
        RenderSystem.shadeModel(7425);
        if (id == null) RenderSystem.disableTexture();
        else Minecraft.getInstance().getTextureManager().bind((ResourceLocation) id);
        //#endif
        //#if MC >= 12100
        BufferBuilder out = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, format);
        for (int i = 0; i < batch.corners; i++) {
            var corner = out.addVertex(pose, batch.at[4 * i], batch.at[4 * i + 1], 0);
            if (id != null) corner = corner.setUv(batch.at[4 * i + 2], batch.at[4 * i + 3]);
            corner.setColor(batch.colors[i]);
        }
        BufferUploader.drawWithShader(out.buildOrThrow());
        //#else
        BufferBuilder out = Tesselator.getInstance().getBuilder();
        //#if MC >= 11700
        out.begin(VertexFormat.Mode.QUADS, format);
        //#else
        out.begin(7, format);
        //#endif
        for (int i = 0; i < batch.corners; i++) {
            var corner = out.vertex(pose, batch.at[4 * i], batch.at[4 * i + 1], 0);
            if (id != null) corner = corner.uv(batch.at[4 * i + 2], batch.at[4 * i + 3]);
            int c = batch.colors[i];
            corner.color(c >> 16 & 255, c >> 8 & 255, c & 255, c >>> 24).endVertex();
        }
        //#if MC >= 11900
        BufferUploader.drawWithShader(out.end());
        //#else
        out.end();
        BufferUploader.end(out);
        //#endif
        //#endif
        //#if MC < 11700
        RenderSystem.shadeModel(7424);
        RenderSystem.enableAlphaTest();
        RenderSystem.enableTexture();
        //#endif
        //#endif
    }

    //#if MC < 11700
    /** The ground of the angled map. The shape holds places on its ring, in texels. */
    void diorama(Batch batch, com.atw.optimalzone.map.DioramaShader shader, com.atw.optimalzone.map.TerrainCache cache, com.atw.optimalzone.map.MapProjection view,
            double x, double feet, double z, float partial, double sin, double cos) {
        var textures = Minecraft.getInstance().getTextureManager();
        textures.bind((ResourceLocation) ((Sheet) cache.spanSheet()).id());
        int under = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
        // The game keeps its own notes on what each texture unit holds, so unit 1 gets back what it had.
        org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE1);
        int before = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
        boolean on = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_TEXTURE_2D);
        org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
        textures.bind((ResourceLocation) ((Sheet) cache.surfaceSheet()).id());
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.color4f(1, 1, 1, 1);
        RenderSystem.disableAlphaTest();
        RenderSystem.disableCull();
        if (shader.begin(cache, under, view, x, feet, z, partial, sin, cos)) {
            try {
                var pose = g.last().pose();
                BufferBuilder out = Tesselator.getInstance().getBuilder();
                out.begin(7, DefaultVertexFormat.POSITION_TEX_COLOR);
                for (int i = 0; i < batch.corners; i++) out.vertex(pose, batch.at[4 * i], batch.at[4 * i + 1], 0).uv(batch.at[4 * i + 2] / 256, batch.at[4 * i + 3] / 256).color(255, 255, 255, batch.colors[i] >>> 24).endVertex();
                out.end();
                BufferUploader.end(out);
            } finally {
                shader.end();
            }
        }
        org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE1);
        org.lwjgl.opengl.GL11.glBindTexture(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, before);
        if (on) org.lwjgl.opengl.GL11.glEnable(org.lwjgl.opengl.GL11.GL_TEXTURE_2D);
        org.lwjgl.opengl.GL13.glActiveTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
        RenderSystem.enableCull();
        RenderSystem.enableAlphaTest();
    }
    //#else
    /** The ground of the angled map from its three textures. The shape holds places on its ring, in texels. */
    void diorama(Batch batch, Object columns, Object spans, Object numbers) {
        //#if MC >= 12106
        var textures = Minecraft.getInstance().getTextureManager();
        //#if MC >= 260400
        var nearest = com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getRepeat(com.mojang.renderpearl.api.textures.FilterMode.NEAREST);
        TextureSetup all = new TextureSetup(textures.getTexture((Identifier) columns).textureView(), textures.getTexture((Identifier) spans).textureView(),
                textures.getTexture((Identifier) numbers).textureView(), nearest, nearest, nearest);
        //#elif MC >= 12111
        //#if MC >= 260300
        var nearest = com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getRepeat(com.mojang.renderpearl.api.textures.FilterMode.NEAREST);
        //#else
        var nearest = com.mojang.blaze3d.systems.RenderSystem.getSamplerCache().getRepeat(com.mojang.blaze3d.textures.FilterMode.NEAREST);
        //#endif
        TextureSetup all = new TextureSetup(textures.getTexture((Identifier) columns).getTextureView(), textures.getTexture((Identifier) spans).getTextureView(),
                textures.getTexture((Identifier) numbers).getTextureView(), nearest, nearest, nearest);
        //#else
        TextureSetup all = new TextureSetup(textures.getTexture((ResourceLocation) columns).getTextureView(), textures.getTexture((ResourceLocation) spans).getTextureView(),
                textures.getTexture((ResourceLocation) numbers).getTextureView());
        //#endif
        Shape shape = new Shape(batch, new org.joml.Matrix3x2f(g.pose()), all, area(), true);
        if (shape.bounds() == null) return;
        //#if MC >= 260100
        ((com.atw.modern.mixin.GuiStateAccess) (Object) g).atw$state().addGuiElement(shape);
        //#else
        ((com.atw.modern.mixin.GuiStateAccess) (Object) g).atw$state().submitGuiElement(shape);
        //#endif
        //#elif MC >= 12105
        // As one of the interface's own layers, so it goes wherever the rest of the interface goes.
        g.drawSpecial(source -> {
            var out = source.getBuffer(Diorama.layer(columns, spans, numbers));
            var pose = g.pose().last().pose();
            for (int i = 0; i < batch.corners; i++) out.addVertex(pose, batch.at[4 * i], batch.at[4 * i + 1], 0).setUv(batch.at[4 * i + 2], batch.at[4 * i + 3]).setColor(batch.colors[i]);
        });
        //#else
        //#if MC >= 12000
        g.flush();
        var pose = g.pose().last().pose();
        //#else
        var pose = g.last().pose();
        //#endif
        //#if MC >= 12100
        var out = com.mojang.blaze3d.vertex.Tesselator.getInstance().begin(com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS, com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < batch.corners; i++) out.addVertex(pose, batch.at[4 * i], batch.at[4 * i + 1], 0).setUv(batch.at[4 * i + 2], batch.at[4 * i + 3]).setColor(batch.colors[i]);
        //#else
        BufferBuilder out = Tesselator.getInstance().getBuilder();
        out.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < batch.corners; i++) out.vertex(pose, batch.at[4 * i], batch.at[4 * i + 1], 0).uv(batch.at[4 * i + 2], batch.at[4 * i + 3]).color(255, 255, 255, batch.colors[i] >>> 24).endVertex();
        //#endif
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.disableCull();
        com.mojang.blaze3d.systems.RenderSystem.setShaderColor(1, 1, 1, 1);
        //#if MC >= 12102
        com.mojang.blaze3d.systems.RenderSystem.setShader(Diorama.program);
        //#else
        com.mojang.blaze3d.systems.RenderSystem.setShader(() -> Diorama.program);
        //#endif
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(0, (ResourceLocation) columns);
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(1, (ResourceLocation) spans);
        com.mojang.blaze3d.systems.RenderSystem.setShaderTexture(2, (ResourceLocation) numbers);
        //#if MC >= 12102
        com.mojang.blaze3d.vertex.BufferUploader.drawWithShader(out.buildOrThrow());
        //#elif MC >= 12100
        BufferUploader.drawWithShader(out.buildOrThrow());
        //#elif MC >= 11900
        BufferUploader.drawWithShader(out.end());
        //#else
        out.end();
        BufferUploader.end(out);
        //#endif
        com.mojang.blaze3d.systems.RenderSystem.enableCull();
        //#endif
    }
    //#endif

    /** Softens everything drawn so far, with the game's own blur. False on versions without one. */
    public boolean blur() {
        //#if MC >= 12106
        g.blurBeforeThisStratum();
        g.nextStratum();
        return true;
        //#elif MC >= 12102
        g.flush();
        //#if MC < 12105
        // Where the sky was only cleared its pixels are see-through, and blending would make them black.
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
        //#endif
        Minecraft.getInstance().gameRenderer.processBlurEffect();
        //#if MC < 12105
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
        //#endif
        return true;
        //#elif MC >= 12005
        g.flush();
        Minecraft.getInstance().gameRenderer.processBlurEffect(0);
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
        return true;
        //#else
        return false;
        //#endif
    }

    public void centered(String text, int x, int y, int argb, boolean shadow) {
        text(text, x - textWidth(text) / 2, y, argb, shadow);
    }

    //#if MC >= 12000 && MC < 12102
    private static final class RenderSystemBlend {
        static void on() {
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        }
    }
    //#endif
}
