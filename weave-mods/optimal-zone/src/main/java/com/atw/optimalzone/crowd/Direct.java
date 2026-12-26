package com.atw.optimalzone.crowd;

import com.atw.fast.Handed;
import com.atw.fast.crowd.*;
import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.render.RenderOptions;
import com.atw.optimalzone.render.StencilSetup;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureMap;
import org.lwjgl.opengl.ContextCapabilities;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GLContext;

/**
 * The same crowd for our Metal library ({@link Handed}): one call for shapes, bodies, armor, shine and things in hands, one for names, in the order {@link GlBoxes}, {@link GlThings}
 * and {@link Labels} draw them. Each says false when it has drawn nothing; then those three do it. Only for what a frame usually has: whole bodies behind walls and what lies in
 * front of everything stay with OpenGL.
 */
public final class Direct {
    /** Can change at any time, for comparisons. */
    public static boolean on = RenderOptions.CROWD_DIRECT, solid = true, sides = true, people = RenderOptions.CROWD_PEOPLE;
    private static final Handed HAND = new Handed();
    private static int[] recipes, group;
    /** What people consist of, as long as nothing changes. */
    private static int still, room;
    private static ContextCapabilities context;
    private static long refused;
    private static boolean told;
    /** Where the records of each kind of thing lie. */
    private static int[] places = new int[32];

    private Direct() {}

    /** Asks for the ways of drawing, so that they are there when somebody needs them. */
    static void prepare() {
        if (recipes == null && RenderOptions.CROWD_DIRECT) recipes = CrowdMetal.recipes();
        if (group == null && RenderOptions.CROWD_PEOPLE) group = CrowdMetal.people();
    }

    private static boolean can() {
        if (!on || recipes == null) return false;
        for (int recipe : recipes) if (recipe == 0) return false;
        return true;
    }

    /** Whether solid boxes are drawn in a way of their own. */
    static boolean apart() { return solid && Bodies.first && !Bodies.through && can(); }

    /** Whether the graphics chip can work out how people stand. After a no, a second later again. */
    static boolean people() {
        if (!people || group == null || !can() || refused != 0 && System.nanoTime() - refused < 1_000_000_000L) return false;
        for (int recipe : group) if (recipe == 0) return false;
        return true;
    }

    static void refused() { refused = System.nanoTime(); }

