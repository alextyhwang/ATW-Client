package com.atw.optimalzone.render;

import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.OverlayPlayerClassifier;
import com.atw.optimalzone.crowd.Bodies;
import com.atw.optimalzone.crowd.Underfoot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelBase;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.weavemc.api.event.RenderLivingEvent;
import org.lwjgl.opengl.EXTFramebufferObject;
import org.lwjgl.opengl.EXTPackedDepthStencil;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

public class OccludedPlayerRenderer {
    private static final float HIDDEN_ALPHA = 0.44F;
    private static final float OUTLINE_ALPHA = 0.72F;
    private static final float INVISIBLE_ALPHA = 0.52F;
    private static final float INVISIBLE_OUTLINE_ALPHA = 0.88F;
    private static final float OUTLINE_SCALE = 1.07F;
    private static final float MODEL_SCALE = 0.0625F;
    private static final float NORMAL_SCALE = 1.0F;
    private static final float CHAMS_POLYGON_OFFSET_FACTOR = 1.0F;
    private static final float CHAMS_POLYGON_OFFSET_UNITS = -1100000.0F;
    /** How much nearer than a player something has to be to hide them, in blocks, once their own body is part of the picture. */
    private static final double BODY = 0.95;
    private static final int FILL_STENCIL_REF = 1;
    private static final int OUTLINE_STENCIL_REF = 2;
    private static final boolean RESOLVE_MASK = Boolean.parseBoolean(
            System.getProperty("atwoverlay.resolveMask", "true"));

    private final OptimalZoneMod mod;
    private final StencilBatch batch = batchEnabled() ? new StencilBatch() : null;
    private final StencilComparison comparison = batch != null && "1".equals(System.getenv("ATW_LAB_DISPOSABLE"))
            && "1".equals(System.getenv("ATW_LAB_COMPARE_STENCIL")) ? new StencilComparison() : null;
    private boolean renderingOverlayPass;
    private boolean reportedResolve;
    /** Where work goes that has to wait for a shader pack ({@link AfterShaders}). */
    public java.util.function.Consumer<Runnable> later = AfterShaders::add;
    private EntityPlayer texturedChamsPlayer;
    private boolean texturedChamsUsesStencil;
    private boolean polygonOffsetWasEnabled;
    private float previousPolygonOffsetFactor;
    private float previousPolygonOffsetUnits;
    private boolean previousDepthMask;

    public OccludedPlayerRenderer(OptimalZoneMod mod) {
        this.mod = mod;
    }

    private static boolean batchEnabled() {
        String override = System.getenv("ATW_OVERLAY_BATCH");
        if (override != null) return "1".equals(override);
        String defaultValue = String.valueOf(RenderOptions.fast());
        return Boolean.parseBoolean(System.getProperty("atwoverlay.batch", defaultValue));
    }

    public void renderPre(RenderLivingEvent.Pre event) {
        if (renderingOverlayPass || Bodies.taking()) {
            return;
        }

        if (texturedChamsPlayer != null && texturedChamsPlayer != event.getEntity()) {
            cleanupTexturedChamsPass();
        }

        EntityLivingBase entity = event.getEntity();
        if (!(entity instanceof EntityPlayer) || OptimalZoneMod.isSelf(entity) || entity.isDead) {
            return;
        }

        EntityPlayer player = (EntityPlayer) entity;
        if (!player.isEntityAlive()) {
            return;
        }

        if (!OverlayPlayerClassifier.shouldTreatAsRealPlayer(player)) {
            return;
        }

        boolean invisible = player.isInvisible();
        if (AfterShaders.active()) {
            if (invisible ? mod.shouldRenderInvisOverlay() : mod.shouldRenderChams()) later.accept(() -> drawAfterShaders(event, player, invisible));
            return;
        }
        if (invisible) {
            if (mod.shouldRenderInvisOverlay()) {
                drawPlayerSilhouette(event, player, true);
            }
            return;
        }

        if (!mod.shouldRenderChams()) {
            return;
        }

        beginTexturedChamsPass(event, player);
    }

