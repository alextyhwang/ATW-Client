package com.atw.optimalzone.crowd;

import com.atw.fast.Handed;
import com.atw.fast.crowd.*;
import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.render.RenderOptions;
import com.atw.optimalzone.render.StencilSetup;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureMap;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

/**
 * The same crowd for our Metal library ({@link Handed}): one call for shapes, bodies, armor, shine and things in hands, one for names, in the order {@link GlBoxes}, {@link GlThings}
 * and {@link Labels} draw them. Each says false when it has drawn nothing; then those three do it. Only for what a frame usually has: whole bodies behind walls and what lies in
 * front of everything stay with OpenGL.
 */
public final class Direct {
    /** Can change at any time, for comparisons. */
    public static boolean on = RenderOptions.CROWD_DIRECT, solid = true;
    private static final Handed HAND = new Handed();
    private static int[] recipes;
    private static boolean told;
    /** Where the records of each kind of thing lie. */
    private static int[] places = new int[32];

    private Direct() {}

    /** Asks for the ways of drawing, so that they are there when somebody needs them. */
    static void prepare() {
        if (recipes == null && RenderOptions.CROWD_DIRECT) recipes = CrowdMetal.recipes();
    }

    private static boolean can() {
        if (!on || recipes == null) return false;
        for (int recipe : recipes) if (recipe == 0) return false;
        return true;
    }

    /** Whether solid boxes are drawn in a way of their own. */
    static boolean apart() { return solid && Bodies.first && !Bodies.through && can(); }

    private static boolean send() {
        boolean drawn = HAND.send();
        if (!drawn) return false;
        // Whoever draws next finds what our OpenGL way leaves.
        GlStateManager.enableDepth();
        GlStateManager.depthMask(true);
        GlStateManager.depthFunc(515);
        GlStateManager.disableBlend();
        GlStateManager.enableCull();
        if (!told) { told = true; OptimalZoneMod.log("[ATW Overlay] The crowd goes to Metal directly"); }
        return true;
    }

    static boolean crowd() {
        Boxes fills = Bodies.fills, edges = Bodies.edges, bodies = Bodies.bodies, shines = Bodies.shines;
        Things things = GlThings.things;
        if (!can() || !Bodies.first || Bodies.through || fills.count() > 0 && !StencilSetup.ready()) return false;
        HAND.begin();
        int light = light();
        if (fills.count() > 0) {
            int inner = HAND.put(fills.bytes()), outer = HAND.put(edges.bytes());
            HAND.clearStencil();
            for (int recipe = CrowdMetal.SHAPE; recipe <= (Bodies.gaps ? CrowdMetal.GAP : CrowdMetal.SHAPE); recipe++) {
                shapes(recipe, fills, inner).texture(0, light);
                if (edges.count() > 0) shapes(recipe, edges, outer).texture(0, light);
            }
        }
        Boxes closed = Bodies.closed;
        if (closed.count() > 0) HAND.draw(recipes[CrowdMetal.CLOSED], Handed.QUADS, 12, 0, closed.count()).records(0, HAND.put(closed.bytes()))
                .with(HAND.parameters(CrowdMetal.body(Bodies.flash, 0, 0, 0, GlBoxes.size()))).texture(0, GlBoxes.picture()).texture(1, light);
        if (bodies.count() > 0) boxes(CrowdMetal.BODY, bodies, HAND.put(bodies.bytes())).with(HAND.parameters(CrowdMetal.body(Bodies.flash, 0, 0, 0, GlBoxes.size()))).texture(0, GlBoxes.picture()).texture(1, light);
        if (shines.count() > 0) {
            int at = HAND.put(shines.bytes()), picture = Game.texture(Game.SHINE);
            for (int i = 0; i < 2; i++) {
                double turn = Math.toRadians(30 - i * 60);
                boxes(CrowdMetal.SHINE, shines, at).with(HAND.parameters(CrowdMetal.body(Bodies.flash, (float) Math.cos(turn), (float) Math.sin(turn), (0.001F + i * 0.003F) * 20, 1))).texture(0, picture).texture(1, light);
            }
        }
        if (things.count() > 0) {
            int corners = GlThings.meshes(), blocks = Game.texture(TextureMap.locationBlocksTexture), ways = 0;
            java.nio.ByteBuffer records = things.records();
            if (places.length < things.models()) places = new int[things.models() * 2];
            for (int model = 0, from = 0; model < things.models(); model++) {
                int many = things.many(model);
                if (many == 0) continue;
                records.limit(from + many * Things.STRIDE).position(from);
                from = records.limit();
                places[model] = HAND.put(records);
                ways |= things.ways(model);
                thing(CrowdMetal.THING, things, model, corners).hard(0, blocks).texture(1, light);
            }
            for (int way = 0; way < GlThings.WAYS; way++) if ((ways & 1 << way) != 0) {
                double turn = Math.toRadians(GlThings.turn(way));
                int moved = HAND.parameters(CrowdMetal.shine((float) Math.cos(turn), (float) Math.sin(turn), GlThings.way(way))), picture = Game.texture(Game.SHINE);
                for (int model = 0; model < things.models(); model++) {
                    if (things.many(model) == 0 || (things.ways(model) & 1 << way) == 0) continue;
                    int color = things.shine(model), tint = HAND.room(16, 16);
                    for (int i = 0; i < 4; i++) HAND.records().putFloat(tint + i * 4, (color >>> i * 8 & 255) / 255F);
                    thing(CrowdMetal.THING_SHINE, things, model, corners).records(2, tint).with(moved).texture(0, picture).texture(1, light);
                }
            }
        }
        return send();
    }

    private static Handed shapes(int recipe, Boxes boxes, int at) { return HAND.draw(recipes[recipe], Handed.STRIP, CrowdMetal.STRIP_CORNERS, 0, boxes.count()).records(0, at); }

    private static Handed boxes(int recipe, Boxes boxes, int at) { return HAND.draw(recipes[recipe], Handed.QUADS, Shape.CORNERS, 0, boxes.count()).records(0, at); }

    private static Handed thing(int recipe, Things things, int model, int corners) {
        return HAND.draw(recipes[recipe], Handed.QUADS, things.corners(model), things.first(model), things.many(model)).buffer(0, corners, 0).records(1, places[model]);
    }

    /** at holds the places, four numbers for each label. */
    static boolean names(float[] at, int labels, float[] right, float[] down) {
        if (!can()) return false;
        HAND.begin();
        int light = light(), places = HAND.room(labels * 16, 16), parameters = HAND.parameters(CrowdMetal.names(right, down, labels));
        java.nio.FloatBuffer to = HAND.records().asFloatBuffer();
        to.position(places / 4);
        to.put(at, 0, labels * 4);
        for (int pass = CrowdMetal.NAME_FAINT; pass <= CrowdMetal.NAME; pass++) for (int page : Names.PAGES) {
            int quads = Names.bank(page).quads(), recipe = page == Quads.PLATES ? CrowdMetal.PLATE : pass;
            if (quads > 0 && (recipe != CrowdMetal.PLATE || pass == CrowdMetal.NAME_FAINT)) HAND.draw(recipes[recipe], Handed.QUADS, quads * 4, 0, 1).buffer(0, Labels.buffer(page), 0).records(1, places).with(parameters).texture(0, Game.texture(Game.letters(page))).texture(1, light);
        }
        return send();
    }

    private static int light() {
        GL13.glActiveTexture(GL13.GL_TEXTURE1);
        int light = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        return light;
    }
}