    /** The buffer of what stays, with the latest changes. */
    private static int still(People all) {
        ContextCapabilities now = GLContext.getCapabilities();
        java.nio.ByteBuffer changes = all.changes();
        if (context == now && room == all.size() && !changes.hasRemaining()) return still;
        if (context != now) { context = now; still = room = 0; }
        if (still == 0) still = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, still);
        if (room != all.size()) {
            room = all.size();
            GL15.glBufferData(GL15.GL_ARRAY_BUFFER, room, GL15.GL_DYNAMIC_DRAW);
            GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, 0, all.all());
        } else GL15.glBufferSubData(GL15.GL_ARRAY_BUFFER, all.from(), changes);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        all.sent();
        return still;
    }

    private static int persons, parts;

    private static int ints(int bytes, java.util.function.Consumer<java.nio.IntBuffer> write) {
        int at = HAND.room(bytes, 16);
        java.nio.IntBuffer to = HAND.records().asIntBuffer();
        to.position(at / 4);
        write.accept(to);
        return at;
    }

    private static int list(People.Pairs pairs) { return ints(pairs.count() * 4, pairs::write); }

    private static Handed person(int recipe, int kind, int corners, People.Pairs pairs, int list) {
        return HAND.draw(group[recipe], kind, corners, 0, pairs.count()).buffer(0, still, 0).records(1, persons).records(2, parts).records(3, list);
    }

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
        People all = Bodies.people;
        boolean some = all.count() > 0, shaped = fills.count() + all.shape.count() > 0;
        if (!can() || !Bodies.first || Bodies.through || shaped && !StencilSetup.ready()) return false;
        HAND.begin();
        int light = light(), picture = GlBoxes.picture();
        if (some) {
            still(all);
            persons = ints(all.count() * People.PERSON, all::persons);
            parts = HAND.room(all.parts() * People.PART, 16);
            java.nio.FloatBuffer to = HAND.records().asFloatBuffer();
            to.position(parts / 4);
            all.parts(to);
        }
        if (shaped) {
            int inner = fills.count() > 0 ? HAND.put(fills.bytes()) : 0, outer = edges.count() > 0 ? HAND.put(edges.bytes()) : 0;
            boolean theirs = all.shape.count() > 0;
            int list = theirs ? list(all.shape) : 0, same = theirs ? HAND.parameters(CrowdMetal.grown(1, false)) : 0, grown = theirs ? HAND.parameters(CrowdMetal.grown(Bodies.GROWN, true)) : 0;
            HAND.clearStencil();
            for (int gap = 0; gap <= (Bodies.gaps ? 1 : 0); gap++) {
                if (fills.count() > 0) shapes(CrowdMetal.SHAPE + gap, fills, inner).texture(0, light);
                if (theirs) person(CrowdMetal.P_SHAPE + gap, Handed.STRIP, CrowdMetal.STRIP_CORNERS, all.shape, list).with(same).texture(0, light);
                if (edges.count() > 0) shapes(CrowdMetal.SHAPE + gap, edges, outer).texture(0, light);
                if (theirs) person(CrowdMetal.P_SHAPE + gap, Handed.STRIP, CrowdMetal.STRIP_CORNERS, all.shape, list).with(grown).texture(0, light);
            }
        }
        Boxes closed = Bodies.closed;
        int look = HAND.parameters(CrowdMetal.body(Bodies.flash, 0, 0, 0, GlBoxes.size()));
        if (closed.count() > 0) HAND.draw(recipes[CrowdMetal.CLOSED], Handed.QUADS, 12, 0, closed.count()).records(0, HAND.put(closed.bytes())).with(look).texture(0, picture).texture(1, light);
        if (all.solid.count() > 0) person(CrowdMetal.P_CLOSED, Handed.QUADS, 12, all.solid, list(all.solid)).with(look).texture(0, picture).texture(1, light);
        if (all.sides.count() > 0) person(CrowdMetal.P_SIDES, Handed.QUADS, Shape.CORNERS, all.sides, list(all.sides)).with(look).texture(0, picture).texture(1, light);
        if (bodies.count() > 0) boxes(CrowdMetal.BODY, bodies, HAND.put(bodies.bytes())).with(look).texture(0, picture).texture(1, light);
        if (all.open.count() > 0) person(CrowdMetal.P_BODY, Handed.QUADS, Shape.CORNERS, all.open, list(all.open)).with(HAND.parameters(CrowdMetal.people(Bodies.flash, apart() && sides, GlBoxes.size()))).texture(0, picture).texture(1, light);
        if (shines.count() + all.shines.count() > 0) {
            int at = shines.count() > 0 ? HAND.put(shines.bytes()) : 0, list = all.shines.count() > 0 ? list(all.shines) : 0, shine = Game.texture(Game.SHINE);
            for (int i = 0; i < 2; i++) {
                double turn = Math.toRadians(30 - i * 60);
                int way = HAND.parameters(CrowdMetal.body(Bodies.flash, (float) Math.cos(turn), (float) Math.sin(turn), (0.001F + i * 0.003F) * 20, 1));
                if (shines.count() > 0) boxes(CrowdMetal.SHINE, shines, at).with(way).texture(0, shine).texture(1, light);
                if (all.shines.count() > 0) person(CrowdMetal.P_SHINE, Handed.QUADS, Shape.CORNERS, all.shines, list).with(way).texture(0, shine).texture(1, light);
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
                int moved = HAND.parameters(CrowdMetal.shine((float) Math.cos(turn), (float) Math.sin(turn), GlThings.way(way))), shine = Game.texture(Game.SHINE);
                for (int model = 0; model < things.models(); model++) {
                    if (things.many(model) == 0 || (things.ways(model) & 1 << way) == 0) continue;
                    int color = things.shine(model), tint = HAND.room(16, 16);
                    for (int i = 0; i < 4; i++) HAND.records().putFloat(tint + i * 4, (color >>> i * 8 & 255) / 255F);
                    thing(CrowdMetal.THING_SHINE, things, model, corners).records(2, tint).with(moved).texture(0, shine).texture(1, light);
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
