package com.atw.levelhead.render;

import com.atw.levelhead.ATWLevelHead;
import com.atw.levelhead.data.LevelTag;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.potion.Potion;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Team;
import net.weavemc.api.event.RenderLivingEvent;
import org.lwjgl.opengl.GL11;

public class AboveHeadRenderer {
    private static final int HEADER_COLOR = 0x55FFFF;
    private static final int FOOTER_COLOR = 0xFFFF55;
    private static final int NICKED_COLOR = 0xFF5555;

    private static final long KEPT = 50_000_000L, NAMED = 500_000_000L;

    private final ATWLevelHead mod;
    private boolean broken;
    private final Map<EntityPlayer, Known> tags = new WeakHashMap<>();

    public AboveHeadRenderer(ATWLevelHead mod) {
        this.mod = mod;
    }

    public void render(RenderLivingEvent.Post event) {
        if (!mod.isHypixel() || Minecraft.getMinecraft().gameSettings.hideGUI) {
            return;
        }

        EntityLivingBase entity = event.getEntity();
        if (!(entity instanceof EntityPlayer)) {
            return;
        }

        EntityPlayer player = (EntityPlayer) entity;
        if (player.riddenByEntity != null || player.isSneaking()) return;
        Known known = known(player);
        if (known.tag == null) return;

        double yOffset = known.lifted ? 0.62D : 0.32D;
        drawName(known.tag, player, event.getX(), event.getY() + yOffset, event.getZ());
    }

    /**
     * Asked anew every 50 ms, for each player at a moment of their own: all of it is the same in every frame. The full name costs the most, because Lunar builds it anew each
     * time: only when their team shows something else, and twice a second.
     */
    private Known known(EntityPlayer player) {
        long now = System.nanoTime();
        Known known = tags.get(player);
        if (known != null && now - known.until < 0) return known;
        if (known == null) tags.put(player, known = new Known());
        known.until = now + KEPT - Math.floorMod(now - player.getEntityId() * 7_919_000L, KEPT);
        known.tag = null;
        if (!shouldRender(player)) return known;
        Minecraft mc = Minecraft.getMinecraft();
        known.lifted = player.worldObj != null && player.worldObj.getScoreboard().getObjectiveInDisplaySlot(2) != null && player.getDistanceSqToEntity(mc.thePlayer) < 100.0D;
        ScorePlayerTeam team = player.getTeam() instanceof ScorePlayerTeam ? (ScorePlayerTeam) player.getTeam() : null;
        String before = team == null ? "" : team.getColorPrefix(), after = team == null ? "" : team.getColorSuffix();
        if (known.name == null || now - known.named > NAMED || !before.equals(known.before) || !after.equals(known.after)) {
            known.name = ATWLevelHead.formattedName(player);
            known.named = now;
            known.before = before;
            known.after = after;
        }
        String name = known.name;
        if (name == null || name.contains("\u00a7k") || ATWLevelHead.isHypixelNpcDisplayName(name)) return known;
        known.tag = mod.getTag(player.getUniqueID());
        if (known.tag == null) mod.queueRenderedPlayer(player, name);
        return known;
    }

    /** Overlay draws all names of a frame at once and takes our line along. It is another jar and may be missing or switched off. */
    private static MethodHandle together() {
        try {
            return MethodHandles.publicLookup().findStatic(Class.forName("com.atw.optimalzone.crowd.Names"), "level", MethodType.methodType(boolean.class, Entity.class, double.class, double.class, double.class,
                    String.class, int.class, String.class, int.class, boolean.class));
        } catch (ReflectiveOperationException | LinkageError none) { return null; }
    }

    private boolean together(LevelTag tag, EntityPlayer player, double x, double y, double z) {
        if (!Together.ASKED || broken) return false;
        try {
            boolean nicked = tag.isNicked();
            // An exact call takes the types as they stand here: a choice written inside it would count as an Object.
            String first = nicked ? tag.getText() : tag.getHeader(), second = nicked ? "" : tag.getFooter();
            return (boolean) Together.DRAW.invokeExact((Entity) player, x, y, z, first, nicked ? NICKED_COLOR : HEADER_COLOR, second, FOOTER_COLOR, mod.getConfig().isBackgroundEnabled());
        } catch (Throwable other) {
            broken = true;
            System.out.println("[ATW LevelHead] Levels one by one: " + other);
            return false;
        }
    }

    private static final class Together {
        static final MethodHandle DRAW = together();
        static final boolean ASKED = DRAW != null;
    }