    public void renderPost(RenderLivingEvent.Post event) {
        if (renderingOverlayPass || texturedChamsPlayer == null || texturedChamsPlayer != event.getEntity()) {
            return;
        }

        EntityPlayer player = texturedChamsPlayer;
        boolean usesStencil = texturedChamsUsesStencil;
        endTexturedChamsState();

        renderingOverlayPass = true;
        mod.setRenderingOccludedPlayerOverlay(true);
        RenderStateSnapshot previousState = RenderStateSnapshot.capture();
        try {
            OverlayColorResolver.Color color = OverlayColorResolver.colorFor(player);
            if (usesStencil) {
                drawStencilSilhouette(event, player, color, HIDDEN_ALPHA, OUTLINE_ALPHA);
            } else {
                drawDirectSilhouette(event, player, color, GL11.GL_GREATER, HIDDEN_ALPHA, OUTLINE_ALPHA);
            }
        } finally {
            if (usesStencil) {
                GL11.glStencilMask(0xFF);
                StencilArea.clear(event);
                GL11.glDisable(GL11.GL_STENCIL_TEST);
            }
            previousState.restore();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            mod.setRenderingOccludedPlayerOverlay(false);
            renderingOverlayPass = false;
            clearTexturedChamsTracking();
        }
    }

    private void beginTexturedChamsPass(RenderLivingEvent.Pre event, EntityPlayer player) {
        renderingOverlayPass = true;
        mod.setRenderingOccludedPlayerOverlay(true);
        RenderStateSnapshot previousState = RenderStateSnapshot.capture();
        boolean usesStencil = false;
        try {
            usesStencil = prepareStencilBuffer();
            if (usesStencil) {
                writeSilhouetteStencil(event, player, GL11.GL_GREATER);
            }
        } finally {
            previousState.restore();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            mod.setRenderingOccludedPlayerOverlay(false);
            renderingOverlayPass = false;
        }

        texturedChamsPlayer = player;
        texturedChamsUsesStencil = usesStencil;
        polygonOffsetWasEnabled = GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL);
        previousPolygonOffsetFactor = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_FACTOR);
        previousPolygonOffsetUnits = GL11.glGetFloat(GL11.GL_POLYGON_OFFSET_UNITS);
        previousDepthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);

        if (!usesStencil) {
            GlStateManager.depthMask(false);
        }

        GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        GL11.glPolygonOffset(CHAMS_POLYGON_OFFSET_FACTOR, CHAMS_POLYGON_OFFSET_UNITS);
    }

    /**
     * The player is in the picture already, so the model would hide behind itself. Scaled towards the eye it covers the same
     * pixels but lies in front of the body, and only what stands before the player still hides it.
     */
    private void drawAfterShaders(RenderLivingEvent event, EntityPlayer player, boolean invisible) {
        double far = Math.sqrt(event.getX() * event.getX() + event.getY() * event.getY() + event.getZ() * event.getZ());
        if (!invisible && far < 2 * BODY) return;
        GlStateManager.pushMatrix();
        try {
            if (!invisible) AfterShaders.nearer(1 - BODY / far);
            drawPlayerSilhouette(event, player, invisible);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    private void drawPlayerSilhouette(RenderLivingEvent event, EntityPlayer player, boolean invisible) {
        renderingOverlayPass = true;
        mod.setRenderingOccludedPlayerOverlay(true);
        RenderStateSnapshot previousState = RenderStateSnapshot.capture();
        try {
            OverlayColorResolver.Color color = invisible
                    ? OverlayColorResolver.invisiblePlayer()
                    : OverlayColorResolver.colorFor(player);
            int maskDepthFunc = invisible ? GL11.GL_ALWAYS : GL11.GL_GREATER;
            float fillAlpha = invisible ? INVISIBLE_ALPHA : HIDDEN_ALPHA;
            float outlineAlpha = invisible ? INVISIBLE_OUTLINE_ALPHA : OUTLINE_ALPHA;
            if (prepareStencilBuffer()) {
                try {
                    writeSilhouetteStencil(event, player, maskDepthFunc);
                    if (!invisible) drawHiddenSkin(event, player);
                    drawStencilSilhouette(event, player, color, fillAlpha, outlineAlpha);
                } finally {
                    GL11.glStencilMask(0xFF);
                    StencilArea.clear(event);
                }
            } else {
                drawDirectSilhouette(event, player, color, maskDepthFunc, fillAlpha, outlineAlpha);
            }
        } finally {
            previousState.restore();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            mod.setRenderingOccludedPlayerOverlay(false);
            renderingOverlayPass = false;
        }
    }

    /**
     * What shows through the wall without a pack, too: the player's skin, under the color. Only where the mask says that they are hidden, in the first hundredth of
     * the depth, so that the body covers itself and nearer players cover farther ones. Lit as far as the place is, for a pack's own light is gone by now.
     */
    private void drawHiddenSkin(RenderLivingEvent event, EntityPlayer player) {
        if (!(player instanceof AbstractClientPlayer)) return;
        GL11.glEnable(GL11.GL_STENCIL_TEST);
        GL11.glStencilMask(0);
        GL11.glStencilFunc(GL11.GL_EQUAL, FILL_STENCIL_REF, 0xFF);
        GL11.glDepthRange(0, 0.01);
        try {
            GlStateManager.colorMask(true, true, true, true);
            GlStateManager.depthMask(true);
            GlStateManager.depthFunc(GL11.GL_LEQUAL);
            GlStateManager.enableTexture2D();
            GlStateManager.disableBlend();
            GlStateManager.enableAlpha();
            GlStateManager.disableCull();
            Minecraft.getMinecraft().getTextureManager().bindTexture(((AbstractClientPlayer) player).getLocationSkin());
            RenderHelper.enableStandardItemLighting();
            float light = 0.4F + 0.6F * Math.min(1, player.getBrightness(event.getPartialTicks()));
            GlStateManager.color(light, light, light, 1);
            renderBasePlayerModelPass(event, player, NORMAL_SCALE);
        } finally {
            RenderHelper.disableStandardItemLighting();
            GL11.glDepthRange(0, 1);
            GL11.glStencilMask(0xFF);
        }
    }

    private void writeSilhouetteStencil(RenderLivingEvent event, EntityPlayer player, int maskDepthFunc) {
        GL11.glEnable(GL11.GL_STENCIL_TEST);
        GL11.glClearStencil(0);
        GL11.glStencilMask(0xFF);
        StencilArea.clear(event);

        GL11.glStencilFunc(GL11.GL_ALWAYS, OUTLINE_STENCIL_REF, 0xFF);
        GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_REPLACE);
        GlStateManager.colorMask(false, false, false, false);
        GlStateManager.depthFunc(maskDepthFunc);
        setupHiddenModelState(false, OverlayColorResolver.fallback(), 1.0F);
        boolean compare = comparison != null && Minecraft.getMinecraft().isSingleplayer();
        float ground = maskDepthFunc == GL11.GL_ALWAYS ? Float.NaN : ground(event, player);
        boolean batched = renderBasePlayerModelPass(event, player, OUTLINE_SCALE,
                batch != null && (!compare || !comparison.failed), !compare);
        if (batched) {
            if (!compare || comparison.done) {
                // Mirror the state transition observed on this player's reference draw.
                ModelPlayer m = (ModelPlayer)event.getRenderer().getMainModel();
                m.bipedHeadwear.showModel = m.bipedBodyWear.showModel = true;
                m.bipedLeftLegwear.showModel = m.bipedRightLegwear.showModel = true;
                m.bipedLeftArmwear.showModel = m.bipedRightArmwear.showModel = true;
                bare(event, ground);
                return;
            }
            comparison.capture(false);
            // Always leave the vanilla replay's mask for the real player pass.
            GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
            GL11.glStencilFunc(GL11.GL_ALWAYS, OUTLINE_STENCIL_REF, 0xFF);
            renderBasePlayerModelPass(event, player, OUTLINE_SCALE);
        }

        GL11.glStencilFunc(GL11.GL_ALWAYS, FILL_STENCIL_REF, 0xFF);
        renderBasePlayerModelPass(event, player, NORMAL_SCALE, false, !compare);
        if (batched && compare && !comparison.failed) comparison.capture(true);
        bare(event, ground);
    }

    /** The height of the visible ground under somebody, counted like the event's place. Not for whoever sits or lies. */
    private static float ground(RenderLivingEvent event, EntityPlayer player) {
        if (player.isRiding() || player.isPlayerSleeping() || player.deathTime > 0) return Float.NaN;
        // The game draws a sneaking player lower than they stand.
        double y = event.getY() + (player.isSneaking() ? 0.125 : 0);
        return Underfoot.of(event.getX(), y, event.getZ());
    }

    /** Takes out of the mask what shows through the ground they stand on: where that ground is in view, whatever is hidden there lies below it. */
    private static void bare(RenderLivingEvent event, float ground) {
        // From below, somebody stands in front of what hides them.
        if (!(ground < Minecraft.getMinecraft().getRenderViewEntity().getEyeHeight())) return;
        float x = (float) event.getX(), z = (float) event.getZ();
        GL11.glStencilFunc(GL11.GL_ALWAYS, 0, 0xFF);
        GlStateManager.depthFunc(GL11.GL_LEQUAL);
        GlStateManager.pushMatrix();
        // After a pack the model is drawn nearer than it is, the ground is not.
        if (AfterShaders.active()) AfterShaders.nearer(1);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex3f(x - 1.25F, ground, z - 1.25F);
        GL11.glVertex3f(x - 1.25F, ground, z + 1.25F);
        GL11.glVertex3f(x + 1.25F, ground, z + 1.25F);
        GL11.glVertex3f(x + 1.25F, ground, z - 1.25F);
        GL11.glEnd();
        GlStateManager.popMatrix();
    }

    private void drawStencilSilhouette(RenderLivingEvent event, EntityPlayer player, OverlayColorResolver.Color color,
                                       float fillAlpha, float outlineAlpha) {
        OverlayColorResolver.Color outlineColor = color.darker();
        // Stencil already stores the exact outline and fill. Keep the original
        // surface depth where fog, shaders or unusual poses may need it.
        boolean resolve = RESOLVE_MASK && !GL11.glIsEnabled(GL11.GL_FOG)
                && GL11.glGetInteger(GL20.GL_CURRENT_PROGRAM) == 0
                && !player.isPlayerSleeping() && !player.isRiding() && player.deathTime == 0;
        if (resolve && !reportedResolve) {
            reportedResolve = true;
            OptimalZoneMod.log("[ATW Overlay] Resolving player colors from the stencil mask");
        }
        GL11.glEnable(GL11.GL_STENCIL_TEST);
        GlStateManager.colorMask(true, true, true, true);
        GL11.glStencilFunc(GL11.GL_EQUAL, OUTLINE_STENCIL_REF, 0xFF);
        GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_ZERO);
        GlStateManager.depthFunc(GL11.GL_ALWAYS);
        setupHiddenModelState(true, outlineColor, outlineAlpha);
        if (resolve && DualStencilResolve.draw(event, color, fillAlpha, FILL_STENCIL_REF)) return;
        if (resolve) coverStencil(event);
        else renderBasePlayerModelPass(event, player, OUTLINE_SCALE);

        GL11.glStencilFunc(GL11.GL_EQUAL, FILL_STENCIL_REF, 0xFF);
        if (resolve) {
            GlStateManager.color(color.red, color.green, color.blue, fillAlpha);
            coverStencil(event);
        } else {
            GlStateManager.colorMask(true, true, true, true);
            GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_ZERO);
            GlStateManager.depthFunc(GL11.GL_ALWAYS);
            setupHiddenModelState(true, color, fillAlpha);
            renderBasePlayerModelPass(event, player, NORMAL_SCALE);
        }
    }

    // The closed strip covers the model even when the near plane cuts through it.
    // Stencil rejects every pixel outside the silhouette and zeros each passing
    // sample immediately, so overlapping faces cannot double-blend.
    private static void coverStencil(RenderLivingEvent event) {
        float x = (float)event.getX(), y = (float)event.getY(), z = (float)event.getZ();
        float l = x - 1.25F, r = x + 1.25F, b = y - 0.4F, t = y + 2.4F;
        float n = z - 1.25F, f = z + 1.25F;
        GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
        GL11.glVertex3f(l,t,n); GL11.glVertex3f(r,t,n);
        GL11.glVertex3f(l,b,n); GL11.glVertex3f(r,b,n);
        GL11.glVertex3f(r,b,f); GL11.glVertex3f(r,t,n);
        GL11.glVertex3f(r,t,f); GL11.glVertex3f(l,t,n);
        GL11.glVertex3f(l,t,f); GL11.glVertex3f(l,b,n);
        GL11.glVertex3f(l,b,f); GL11.glVertex3f(r,b,f);
        GL11.glVertex3f(l,t,f); GL11.glVertex3f(r,t,f);
        GL11.glEnd();
    }

    private void drawDirectSilhouette(RenderLivingEvent event, EntityPlayer player, OverlayColorResolver.Color color,
                                      int depthFunc, float fillAlpha, float outlineAlpha) {
        GlStateManager.depthFunc(depthFunc);
        setupHiddenModelState(true, color.darker(), outlineAlpha);
        renderBasePlayerModelPass(event, player, OUTLINE_SCALE);
        setupHiddenModelState(true, color, fillAlpha);
        renderBasePlayerModelPass(event, player, NORMAL_SCALE);
    }

    private void setupHiddenModelState(boolean blendColor, OverlayColorResolver.Color color, float alpha) {
        GlStateManager.depthMask(false);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.enableAlpha();
        GlStateManager.disableCull();

        if (blendColor) {
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.color(color.red, color.green, color.blue, alpha);
        } else {
            GlStateManager.disableBlend();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private void renderBasePlayerModelPass(RenderLivingEvent event, EntityPlayer player, float renderScale) {
        renderBasePlayerModelPass(event, player, renderScale, false, false);
    }

    private boolean renderBasePlayerModelPass(RenderLivingEvent event, EntityPlayer player, float renderScale,
                                              boolean tryBatch, boolean observing) {
        GlStateManager.pushMatrix();
        try {
            return renderBasePlayerModel(event, player, renderScale, tryBatch, observing);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    static boolean prepareStencilBuffer() {
        if (GL11.glGetInteger(GL11.GL_STENCIL_BITS) > 0) {
            return true;
        }

        Framebuffer framebuffer = Minecraft.getMinecraft().getFramebuffer();
        if (framebuffer == null || framebuffer.depthBuffer < 0) {
            return false;
        }

        int packedDepthStencil = 0;
        try {
            packedDepthStencil = EXTFramebufferObject.glGenRenderbuffersEXT();
            EXTFramebufferObject.glBindRenderbufferEXT(EXTFramebufferObject.GL_RENDERBUFFER_EXT, packedDepthStencil);
            EXTFramebufferObject.glRenderbufferStorageEXT(
                    EXTFramebufferObject.GL_RENDERBUFFER_EXT,
                    EXTPackedDepthStencil.GL_DEPTH_STENCIL_EXT,
                    framebuffer.framebufferTextureWidth,
                    framebuffer.framebufferTextureHeight
            );

            EXTFramebufferObject.glBindFramebufferEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT, framebuffer.framebufferObject);
            EXTFramebufferObject.glFramebufferRenderbufferEXT(
                    EXTFramebufferObject.GL_FRAMEBUFFER_EXT,
                    EXTFramebufferObject.GL_DEPTH_ATTACHMENT_EXT,
                    EXTFramebufferObject.GL_RENDERBUFFER_EXT,
                    packedDepthStencil
            );
            EXTFramebufferObject.glFramebufferRenderbufferEXT(
                    EXTFramebufferObject.GL_FRAMEBUFFER_EXT,
                    EXTFramebufferObject.GL_STENCIL_ATTACHMENT_EXT,
                    EXTFramebufferObject.GL_RENDERBUFFER_EXT,
                    packedDepthStencil
            );

            if (EXTFramebufferObject.glCheckFramebufferStatusEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT) != EXTFramebufferObject.GL_FRAMEBUFFER_COMPLETE_EXT) {
                restoreDepthBuffer(framebuffer);
                EXTFramebufferObject.glDeleteRenderbuffersEXT(packedDepthStencil);
                return false;
            }

            if (framebuffer.depthBuffer != packedDepthStencil) {
                EXTFramebufferObject.glDeleteRenderbuffersEXT(framebuffer.depthBuffer);
                framebuffer.depthBuffer = packedDepthStencil;
            }

            return GL11.glGetInteger(GL11.GL_STENCIL_BITS) > 0;
        } catch (Throwable ignored) {
            if (packedDepthStencil > 0) {
                EXTFramebufferObject.glDeleteRenderbuffersEXT(packedDepthStencil);
            }
            restoreDepthBuffer(framebuffer);
            return false;
        }
    }

    private static void restoreDepthBuffer(Framebuffer framebuffer) {
        EXTFramebufferObject.glBindFramebufferEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT, framebuffer.framebufferObject);
        EXTFramebufferObject.glFramebufferRenderbufferEXT(
                EXTFramebufferObject.GL_FRAMEBUFFER_EXT,
                EXTFramebufferObject.GL_DEPTH_ATTACHMENT_EXT,
                EXTFramebufferObject.GL_RENDERBUFFER_EXT,
                framebuffer.depthBuffer
        );
        EXTFramebufferObject.glFramebufferRenderbufferEXT(
                EXTFramebufferObject.GL_FRAMEBUFFER_EXT,
                EXTFramebufferObject.GL_STENCIL_ATTACHMENT_EXT,
                EXTFramebufferObject.GL_RENDERBUFFER_EXT,
                0
        );
    }

    private boolean renderBasePlayerModel(RenderLivingEvent event, EntityPlayer player, float renderScale,
                                          boolean tryBatch, boolean observing) {
        float partialTicks = event.getPartialTicks();
        float bodyYaw = event.getRenderer().interpolateRotation(player.prevRenderYawOffset, player.renderYawOffset, partialTicks);
        float headYaw = event.getRenderer().interpolateRotation(player.prevRotationYawHead, player.rotationYawHead, partialTicks);
        float netHeadYaw = headYaw - bodyYaw;
        float headPitch = player.prevRotationPitch + (player.rotationPitch - player.prevRotationPitch) * partialTicks;
        float ageInTicks = event.getRenderer().handleRotationFloat(player, partialTicks);
        float limbSwingAmount = player.prevLimbSwingAmount + (player.limbSwingAmount - player.prevLimbSwingAmount) * partialTicks;
        float limbSwing = player.limbSwing - player.limbSwingAmount * (1.0F - partialTicks);

        if (player.isChild()) {
            limbSwing *= 3.0F;
        }

        if (limbSwingAmount > 1.0F) {
            limbSwingAmount = 1.0F;
        }

        ModelBase model = event.getRenderer().getMainModel();
        model.swingProgress = event.getRenderer().getSwingProgress(player, partialTicks);
        model.isRiding = player.isRiding();
        model.isChild = player.isChild();

        event.getRenderer().renderLivingAt(player, event.getX(), event.getY(), event.getZ());
        event.getRenderer().rotateCorpse(player, ageInTicks, bodyYaw, partialTicks);
        GlStateManager.enableRescaleNormal();
        GlStateManager.scale(-1.0F, -1.0F, 1.0F);
        event.getRenderer().preRenderCallback(player, partialTicks);
        GlStateManager.translate(0.0F, -1.5078125F, 0.0F);
        try {
            boolean candidate = tryBatch && model.getClass() == ModelPlayer.class && !model.isChild
                    && !model.isRiding && !player.isPlayerSleeping() && !player.isSpectator()
                    && !player.isInvisible() && player.deathTime == 0 && batch.available();
            boolean eligible = candidate && batch.admit((ModelPlayer)model, player);
            if (!eligible) GlStateManager.scale(renderScale, renderScale, renderScale);
            model.setLivingAnimations(player, limbSwing, limbSwingAmount, partialTicks);
            model.setRotationAngles(limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, MODEL_SCALE, player);
            if (eligible) {
                // ModelBiped.render normally invokes setRotationAngles a second time.
                model.setRotationAngles(limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, MODEL_SCALE, player);
                if (batch.draw((ModelPlayer) model, player.isSneaking(), MODEL_SCALE, OUTLINE_SCALE, FILL_STENCIL_REF)) {
                    return true;
                }
                // A rejected draw may have reached either stencil pass.
                GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
                GL11.glStencilFunc(GL11.GL_ALWAYS, OUTLINE_STENCIL_REF, 0xFF);
                GlStateManager.scale(renderScale, renderScale, renderScale);
            }
            if (observing) SkinBatch.beginObservation(model, player);
            try {
                model.render(player, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch, MODEL_SCALE);
            } finally {
                if (observing) SkinBatch.endObservation();
            }
            if (candidate && !eligible) batch.observe((ModelPlayer)model, player);
            return false;
        } finally {
            GlStateManager.disableRescaleNormal();
        }
    }

    private void cleanupTexturedChamsPass() {
        endTexturedChamsState();
        if (texturedChamsUsesStencil) {
            GL11.glStencilMask(0xFF);
            GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
        }
        clearTexturedChamsTracking();
    }

    private void endTexturedChamsState() {
        GL11.glPolygonOffset(previousPolygonOffsetFactor, previousPolygonOffsetUnits);
        if (polygonOffsetWasEnabled) {
            GL11.glEnable(GL11.GL_POLYGON_OFFSET_FILL);
        } else {
            GL11.glDisable(GL11.GL_POLYGON_OFFSET_FILL);
        }
        if (!texturedChamsUsesStencil) {
            GlStateManager.depthMask(previousDepthMask);
        }
    }

    private void clearTexturedChamsTracking() {
        texturedChamsPlayer = null;
        texturedChamsUsesStencil = false;
        polygonOffsetWasEnabled = false;
        previousPolygonOffsetFactor = 0.0F;
        previousPolygonOffsetUnits = 0.0F;
        previousDepthMask = true;
    }

    private static class RenderStateSnapshot {
        private final boolean texture2D;
        private final boolean lighting;
        private final boolean alpha;
        private final boolean cull;
        private final boolean blend;
        private final boolean stencil;
        private final boolean depthMask;
        private final int depthFunc;

        private RenderStateSnapshot(boolean texture2D, boolean lighting, boolean alpha, boolean cull, boolean blend, boolean stencil, boolean depthMask, int depthFunc) {
            this.texture2D = texture2D;
            this.lighting = lighting;
            this.alpha = alpha;
            this.cull = cull;
            this.blend = blend;
            this.stencil = stencil;
            this.depthMask = depthMask;
            this.depthFunc = depthFunc;
        }

        private static RenderStateSnapshot capture() {
            return new RenderStateSnapshot(
                    GL11.glIsEnabled(GL11.GL_TEXTURE_2D),
                    GL11.glIsEnabled(GL11.GL_LIGHTING),
                    GL11.glIsEnabled(GL11.GL_ALPHA_TEST),
                    GL11.glIsEnabled(GL11.GL_CULL_FACE),
                    GL11.glIsEnabled(GL11.GL_BLEND),
                    GL11.glIsEnabled(GL11.GL_STENCIL_TEST),
                    GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK),
                    GL11.glGetInteger(GL11.GL_DEPTH_FUNC)
            );
        }

        private void restore() {
            restoreTexture2D(texture2D);
            restoreLighting(lighting);
            restoreAlpha(alpha);
            restoreCull(cull);
            restoreBlend(blend);
            restoreStencil(stencil);
            GlStateManager.colorMask(true, true, true, true);
            GlStateManager.depthMask(depthMask);
            GlStateManager.depthFunc(depthFunc);
            GL11.glStencilMask(0xFF);
            GL11.glStencilFunc(GL11.GL_ALWAYS, 0, 0xFF);
            GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_KEEP);
        }

        private static void restoreTexture2D(boolean enabled) {
            if (enabled) {
                GlStateManager.enableTexture2D();
            } else {
                GlStateManager.disableTexture2D();
            }
        }

        private static void restoreLighting(boolean enabled) {
            if (enabled) {
                GlStateManager.enableLighting();
            } else {
                GlStateManager.disableLighting();
            }
        }

        private static void restoreAlpha(boolean enabled) {
            if (enabled) {
                GlStateManager.enableAlpha();
            } else {
                GlStateManager.disableAlpha();
            }
        }

        private static void restoreCull(boolean enabled) {
            if (enabled) {
                GlStateManager.enableCull();
            } else {
                GlStateManager.disableCull();
            }
        }

        private static void restoreBlend(boolean enabled) {
            if (enabled) {
                GlStateManager.enableBlend();
            } else {
                GlStateManager.disableBlend();
            }
        }

        private static void restoreStencil(boolean enabled) {
            if (enabled) {
                GL11.glEnable(GL11.GL_STENCIL_TEST);
            } else {
                GL11.glDisable(GL11.GL_STENCIL_TEST);
            }
        }
    }
}