    private static final class Known {
        long until, named;
        String name, before, after;
        boolean lifted;
        LevelTag tag;
    }

    private boolean shouldRender(EntityPlayer player) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null || player == mc.thePlayer || mod.isSelf(player)
                || ATWLevelHead.isHypixelNpcName(player.getName())) {
            return false;
        }
        if (player.isInvisible() || player.isInvisibleToPlayer(mc.thePlayer)) {
            return false;
        }
        if (player.isPotionActive(Potion.invisibility)) {
            return false;
        }
        if (player.getDistanceSqToEntity(mc.thePlayer) > 4096.0D) {
            return false;
        }
        return respectsTeamVisibility(player);
    }

    private boolean respectsTeamVisibility(EntityPlayer player) {
        Team team = player.getTeam();
        Team selfTeam = Minecraft.getMinecraft().thePlayer == null ? null : Minecraft.getMinecraft().thePlayer.getTeam();
        if (team == null) {
            return true;
        }

        Team.EnumVisible visible = team.getNameTagVisibility();
        if (visible == Team.EnumVisible.NEVER) {
            return false;
        }
        if (visible == Team.EnumVisible.HIDE_FOR_OTHER_TEAMS) {
            return selfTeam == null || team.isSameTeam(selfTeam);
        }
        if (visible == Team.EnumVisible.HIDE_FOR_OWN_TEAM) {
            return selfTeam == null || !team.isSameTeam(selfTeam);
        }
        return true;
    }

    private void drawName(LevelTag tag, EntityPlayer player, double x, double y, double z) {
        if (together(tag, player, x, y + player.height + 0.5F, z)) return;
        Minecraft mc = Minecraft.getMinecraft();
        FontRenderer fontRenderer = mc.fontRendererObj;
        String text = tag.getText();
        float scale = 0.016666668F * 1.6F;
        int width = fontRenderer.getStringWidth(text) / 2;

        GlStateManager.pushMatrix();
        GlStateManager.translate((float) x, (float) y + player.height + 0.5F, (float) z);
        GL11.glNormal3f(0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(-mc.getRenderManager().playerViewY, 0.0F, 1.0F, 0.0F);
        GlStateManager.rotate(mc.getRenderManager().playerViewX * (mc.gameSettings.thirdPersonView == 2 ? -1 : 1), 1.0F, 0.0F, 0.0F);
        GlStateManager.scale(-scale, -scale, scale);
        GlStateManager.disableLighting();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

        GlStateManager.depthMask(false);
        GlStateManager.disableDepth();
        if (mod.getConfig().isBackgroundEnabled()) {
            drawBackground(-width - 2, -1, width + 2, 9);
        }
        drawText(fontRenderer, tag, -width, 0x35, false);

        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        drawText(fontRenderer, tag, -width, 0xFF, true);

        GlStateManager.disableBlend();
        GlStateManager.enableLighting();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.popMatrix();
    }

    private void drawBackground(int left, int top, int right, int bottom) {
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer renderer = tessellator.getWorldRenderer();
        GlStateManager.disableTexture2D();
        renderer.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        renderer.pos(left, bottom, 0.0D).color(0.0F, 0.0F, 0.0F, 0.25F).endVertex();
        renderer.pos(right, bottom, 0.0D).color(0.0F, 0.0F, 0.0F, 0.25F).endVertex();
        renderer.pos(right, top, 0.0D).color(0.0F, 0.0F, 0.0F, 0.25F).endVertex();
        renderer.pos(left, top, 0.0D).color(0.0F, 0.0F, 0.0F, 0.25F).endVertex();
        tessellator.draw();
        GlStateManager.enableTexture2D();
    }

    private void drawText(FontRenderer fontRenderer, LevelTag tag, int x, int alpha, boolean shadow) {
        if (tag.isNicked()) {
            fontRenderer.drawString(tag.getText(), x, 0, withAlpha(NICKED_COLOR, alpha), shadow);
            return;
        }

        fontRenderer.drawString(tag.getHeader(), x, 0, withAlpha(HEADER_COLOR, alpha), shadow);
        fontRenderer.drawString(tag.getFooter(), x + fontRenderer.getStringWidth(tag.getHeader()), 0, withAlpha(FOOTER_COLOR, alpha), shadow);
    }

    private int withAlpha(int rgb, int alpha) {
        return (alpha << 24) | (rgb & 0xFFFFFF);
    }
}
