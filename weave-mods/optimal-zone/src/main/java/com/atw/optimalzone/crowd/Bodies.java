package com.atw.optimalzone.crowd;

import com.atw.fast.crowd.*;
import com.atw.optimalzone.OptimalZoneMod;
import com.atw.optimalzone.OverlayPlayerClassifier;
import com.atw.optimalzone.render.OverlayColorResolver;
import com.atw.optimalzone.render.AfterShaders;
import com.atw.optimalzone.render.RenderOptions;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.model.*;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.entity.layers.*;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Items;
import net.minecraft.item.ItemArmor;
import net.minecraft.item.ItemStack;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumWorldBlockLayer;
import net.minecraft.util.IntHashMap;
import net.minecraft.util.ResourceLocation;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.RenderLivingEvent;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;

import java.nio.FloatBuffer;
import java.util.*;

/**
 * Players and armor stands, their armor and their outlines, in a handful of draws for all of them. What someone consists of (parts, textures, colors) is written down
 * whenever something about them changes, and after one to four seconds in any case, by letting the game's own code draw them with its end cut off. Each frame the game's model still says how
 * they stand; we only make the matrices. Whoever has anything unusual about them is drawn by the game as before, and so are single layers such as things in hands.
 */
public final class Bodies {
    /** The switch. Can change at any time. */
    public static boolean on = RenderOptions.CROWD_BODIES;
    /** Without this, whoever has an outline is drawn in the old way as long as the overlay shows one for them. */
    public static boolean outlines = RenderOptions.CROWD_OUTLINES;
    /** How somebody behind a wall is shown: with all they wear, as one flat shape in their team's color, or only its edge. */
    public static final int FULL = 0, FLAT = 1, EDGE_ONLY = 2;
    public static int walls = FLAT;
    /** Leaves out everything but the shape of those who are wholly hidden. Only a test turns it off. */
    public static boolean skip = true;
    private static final long LOOKED = 100_000_000L, SURE = 400_000_000L;
    private static final long TICK = 50_000_000L;
    private static final double MARGIN = 0.6, STEP = 0.6;
    /** Without this, shapes behind walls come after the bodies, with a copy of the world's depth. */
    public static boolean early = RenderOptions.CROWD_EARLY;
    /** Whether it is so in this frame, and whether somebody is nothing but a shape. */
    static boolean first, gaps;
    /** Without this, worn heads and shining things are drawn by the game. */
    public static boolean heads = RenderOptions.CROWD_HEADS;
    private static boolean headed = heads;
    /** Without this, everybody is written down once a second. */
    public static boolean calm = RenderOptions.CROWD_CALM;
    private static final long LONGEST = 4_000_000_000L, LOOK = 100_000_000L;
    private static final long FRESH = 1_000_000_000L, GONE = 3_000_000_000L;
    private static final float PIXEL = 0.0625F, LIFT = 1.5078125F, FILL = 0.44F, EDGE = 0.72F, UNSEEN_FILL = 0.52F, UNSEEN_EDGE = 0.88F, SHAPE = 0.6F;

    static final float GROWN = 1.07F;

    static final class Piece {
        /** The arms and legs meet the body and each other in one plane. The game draws right ones before left ones. */
        int turn;
        int pose, texels, color;
        Shape shape;
        Atlas.Slot slot;
        /** Closed: solid all round, so from outside its far sides are never seen. */
        boolean flash, solid, shine, closed;
        /** Of its six sides those without a hole, and those with one. */
        int solidSides, openSides = 63;
        boolean same(Piece p) { return turn == p.turn && pose == p.pose && texels == p.texels && color == p.color && shape == p.shape && slot == p.slot && flash == p.flash && solid == p.solid && shine == p.shine && closed == p.closed && solidSides == p.solidSides && openSides == p.openSides; }
    }

    static final class Rig {
        final int id;
        EntityLivingBase who;
        RendererLivingEntity<EntityLivingBase> render;
        ModelBiped model;
        ModelRenderer[] bones;
        long read, seen;
        /** How long this stays good while nobody sees a sign of change: longer each time nothing was new. */
        long fresh = FRESH;
        boolean refused, away, real, unseen, sneaks, uses, hidden, fan;
        int arrows;
        ResourceLocation cape;
        Names.Tag tag;
        final Packed.Place place = new Packed.Place();
        /** Where the graphics chip finds what they consist of, and how many parts of the model it asks for. */
        final People.Place still = new People.Place();
        int limbs;
        boolean shaped;
        long looked;
        /** The visible ground under them in the world, and until when that holds. */
        double top;
        long topped;
        double seenX, seenY, seenZ, eyeX, eyeY, eyeZ;
        float scale, yaw;
        byte flags;
        int left, right;
        /** Which parts of the skin's outer layer are flat, a bit each. The others Lunar draws raised. */
        int outer;
        boolean aims;
        ResourceLocation skin;
        final ItemStack[] things = new ItemStack[5];
        Piece[] pieces = {};
        /** For each matrix: the part of the main model, and how far its hanging point lies from that part's. */
        int[] parts = {};
        float[] moved = {};
        LayerRenderer<EntityLivingBase>[] rest;
        /** The model in the hand, or -1, and how it lies there. */
        int thing = -1, hat = -1;
        final float[] grip = new float[Pose.SIZE], brim = new float[Pose.SIZE];
        /** A head that is worn: matrices from the wearer's head to its boxes. They come after those of the parts. */
        float[] heads = {};
        Rig(int id) { this.id = id; }
    }

    /** A layer the game draws itself, once the bodies stand. */
    private static final class Later {
        Rig rig;
        double x, y, z;
        float partial, body, swing, amount, age, head, pitch;
        int block, sky;
        boolean through, sneak, whole, front;
    }

    private static final IntHashMap<Rig> RIGS = new IntHashMap<>();
    private static final ArrayList<Rig> ALL = new ArrayList<>();
    static final Boxes bodies = new Boxes(2048), fills = new Boxes(512), edges = new Boxes(512), frontFills = new Boxes(64), frontEdges = new Boxes(64), frontBodies = new Boxes(128), frontShines = new Boxes(64), shines = new Boxes(256);
    /** The solid boxes, apart only where that saves work. */
    static final Boxes closed = new Boxes(1024);
    /** Those whose poses the graphics chip works out, and whether that goes in this frame. */
    static final People people = new People();
    private static boolean quick, full;
    static boolean through;
    /** What the invisible carry comes a second time, over their shapes. */
    private static final class Held { int model, state; float[] grip; final float[] hand = new float[Pose.SIZE]; }
    private static final ArrayList<Held> HELD = new ArrayList<>();
    private static int helds;
    private static final ArrayList<Later> LATER = new ArrayList<>();
    private static int laters;
    private static long now, last;
    private static double budget, turns;
    private static boolean open, writing, taking, reported, packed, shadow, marking;
    /** With a shader pack too. */
    public static boolean packs = RenderOptions.CROWD_PACKS;
    private static Object world;
    private static final float[] stand = new float[Pose.SIZE];
    private static float[] poses = new float[Pose.SIZE * 16];
    private static final IdentityHashMap<ModelRenderer, Shape[]> SHAPES = new IdentityHashMap<>();
    private static final FloatBuffer numbers = BufferUtils.createFloatBuffer(16);
    static final float[] flash = {1, 0, 0, 0.3F};
    private static long flashed;
    static OptimalZoneMod mod;

    // What is being written down.
    private static final ArrayList<Piece> found = new ArrayList<>();
    private static final ArrayList<float[]> hung = new ArrayList<>();
    private static ModelRenderer[] main;
    private static boolean broken, flashing;
    /** {@link Rig#outer} at the moment the body was drawn: afterwards Lunar changes it again. */
    private static int worn;

    private Bodies() {}

    static void begin() {
        open = false;
        boolean fine = GlBoxes.possible();
        // With a shader pack the same people, but as finished corners for the pack's own programs.
        packed = packs && Game.shaders() && Packed.possible() && PackCrowd.ready();
        shadow = packed && AfterShaders.shadowMap();
        if (!on || !fine && !packed || Game.custom()) return;
        now = System.nanoTime();
        Object where = Minecraft.getMinecraft().theWorld;
        if (world != where) { clear(); world = where; }
        if (headed != heads) { headed = heads; restart(); }
        budget = Names.share(budget, ALL.size(), now - last, FRESH);
        turns = Names.share(turns, ALL.size(), now - last, LOOK);
        last = now;
        empty();
        if (full) { full = false; people.clear(); }
        first = early && walls != FULL;
        quick = first && !packed && (Direct.people() || GlBoxes.people());
        laters = 0;
        if (packed) Packed.begin(shadow);
        // Whole people behind walls are drawn after a pack in the old way, one by one.
        marking = packed && !shadow && first && outlines;
        open = true;
    }

    private static void empty() {
        bodies.clear();
        closed.clear();
        fills.clear();
        edges.clear();
        shines.clear();
        people.begin();
        GlThings.things.begin();
        frontFills.clear();
        frontEdges.clear();
        frontBodies.clear();
        frontShines.clear();
        helds = 0;
        through = gaps = false;
    }

    static void clear() {
        for (Rig rig : ALL) RIGS.removeObject(rig.id);
        ALL.clear();
        HELD.clear();
        LATER.clear();
        helds = laters = 0;
        people.clear();
        GlThings.things.clear();
    }

    /** All textures got new places. */
    static void restart() { for (Rig rig : ALL) rig.read = 0; }

    /** What the game stores in a display list meanwhile has to get there. */
    public static boolean writing() { return writing && GL11.glGetInteger(GL11.GL_LIST_INDEX) == 0; }
    /** While true, our other outline code leaves the living thing of an event to us. */
    public static boolean taking() { return taking; }
    /** The bodies of this frame are not drawn yet. */
    static boolean waiting() { return open; }

    /** In place of the call that draws an entity. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void draw(Render render, Entity who, double x, double y, double z, float yaw, float partial) {
        if (!open || writing || !(who instanceof EntityOtherPlayerMP && render.getClass() == RenderPlayer.class || who.getClass() == EntityArmorStand.class && render.getClass() == ArmorStandRenderer.class)
                || !timed((RendererLivingEntity<EntityLivingBase>) render, (EntityLivingBase) who, x, y, z, yaw, partial)) render.doRender(who, x, y, z, yaw, partial);
    }

    private static boolean timed(RendererLivingEntity<EntityLivingBase> render, EntityLivingBase who, double x, double y, double z, float yaw, float partial) {
        Clock.in(Clock.TAKE);
        boolean taken = take(render, who, x, y, z, yaw, partial);
        Clock.out(Clock.TAKE);
        return taken;
    }

    private static boolean take(RendererLivingEntity<EntityLivingBase> render, EntityLivingBase who, double x, double y, double z, float yaw, float partial) {
        if (who.ridingEntity != null || who.deathTime > 0 || render.renderOutlines || who instanceof EntityPlayer && (who.isPlayerSleeping() || ((EntityPlayer) who).isSpectator())) return false;
        Rig rig = RIGS.lookup(who.getEntityId());
        if (rig == null) {
            rig = new Rig(who.getEntityId());
            RIGS.addKey(rig.id, rig);
            ALL.add(rig);
        }
        rig.seen = now;
        rig.yaw = yaw;
        Clock.in(Clock.CHANGED);
        boolean changed = rig.who != who || rig.render != render || rig.read == 0 || changed(rig, who);
        Clock.out(Clock.CHANGED);
        // Somebody is only read while the picture is drawn: OptiFine leaves out in the shadow map what shines.
        if (shadow && changed) return false;
        if (changed || !shadow && now - rig.read > rig.fresh && budget >= 1) {
            Packed.forget(rig.place);
            if (changed) { Clock.count(Clock.SIGNS); rig.fresh = FRESH; } else budget--;
            Piece[] pieces = rig.pieces;
            LayerRenderer<EntityLivingBase>[] rest = rig.rest;
            int thing = rig.thing, hat = rig.hat;
            int[] parts = rig.parts;
            float[] moved = rig.moved;
            ModelRenderer[] bones = rig.bones;
            rig.who = who;
            rig.render = render;
            rig.read = now;
            boolean slots = GlBoxes.crowded();
            Clock.in(Clock.BODY_ASK);
            rig.refused = !write(rig, partial, x, y, z);
            Clock.out(Clock.BODY_ASK);
            if (!same(pieces, rig.pieces) || !Arrays.equals(parts, rig.parts) || !Arrays.equals(moved, rig.moved) || bones == null || bones[0] != rig.bones[0] || rig.shaped != rig.real) People.forget(rig.still);
            if (!changed) rig.fresh = calm && !rig.refused && rig.heads.length == 0 && thing == rig.thing && hat == rig.hat && Arrays.equals(rest, rig.rest) && same(pieces, rig.pieces) ? Math.min(LONGEST, rig.fresh * 2) : FRESH;
            if (!slots && GlBoxes.crowded()) { restart(); return false; }
        }
        if (rig.refused || !outlines && rig.real && (rig.unseen ? mod.shouldRenderInvisOverlay() : mod.shouldRenderChams())) return false;
        if (rig.away) return true;
        // The game lowers a sneaking player here, before anything else about them: name, outline and events go along.
        if (rig.sneaks && who instanceof EntityPlayer) y -= 0.125;
        taking = !packed || marking;
        try {
            RenderLivingEvent before = new RenderLivingEvent.Pre(render, who, x, y, z, partial);
            EventBus.postEvent(before);
            if (before.isCancelled()) return true;
            if (laters == LATER.size()) LATER.add(new Later());
            Later l = LATER.get(laters++);
            l.rig = rig; l.x = x; l.y = y; l.z = z; l.partial = partial; l.block = Game.light(true); l.sky = Game.light(false); l.through = false; l.whole = true;
            l.sneak = rig.sneaks && who instanceof EntityPlayer;
            if (draws(rig)) build(rig, l);
        } finally { taking = false; }
        return true;
    }

    private static boolean same(Piece[] a, Piece[] b) {
        if (a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) if (!a[i].same(b[i])) return false;
        return true;
    }

    private static int outer(ModelRenderer[] bones) {
        int flat = 0;
        for (int i = 0; i < 6; i++) if (bones[6 + i].showModel && !bones[6 + i].isHidden) flat |= 1 << i;
        return flat;
    }

    /** What costs too much for every frame, ten times a second: raised skins become flat with distance, Lunar learns of somebody's cloak, teams change. */
    private static void look(Rig rig) {
        if (!(rig.who instanceof AbstractClientPlayer player) || rig.read == 0) return;
        if (rig.real != OverlayPlayerClassifier.shouldTreatAsRealPlayer(player) || rig.fan != Lunar.known(player) || rig.cape != player.getLocationCape() || rig.arrows != player.getArrowCountInEntity()) { if (Clock.ON) Clock.said = rig.real + " " + rig.fan + " " + rig.cape + " " + rig.arrows + " now " + Lunar.known(player) + player.getLocationCape() + player.getArrowCountInEntity(); again(rig); }
        if (rig.refused || rig.away || rig.unseen || rig.bones == null) return;
        ((RenderPlayer) (Object) rig.render).setModelVisibilities(player);
        Lunar.body(rig.model, player, 0, 0, 0, 0, 0, PIXEL);
        if (outer(rig.bones) != rig.outer) { Clock.count(Clock.OUTER); if (Clock.ON) Clock.said = outer(rig.bones) + " was " + rig.outer; again(rig); }
    }

    private static void again(Rig rig) { rig.read = 0; Clock.count(Clock.LOOKS); }

    /** Cheap signs that somebody has to be written down anew at once. */
    private static boolean changed(Rig rig, EntityLivingBase who) {
        if (rig.flags != who.getDataWatcher().getWatchableObjectByte(0)) return true;
        for (int i = 0; i < 5; i++) if (rig.things[i] != who.getEquipmentInSlot(i)) return true;
        return who instanceof AbstractClientPlayer player && (rig.skin != player.getLocationSkin() || rig.uses != player.getItemInUseCount() > 0);
    }

    private static float between(float from, float to, float partial) {
        float way = to - from;
        while (way < -180) way += 360;
        while (way >= 180) way -= 360;
        return from + partial * way;
    }

    private static void pose(Rig rig, float swing, float amount, float age, float head, float pitch, float partial) {
        ModelBiped model = rig.model;
        model.swingProgress = rig.who.getSwingProgress(partial);
        model.isRiding = model.isChild = false;
        model.heldItemLeft = rig.left;
        model.heldItemRight = rig.right;
        model.aimedBow = rig.aims;
        model.isSneak = rig.sneaks && rig.who instanceof EntityPlayer;
        model.setLivingAnimations(rig.who, swing, amount, partial);
        model.setRotationAngles(swing, amount, age, head, pitch, PIXEL, rig.who);
    }

    private static final BlockPos.MutableBlockPos place = new BlockPos.MutableBlockPos();
    private static final Sight.Blocks BLOCKS = (x, y, z) -> {
        net.minecraft.world.World in = Minecraft.getMinecraft().theWorld;
        return y >= 0 && y < 256 && in.getBlockState(place.set(x, y, z)).getBlock().isOpaqueCube();
    };

    /**
     * Whoever is hidden stays so for a while: asked again when they moved, when the eye moved, or after 0.4 s, for each at a moment of their own. A yes that came too old
     * does no harm, the shape is there in any gap.
     */
    private static boolean hidden(Rig rig, double x, double y, double z) {
        Minecraft game = Minecraft.getMinecraft();
        // The camera can stand behind the player or in front of them.
        if (game.gameSettings.thirdPersonView != 0) return false;
        RenderManager view = game.getRenderManager();
        double ex = view.viewerPosX, ey = view.viewerPosY + game.getRenderViewEntity().getEyeHeight(), ez = view.viewerPosZ;
        double px = view.viewerPosX + x, py = view.viewerPosY + y, pz = view.viewerPosZ + z;
        boolean late = now - rig.looked >= 0;
        if (!late && (!rig.hidden || near(px - rig.seenX, py - rig.seenY, pz - rig.seenZ, 0.4) && near(ex - rig.eyeX, ey - rig.eyeY, ez - rig.eyeZ, 0.3))) return rig.hidden;
        Clock.in(Clock.HIDDEN);
        rig.hidden = Sight.hidden(BLOCKS, ex, ey, ez, px, py, pz, 2, 0.8, MARGIN);
        Clock.out(Clock.HIDDEN);
        long rest = rig.hidden ? SURE : LOOKED;
        rig.looked = now + rest / 2 + Math.floorMod(now / 1000 + rig.id * 7_919L, rest / 2);
        rig.seenX = px; rig.seenY = py; rig.seenZ = pz;
        rig.eyeX = ex; rig.eyeY = ey; rig.eyeZ = ez;
        return rig.hidden;
    }

    /** The visible ground under somebody, counted like their own place. The world is asked once a tick, for each at a moment of their own. */
    private static float ground(Rig rig, Later l) {
        RenderManager view = Minecraft.getMinecraft().getRenderManager();
        double y = l.y + (l.sneak ? 0.125 : 0);
        if (now - rig.topped >= 0) {
            rig.topped = now + TICK - Math.floorMod(now - rig.id * 7_919_000L, TICK);
            rig.top = Underfoot.top(view.viewerPosX + l.x, view.viewerPosY + y, view.viewerPosZ + l.z);
        }
        // Whoever has jumped off since stands on nothing, and whoever fell is in something else.
        return Underfoot.from(y, view.viewerPosY, rig.top - view.viewerPosY - y > STEP ? Double.NEGATIVE_INFINITY : rig.top);
    }

    /** How far the edge goes below the soles. The shape ends as much higher, so that behind a wall the edge still runs round it. */
    private static float rim(Rig rig) { return (GROWN - 1) * 1.5F * rig.scale; }

    private static boolean near(double x, double y, double z, double far) { return x * x + y * y + z * z < far * far; }

    private static void build(Rig rig, Later l) {
        EntityLivingBase who = rig.who;
        double x = l.x, y = l.y, z = l.z;
        float partial = l.partial;
        float body = between(who.prevRenderYawOffset, who.renderYawOffset, partial), head = between(who.prevRotationYawHead, who.rotationYawHead, partial) - body;
        float pitch = who.prevRotationPitch + (who.rotationPitch - who.prevRotationPitch) * partial, age = who.ticksExisted + partial;
        float amount = Math.min(1, who.prevLimbSwingAmount + (who.limbSwingAmount - who.prevLimbSwingAmount) * partial), swing = who.limbSwing - who.limbSwingAmount * (1 - partial);
        int block = l.block, sky = l.sky;
        boolean shown = !packed && rig.real && (rig.unseen ? mod.shouldRenderInvisOverlay() : mod.shouldRenderChams());
        // Behind walls a shape is enough. Where nobody could draw it, everybody stays whole.
        boolean flat = shown && !rig.unseen && walls != FULL, whole = !flat || !skip || !hidden(rig, x, y, z);
        l.whole = whole;
        l.front = first && shown && rig.unseen;
        l.through = shown && !rig.unseen && !flat;
        if (rig.pieces.length > 0 || shown || rig.thing >= 0 || rig.hat >= 0) {
            Clock.in(Clock.POSE);
            pose(rig, swing, amount, age, head, pitch, partial);
            Clock.out(Clock.POSE);
            if (quick && !rig.unseen && rig.heads.length == 0 && settled(rig)) {
                Clock.in(Clock.BOXES);
                person(rig, l, body, partial, shown, whole);
                Clock.out(Clock.BOXES);
                l.body = body; l.swing = swing; l.amount = amount; l.age = age; l.head = head; l.pitch = pitch;
                return;
            }
            Clock.in(Clock.MATRICES);
            ModelRenderer[] parts = rig.bones;
            Pose.stand(stand, x, y, z, body, rig.scale, LIFT - (rig.sneaks ? 0.2F : 0));
            int[] from = rig.parts;
            int all = from.length * Pose.SIZE + rig.heads.length;
            if (poses.length < all) poses = new float[all];
            for (int i = 0; i < from.length; i++) {
                ModelRenderer p = parts[from[i]];
                Pose.part(stand, poses, i * Pose.SIZE, p.rotationPointX * PIXEL + p.offsetX + rig.moved[i * 3], p.rotationPointY * PIXEL + p.offsetY + rig.moved[i * 3 + 1],
                        p.rotationPointZ * PIXEL + p.offsetZ + rig.moved[i * 3 + 2], p.rotateAngleX, p.rotateAngleY, p.rotateAngleZ);
            }
            for (int i = 0; i < rig.heads.length; i += Pose.SIZE) Pose.times(poses, from.length * Pose.SIZE + i, poses, 0, rig.heads, i);
            Clock.out(Clock.MATRICES);
            if (packed) { if (marking && rig.real && (rig.unseen ? mod.shouldRenderInvisOverlay() : mod.shouldRenderChams())) shape(rig, l, parts, true, true); pack(rig, l, partial); l.body = body; l.swing = swing; l.amount = amount; l.age = age; l.head = head; l.pitch = pitch; return; }
            Clock.in(Clock.BOXES);
            int hidden = 0, marks = 0;
            float ground = Boxes.NO_GROUND;
            if (shown) {
                if (!rig.unseen && !first) through = true;
                gaps |= !whole;
                if (!rig.unseen && !flat) { OverlayColorResolver.Color color = OverlayColorResolver.colorFor((EntityPlayer) who); hidden = Boxes.color(color.red, color.green, color.blue, FILL); marks = Boxes.SEEN_THROUGH; ground = ground(rig, l); }
                shape(rig, l, parts, flat, whole);
            }
            if (!whole) { Clock.out(Clock.BOXES); return; }
            boolean hurt = who.hurtTime > 0;
            if (hurt) flash(rig, partial);
            int plain = Boxes.state(block, sky, 0, marks), red = Boxes.state(block, sky, 1, marks);
            int ticks = who.ticksExisted & 0xFFFF | (int) (partial * 65535) << 16;
            for (int again = l.front ? 1 : 0; again >= 0; again--) {
                // Whoever stands so close that the eye could be inside one stays whole.
                boolean apart = again == 0 && x * x + y * y + z * z > 9 && Direct.apart();
                Boxes bodies = again == 1 ? frontBodies : Bodies.bodies, shines = again == 1 ? frontShines : Bodies.shines;
                for (Piece p : rig.pieces) if (p.shine) shines.add(p.shape, poses, p.pose * Pose.SIZE, ticks, p.texels, p.color, hurt && p.flash ? red : plain, 0, p.turn, ground);
                else (apart && p.closed ? closed : bodies).add(p.shape, poses, p.pose * Pose.SIZE, p.slot.place(), p.texels, p.color, (hurt && p.flash ? red : plain) | (p.solid ? Boxes.SOLID << 24 : 0), hidden, p.turn, ground);
            }
            if (rig.hat >= 0) hang(l, rig.hat, 0, rig.brim, plain);
            // The third matrix is the right arm. Only the body itself bends down by another 0.2, what it holds does not.
            if (rig.thing >= 0) {
                if (rig.sneaks) poses[2 * Pose.SIZE + 7] += 0.2F * rig.scale;
                hang(l, rig.thing, 2 * Pose.SIZE, rig.grip, plain);
            }
            Clock.out(Clock.BOXES);
        }
        l.body = body; l.swing = swing; l.amount = amount; l.age = age; l.head = head; l.pitch = pitch;
    }

    /** Whether the graphics chip knows what they consist of. Tells it when that is new. */
    private static boolean settled(Rig rig) {
        if (people.known(rig.still)) return people.fits();
        int shape = 0;
        int[] many = new int[5];
        for (Piece p : rig.pieces) many[kind(p)]++;
        if (rig.real) for (int i = 0; i < 6; i++) {
            Shape[] shapes = shapes(rig.bones[6 + i]);
            if (shapes == null) return false;
            shape += shapes.length;
        }
        if (!people.write(rig.still, many[0], many[1], many[2], many[3], many[4], shape)) { full = true; return false; }
        rig.shaped = rig.real;
        rig.limbs = 6;
        for (int part : rig.parts) rig.limbs = Math.max(rig.limbs, part + 1);
        for (int go = 0; go < many.length; go++) for (Piece p : rig.pieces) if (go == kind(p))
            people.box(p.shape, rig.moved[p.pose * 3], rig.moved[p.pose * 3 + 1], rig.moved[p.pose * 3 + 2], p.shine ? 0 : p.slot.place(), p.texels, p.color, rig.parts[p.pose], p.solid ? Boxes.SOLID : 0, p.flash, p.turn, p.solidSides, p.openSides);
        if (rig.real) for (int i = 0; i < 6; i++) for (Shape shape1 : shapes(rig.bones[6 + i])) people.box(shape1, 0, 0, 0, 0, 0, 0, i, 0, false, 0, 0, 0);
        return people.fits();
    }

    /** Their order in {@link People.Place}. */
    private static int kind(Piece p) { return p.shine ? 4 : p.closed ? 0 : p.openSides == 0 ? 1 : p.solidSides != 0 ? 2 : 3; }

    /** Where they stand and how their parts are turned; {@link CrowdMetal} does the rest. */
    private static void person(Rig rig, Later l, float body, float partial, boolean shown, boolean whole) {
        EntityLivingBase who = rig.who;
        boolean hurt = who.hurtTime > 0;
        if (hurt && whole) flash(rig, partial);
        float ground = 0;
        int fill = 0, edge = 0, plain = Boxes.state(l.block, l.sky, 0, 0);
        if (shown) {
            gaps |= !whole;
            ground = ground(rig, l);
            OverlayColorResolver.Color color = OverlayColorResolver.colorFor((EntityPlayer) who), dark = color.darker();
            fill = Boxes.color(color.red, color.green, color.blue, walls == FLAT ? SHAPE : 0);
            edge = walls == EDGE_ONLY ? Boxes.color(color.red, color.green, color.blue, 1) : Boxes.color(dark.red, dark.green, dark.blue, EDGE);
        }
        float lift = LIFT - (rig.sneaks ? 0.2F : 0);
        people.person(rig.still, (float) l.x, (float) l.y + rig.scale * lift, (float) l.z, rig.scale, body, (float) l.y + rig.scale * LIFT, Boxes.state(l.block, l.sky, hurt ? 1 : 0, whole ? 0 : Boxes.WHOLE),
                who.ticksExisted & 0xFFFF | (int) (partial * 65535) << 16, fill, edge, ground, ground + rim(rig), whole, l.x * l.x + l.y * l.y + l.z * l.z <= 9, Direct.apart(), Direct.sides, shown);
        for (int i = 0; i < rig.limbs; i++) {
            ModelRenderer p = rig.bones[i];
            people.part(p.rotationPointX * PIXEL + p.offsetX, p.rotationPointY * PIXEL + p.offsetY, p.rotationPointZ * PIXEL + p.offsetZ, p.rotateAngleX, p.rotateAngleY, p.rotateAngleZ);
        }
        if (!whole || rig.hat < 0 && rig.thing < 0) return;
        Pose.stand(stand, l.x, l.y, l.z, body, rig.scale, lift);
        if (rig.hat >= 0) { limb(rig.bones[0]); hang(l, rig.hat, 0, rig.brim, plain); }
        if (rig.thing >= 0) {
            limb(rig.bones[2]);
            if (rig.sneaks) poses[7] += 0.2F * rig.scale;
            hang(l, rig.thing, 0, rig.grip, plain);
        }
    }

    private static void limb(ModelRenderer p) { Pose.part(stand, poses, 0, p.rotationPointX * PIXEL + p.offsetX, p.rotationPointY * PIXEL + p.offsetY, p.rotationPointZ * PIXEL + p.offsetZ, p.rotateAngleX, p.rotateAngleY, p.rotateAngleZ); }

    /** Metal has said no: the same people once more, a record for each box. */
    private static void boxes() {
        quick = false;
        Direct.refused();
        empty();
        for (int i = 0; i < laters; i++) { Later l = LATER.get(i); if (draws(l.rig)) build(l.rig, l); }
    }

    private static boolean draws(Rig rig) { return rig.pieces.length + rig.rest.length > 0 || rig.thing >= 0 || rig.hat >= 0 || rig.unseen && rig.real; }

    /** The flat shape behind walls and its edge: the parts as they stand in poses. */
    private static void shape(Rig rig, Later l, ModelRenderer[] parts, boolean flat, boolean whole) {
        OverlayColorResolver.Color color = rig.unseen ? OverlayColorResolver.invisiblePlayer() : OverlayColorResolver.colorFor((EntityPlayer) rig.who), dark = color.darker();
        Boxes fills = first && rig.unseen ? frontFills : Bodies.fills, edges = first && rig.unseen ? frontEdges : Bodies.edges;
        int state = Boxes.state(l.block, l.sky, 0, rig.unseen ? Boxes.FRONT : whole ? 0 : Boxes.WHOLE);
        int fill = Boxes.color(color.red, color.green, color.blue, rig.unseen ? UNSEEN_FILL : !flat ? FILL : walls == FLAT ? SHAPE : 0);
        int edge = flat && walls == EDGE_ONLY ? Boxes.color(color.red, color.green, color.blue, 1) : Boxes.color(dark.red, dark.green, dark.blue, rig.unseen ? UNSEEN_EDGE : EDGE);
        float x = (float) l.x, y = (float) l.y + rig.scale * LIFT, z = (float) l.z;
        // The invisible are drawn over everything, the ground too.
        float ground = rig.unseen ? Boxes.NO_GROUND : ground(rig, l), inner = rig.unseen ? ground : ground + rim(rig);
        // The first six matrices are the plain parts; around each lies its outer layer.
        for (int i = 0; i < 6; i++) for (Shape shape : shapes(parts[6 + i])) {
            fills.plain(shape, poses, i * Pose.SIZE, 1, x, y, z, fill, state, inner);
            edges.plain(shape, poses, i * Pose.SIZE, GROWN, x, y, z, edge, state, ground);
        }
    }

    /** The same for a shader pack: who stands where, once a frame for both of its passes. */
    private static void pack(Rig rig, Later l, float partial) {
        Packed.see(rig.place, rig.who);
        if (Packed.known(rig.place)) return;
        Packed.start(rig.place);
        boolean hurt = rig.who.hurtTime > 0;
        int state = Boxes.state(l.block, l.sky, 0, 0), ticks = rig.who.ticksExisted & 0xFFFF | (int) (partial * 65535) << 16;
        for (Piece p : rig.pieces) if (p.shine) Packed.shine(rig.place, p.shape, poses, p.pose * Pose.SIZE, ticks, p.texels, p.color, state, p.turn);
        else Packed.box(rig.place, p.shape, poses, p.pose * Pose.SIZE, p.slot.place(), p.texels, p.color, state, p.turn, hurt && p.flash, !p.solid);
        if (rig.hat >= 0) Packed.thing(rig.place, true, rig.hat, poses, 0, rig.brim, state);
        if (rig.thing >= 0) {
            if (rig.sneaks) poses[2 * Pose.SIZE + 7] += 0.2F * rig.scale;
            Packed.thing(rig.place, false, rig.thing, poses, 2 * Pose.SIZE, rig.grip, state);
        }
    }

    private static void hang(Later l, int model, int at, float[] grip, int state) {
        GlThings.things.add(model, poses, at, grip, state);
        if (!l.front) return;
        if (helds == HELD.size()) HELD.add(new Held());
        Held held = HELD.get(helds++);
        held.model = model;
        held.state = state;
        held.grip = grip;
        System.arraycopy(poses, at, held.hand, 0, Pose.SIZE);
    }

    /** The shapes of the invisible over everything, and their own things over these. */
    private static void fronts() {
        GlBoxes.fronts();
        if (helds > 0) {
            GlThings.things.begin();
            for (int i = 0; i < helds; i++) { Held h = HELD.get(i); GlThings.things.add(h.model, h.hand, 0, h.grip, h.state); }
            GlThings.draw();
        }
        boolean layers = false;
        for (int i = 0; i < laters; i++) if (LATER.get(i).front && LATER.get(i).rig.rest.length > 0) { later(LATER.get(i)); layers = true; }
        if (layers) { GlStateManager.disableBlend(); GlStateManager.enableCull(); GlStateManager.color(1, 1, 1, 1); }
    }

    static void end() {
        if (!open) return;
        open = false;
        try {
            if (packed) { packed(); return; }
            Clock.in(Clock.BODY_DRAW);
            boolean direct = people.count() + bodies.count() + closed.count() + fills.count() + GlThings.things.count() > 0 && Direct.crowd();
            if (!direct && people.count() > 0 && !GlBoxes.people()) boxes();
            Clock.out(Clock.BODY_DRAW);
            if (first && !direct && fills.count() + people.shape.count() > 0) {
                Clock.in(Clock.OUTLINES);
                GlBoxes.shapes();
                Clock.out(Clock.OUTLINES);
            }
            if (people.count() + bodies.count() + closed.count() + fills.count() + GlThings.things.count() > 0) {
                if (!reported) { reported = true; OptimalZoneMod.log("[ATW Overlay] Players, armor and outlines of a crowd in one buffer" + (people.count() > 0 ? ", the graphics chip works out how they stand" : "")); }
                Clock.in(Clock.BODY_DRAW);
                if (!direct) GlBoxes.bodies();
                Clock.out(Clock.BODY_DRAW);
            }
            Clock.in(Clock.THINGS);
            if (!direct) GlThings.draw();
            Clock.out(Clock.THINGS);
            Clock.in(Clock.LAYERS);
            for (int i = 0; i < laters; i++) if (LATER.get(i).whole && LATER.get(i).rig.rest.length > 0) later(LATER.get(i));
            if (laters > 0) { GlStateManager.disableBlend(); GlStateManager.enableCull(); GlStateManager.color(1, 1, 1, 1); }
            Clock.out(Clock.LAYERS);
            Clock.in(Clock.OUTLINES);
            if (first) { if (frontFills.count() > 0) fronts(); }
            else if (fills.count() > 0) GlBoxes.outlines();
            Clock.out(Clock.OUTLINES);
            // What comes after somebody in the game, names and the events of other mods, has to find them drawn.
            for (int i = 0; i < laters; i++) after(LATER.get(i));
        } catch (RuntimeException | LinkageError error) {
            on = false;
            OptimalZoneMod.log("[ATW Overlay] Players in the old way: " + error);
        }
        for (; turns >= 1 && !ALL.isEmpty(); turns--) {
            Rig rig = ALL.remove(ALL.size() - 1);
            if (now - rig.seen > GONE) { RIGS.removeObject(rig.id); continue; }
            ALL.add(0, rig);
            if (rig.seen != now) continue;
            Clock.in(Clock.LOOK);
            look(rig);
            Clock.out(Clock.LOOK);
        }
    }

    private static void after(Later l) {
        if (Game.light(true) != l.block || Game.light(false) != l.sky) OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, l.block, l.sky);
        taking = !packed || marking;
        try {
            Clock.in(Clock.NAME_PLACE);
            Names.draw(l.rig, l.x, l.y, l.z, l.block, l.sky);
            Clock.out(Clock.NAME_PLACE);
            Clock.in(Clock.OTHERS);
            EventBus.postEvent(new RenderLivingEvent.Post(l.rig.render, l.rig.who, l.x, l.y, l.z, l.partial));
            Clock.out(Clock.OTHERS);
        } finally { taking = false; }
    }

    private static void packed() {
        Clock.in(Clock.BODY_DRAW);
        java.util.List<PackPiece> pieces = Packed.end();
        // Shapes come over the finished picture, but over no person: the depth before and after people says where they are.
        boolean shapes = !shadow && fills.count() + frontFills.count() > 0, around = !shadow && !pieces.isEmpty() && (shapes || mod.shouldRenderChams());
        if (around) AfterShaders.people(false);
        if (!pieces.isEmpty()) PackCrowd.draw(Packed.buffer(), pieces, shadow);
        Clock.out(Clock.BODY_DRAW);
        Clock.in(Clock.LAYERS);
        for (int i = 0; i < laters; i++) if (LATER.get(i).rig.rest.length > 0) { PackCrowd.next(LATER.get(i).rig.who); later(LATER.get(i)); }
        if (laters > 0) { GlStateManager.disableBlend(); GlStateManager.enableCull(); GlStateManager.color(1, 1, 1, 1); }
        Clock.out(Clock.LAYERS);
        // Nothing about them changes until the next frame begins.
        if (around) AfterShaders.people(true);
        if (shapes) AfterShaders.behind(Bodies::marks);
        for (int i = 0; i < laters; i++) after(LATER.get(i));
    }

    private static void marks() {
        int before = Labels.light(Game.lightmap());
        try {
            if (fills.count() > 0) GlBoxes.shapes();
            if (frontFills.count() > 0) GlBoxes.fronts();
        } finally { Labels.light(before); }
    }

    private static void later(Later l) {
        Rig rig = l.rig;
        RendererLivingEntity<EntityLivingBase> render = rig.render;
        GlStateManager.pushMatrix();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(770, 771);
        OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, l.block, l.sky);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.translate((float) l.x, (float) l.y, (float) l.z);
        GlStateManager.rotate(180 - l.body, 0, 1, 0);
        GlStateManager.enableRescaleNormal();
        GlStateManager.scale(-rig.scale, -rig.scale, rig.scale);
        GlStateManager.translate(0, -LIFT, 0);
        GlStateManager.enableAlpha();
        if (l.through) nearer();
        try {
            if (rig.outer != 63) look(rig);
            pose(rig, l.swing, l.amount, l.age, l.head, l.pitch, l.partial);
            for (LayerRenderer<EntityLivingBase> layer : rig.rest) {
                if (Clock.ON) Clock.why("layer " + layer.getClass().getName().replaceAll(".*[.]", "") + (layer instanceof LayerHeldItem ? " " + rig.things[0].getItem().getUnlocalizedName() + (rig.things[0].hasEffect() ? " shines" : "") : layer instanceof LayerCustomHead ? " " + rig.things[4].getItem().getUnlocalizedName() : ""));
                boolean bright = render.setBrightness(rig.who, l.partial, layer.shouldCombineTextures());
                layer.doRenderLayer(rig.who, l.swing, l.amount, l.partial, l.age, l.head, l.pitch, PIXEL);
                if (bright) render.unsetBrightness();
            }
        } finally {
            if (l.through) { GL11.glMatrixMode(GL11.GL_PROJECTION); GL11.glPopMatrix(); GL11.glMatrixMode(GL11.GL_MODELVIEW); }
            GlStateManager.disableRescaleNormal();
            GlStateManager.popMatrix();
        }
    }

    /** As near as the shader brings a body that shows through walls. A polygon offset would not do: each driver has its own idea of how much one unit is. */
    private static void nearer() {
        numbers.clear();
        GL11.glGetFloat(GL11.GL_PROJECTION_MATRIX, numbers);
        for (int i = 0; i < 16; i += 4) numbers.put(i + 2, numbers.get(i + 2) - BoxShader.NEAR * numbers.get(i + 3));
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadMatrix(numbers);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
    }

    /** The color of a hit is a setting of Lunar's. Asked through the game's own code, once a second while somebody is hurt. */
    private static void flash(Rig rig, float partial) {
        if (now - flashed < FRESH) return;
        flashed = now;
        if (!rig.render.setBrightness(rig.who, partial, true)) return;
        for (int i = 0; i < 4; i++) flash[i] = rig.render.brightnessBuffer.get(i);
        rig.render.unsetBrightness();
    }

    // ---- Writing somebody down ----

    /** The six plain parts, then those that lie around them in the same order, then what only a stand has. */
    private static ModelRenderer[] parts(ModelBase model) {
        ModelBiped b = (ModelBiped) model;
        ModelRenderer[] all;
        if (model.getClass() == ModelPlayer.class) {
            ModelPlayer p = (ModelPlayer) model;
            all = new ModelRenderer[]{b.bipedHead, b.bipedBody, b.bipedRightArm, b.bipedLeftArm, b.bipedRightLeg, b.bipedLeftLeg, b.bipedHeadwear, p.bipedBodyWear, p.bipedRightArmwear, p.bipedLeftArmwear, p.bipedRightLegwear, p.bipedLeftLegwear};
        } else if (model.getClass() == ModelArmorStand.class) {
            ModelArmorStand s = (ModelArmorStand) model;
            all = new ModelRenderer[]{b.bipedHead, b.bipedBody, b.bipedRightArm, b.bipedLeftArm, b.bipedRightLeg, b.bipedLeftLeg, b.bipedHeadwear, s.standRightSide, s.standLeftSide, s.standWaist, s.standBase};
        } else all = new ModelRenderer[]{b.bipedHead, b.bipedBody, b.bipedRightArm, b.bipedLeftArm, b.bipedRightLeg, b.bipedLeftLeg, b.bipedHeadwear};
        return all;
    }

    private static boolean write(Rig rig, float partial, double x, double y, double z) {
        EntityLivingBase who = rig.who;
        RendererLivingEntity<EntityLivingBase> render = rig.render;
        rig.flags = who.getDataWatcher().getWatchableObjectByte(0);
        for (int i = 0; i < 5; i++) rig.things[i] = who.getEquipmentInSlot(i);
        AbstractClientPlayer player = who instanceof AbstractClientPlayer p ? p : null;
        rig.skin = player == null ? null : player.getLocationSkin();
        rig.uses = player != null && player.getItemInUseCount() > 0;
        rig.sneaks = who.isSneaking();
        rig.fan = player != null && Lunar.known(player);
        rig.cape = player == null ? null : player.getLocationCape();
        rig.arrows = player == null ? 0 : player.getArrowCountInEntity();
        rig.unseen = who.isInvisible();
        rig.real = player != null && OverlayPlayerClassifier.shouldTreatAsRealPlayer(player);
        rig.pieces = new Piece[0];
        rig.parts = new int[0];
        rig.rest = none();
        rig.away = false;
        rig.thing = rig.hat = -1;
        rig.heads = new float[0];
        boolean bare = true;
        for (ItemStack thing : rig.things) bare &= thing == null;
        // A stand that only carries a name.
        if (player == null && rig.unseen && bare) return true;
        if (!(render.getMainModel() instanceof ModelBiped model) || model.getClass() != (player != null ? ModelPlayer.class : ModelArmorStand.class) || who.isChild()) return false;
        if (rig.unseen && !who.isInvisibleToPlayer(Minecraft.getMinecraft().thePlayer)) return false;
        rig.model = model;
        rig.bones = main = parts(model);
        boolean fan = rig.fan;
        if (fan && Lunar.dances(player)) return false;
        found.clear();
        hung.clear();
        broken = false;
        GL11.glPushMatrix();
        int before = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        ArrayList<LayerRenderer<EntityLivingBase>> rest = new ArrayList<>();
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND), rescale = GL11.glIsEnabled(GL12.GL_RESCALE_NORMAL);
        try {
            if (player != null) {
                if (Lunar.hides(render, player, x, y, z, partial)) { rig.away = true; return true; }
                ((RenderPlayer) (Object) render).setModelVisibilities(player);
            }
            rig.left = model.heldItemLeft;
            rig.right = model.heldItemRight;
            rig.aims = model.aimedBow;
            if (!stands(rig, partial)) return false;
            float age = who.ticksExisted + partial, swing = who.limbSwing, amount = Math.min(1, who.limbSwingAmount), head = who.rotationYawHead - who.renderYawOffset, pitch = who.rotationPitch;
            pose(rig, swing, amount, age, head, pitch, partial);
            // Outlines count on the first six matrices.
            for (int i = 0; i < 6; i++) hung.add(new float[]{i, 0, 0, 0});
            writing = true;
            flashing = true;
            worn = 63;
            GlStateManager.color(1, 1, 1, 1);
            Lunar.model(render, who, swing, amount, age, head, pitch, PIXEL);
            rig.outer = worn;
            for (LayerRenderer<EntityLivingBase> layer : render.layerRenderers) {
                Object kind = layer;
                if (kind instanceof LayerBipedArmor) {
                    boolean shining = false;
                    for (int i = 1; i < 5; i++) shining |= rig.things[i] != null && rig.things[i].hasEffect();
                    flashing = layer.shouldCombineTextures();
                    int plain = found.size();
                    boolean before2 = broken;
                    broken = false;
                    shineAge = age;
                    shines2 = 0;
                    layer.doRenderLayer(who, swing, amount, partial, age, head, pitch, PIXEL);
                    // Another way of shining, a setting of Lunar's: the game draws all of this armor.
                    if (shining && (broken || shines2 == 0)) { found.subList(plain, found.size()).clear(); rest.add(layer); broken = before2; }
                    else broken |= before2;
                } else if (kind instanceof LayerHeldItem) { if (rig.things[0] != null && !hold(rig, layer, false, partial)) rest.add(layer); }
                else if (kind instanceof LayerCustomHead) { if (rig.things[4] != null && !(rig.things[4].getItem() instanceof ItemArmor) && !hold(rig, layer, true, partial)) rest.add(layer); }
                else if (kind instanceof LayerArrow) { if (who.getArrowCountInEntity() > 0) rest.add(layer); }
                else if (kind instanceof LayerDeadmau5Head) { if ("deadmau5".equals(who.getName())) rest.add(layer); }
                else if (kind instanceof LayerCape) { if (!rig.unseen && (fan || player.getLocationCape() != null)) rest.add(layer); }
                else if (Lunar.raised(layer)) { if (rig.outer != 63) rest.add(layer); }
                else if (fan || !Lunar.theirs(layer)) rest.add(layer);
            }
        } finally {
            writing = false;
            GL11.glPopMatrix();
            // Some layers put OpenGL back past the memory of GlStateManager. On and off once, and both say the same again.
            GlStateManager.enableBlend();
            GlStateManager.disableBlend();
            if (blend) GlStateManager.enableBlend();
            GlStateManager.enableRescaleNormal();
            GlStateManager.disableRescaleNormal();
            if (rescale) GlStateManager.enableRescaleNormal();
            GlStateManager.bindTexture(before);
            GlStateManager.color(1, 1, 1, 1);
        }
        if (broken) return false;
        for (Piece piece : found) if (piece.pose < 0) piece.pose = hung.size() - 1 - piece.pose;
        rig.pieces = found.toArray(new Piece[0]);
        rig.rest = rest.toArray(none());
        rig.parts = new int[hung.size()];
        rig.moved = new float[hung.size() * 3];
        for (int i = 0; i < hung.size(); i++) {
            rig.parts[i] = (int) hung.get(i)[0];
            System.arraycopy(hung.get(i), 1, rig.moved, i * 3, 3);
        }
        return true;
    }

    private static boolean holding, wearing;
    private static byte[] mesh;
    private static int ways, glint;
    private static float[] crowns;
    private static final float[] seen = new float[16];

    /** Lets the game put the thing into a hand or onto a head that hangs straight at the origin, and keeps what it would have drawn. */
    private static boolean hold(Rig rig, LayerRenderer<EntityLivingBase> layer, boolean hat, float partial) {
        ItemStack thing = rig.things[hat ? 4 : 0];
        boolean skull = hat && thing.getItem() == Items.skull;
        // A bow being drawn, water in a hand, chests, heads in a hand, a player with a block on their head (it would flash with them): the game does these.
        if (!GlBoxes.able() || !heads && (hat || thing.hasEffect()) || hat && !skull && rig.who instanceof EntityPlayer || !hat && (rig.uses || rig.who instanceof EntityPlayer player && player.fishEntity != null)
                || Block.getBlockFromItem(thing.getItem()) != null && Block.getBlockFromItem(thing.getItem()).getBlockLayer() == EnumWorldBlockLayer.TRANSLUCENT
                || !skull && Minecraft.getMinecraft().getRenderItem().getItemModelMesher().getItemModel(thing).isBuiltInRenderer()) return false;
        // The first use of a part builds its display list. Nothing may be caught meanwhile, or the list stays empty for good.
        writing = false;
        GL11.glPushMatrix();
        if (hat) rig.model.bipedHead.postRender(PIXEL); else rig.model.postRenderArm(PIXEL);
        GL11.glPopMatrix();
        writing = true;
        ModelRenderer arm = hat ? rig.model.bipedHead : rig.model.bipedRightArm;
        float[] was = {arm.rotateAngleX, arm.rotateAngleY, arm.rotateAngleZ, arm.rotationPointX, arm.rotationPointY, arm.rotationPointZ};
        arm.rotateAngleX = arm.rotateAngleY = arm.rotateAngleZ = arm.rotationPointX = arm.rotationPointY = arm.rotationPointZ = 0;
        boolean before = broken;
        broken = false;
        mesh = null;
        crowns = new float[0];
        ways = 0;
        int before2 = found.size();
        holding = true;
        wearing = skull;
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        try { layer.doRenderLayer(rig.who, 0, 0, partial, 0, 0, 0, PIXEL); }
        finally {
            GL11.glPopMatrix();
            holding = wearing = false;
            arm.rotateAngleX = was[0]; arm.rotateAngleY = was[1]; arm.rotateAngleZ = was[2]; arm.rotationPointX = was[3]; arm.rotationPointY = was[4]; arm.rotationPointZ = was[5];
        }
        boolean fine = !broken && (skull ? mesh == null && crowns.length > 0 : mesh != null && (ways != 0 || hat || !thing.hasEffect()));
        broken = before;
        if (!fine) {
            found.subList(before2, found.size()).clear();
            if (Clock.ON) Clock.why("not caught: " + thing.getItem().getUnlocalizedName() + (broken ? " broken" : "") + (mesh == null ? " nothing" : ""));
            return false;
        }
        // The layer bends down with a sneaking wearer, and so does the matrix of their head.
        float bent = hat && rig.who.isSneaking() ? 0.2F : 0;
        if (skull) {
            for (int i = 7; i < crowns.length; i += Pose.SIZE) crowns[i] -= bent;
            rig.heads = crowns;
            return true;
        }
        float[] to = hat ? rig.brim : rig.grip;
        for (int row = 0; row < 3; row++) for (int c = 0; c < 4; c++) to[row * 4 + c] = seen[c * 4 + row];
        to[7] -= bent;
        int model = GlThings.things.model(mesh, ways == 0 ? 0 : glint, ways);
        if (hat) rig.hat = model; else rig.thing = model;
        return true;
    }

    /** Called where a head without a body would draw itself. Its boxes go with the others of whoever wears it. */
    public static void skull(ModelBase model, Entity who, float swing, float amount, float age, float head, float pitch, float scale) {
        if (broken || !wearing || scale != PIXEL || GL11.glGetInteger(GL11.GL_DEPTH_FUNC) == GL11.GL_EQUAL) { broken = true; return; }
        model.setRotationAngles(swing, amount, age, head, pitch, scale, who);
        numbers.clear();
        GL11.glGetFloat(GL11.GL_CURRENT_COLOR, numbers);
        int color = Boxes.color(numbers.get(0), numbers.get(1), numbers.get(2), numbers.get(3));
        boolean solid = !GL11.glIsEnabled(GL11.GL_BLEND);
        numbers.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, numbers);
        float[] stand = new float[Pose.SIZE];
        for (int row = 0; row < 3; row++) for (int c = 0; c < 4; c++) stand[row * 4 + c] = numbers.get(c * 4 + row);
        Atlas.Slot slot = GlBoxes.slot(GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D));
        if (slot == null) { broken = true; return; }
        for (ModelRenderer part : model.boxList) {
            Shape[] shapes = shapes(part);
            if (shapes == null || part.isHidden || !part.showModel) { broken = true; return; }
            int at = crowns.length;
            crowns = Arrays.copyOf(crowns, at + Pose.SIZE);
            Pose.part(stand, crowns, at, part.rotationPointX * PIXEL + part.offsetX, part.rotationPointY * PIXEL + part.offsetY, part.rotationPointZ * PIXEL + part.offsetZ, part.rotateAngleX, part.rotateAngleY, part.rotateAngleZ);
            for (Shape shape : shapes) {
                Piece piece = new Piece();
                piece.pose = -1 - at / Pose.SIZE;
                piece.shape = shape;
                piece.slot = slot;
                piece.texels = slot.texels(part.textureWidth, part.textureHeight);
                piece.color = color;
                piece.flash = flashing;
                piece.solid = solid;
                found.add(piece);
            }
        }
    }

    /** How an item shines in this pass, as a bit for {@link GlThings}, or 0 when our shader cannot do it. */
    private static int shines(int color) {
        if (ways != 0 && color != glint || GL11.glGetInteger(GL11.GL_BLEND_SRC) != GL11.GL_SRC_COLOR || GL11.glGetInteger(GL11.GL_BLEND_DST) != GL11.GL_ONE || GL11.glIsEnabled(GL11.GL_LIGHTING)
                || GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D) != Minecraft.getMinecraft().getTextureManager().getTexture(Game.SHINE).getGlTextureId()) return 0;
        glint = color;
        numbers.clear();
        GL11.glGetFloat(GL11.GL_TEXTURE_MATRIX, numbers);
        for (int way = 0; way < GlThings.WAYS; way++) {
            double turn = Math.toRadians(GlThings.turn(way)), c = Math.cos(turn) * 8, s = Math.sin(turn) * 8;
            // A few milliseconds may lie between the game's look at the clock and ours.
            double late = Math.abs(numbers.get(12) - GlThings.way(way) * 8);
            if (Math.abs(numbers.get(0) - c) + Math.abs(numbers.get(1) - s) + Math.abs(numbers.get(4) + s) + Math.abs(numbers.get(5) - c) + Math.abs(numbers.get(13)) < 1e-3 && (late < 0.01 || late > 0.99)) return 1 << way;
        }
        return 0;
    }

    /** Called where the game would draw a finished buffer of corners. */
    public static void drawn(WorldRenderer quads) {
        // With a shader pack OptiFine's corners are twice as long, and the normal comes after the light.
        int size = quads.getVertexCount() * Things.CORNER, stride = quads.getVertexFormat().getNextOffset();
        if (!holding || quads.getVertexFormat() != DefaultVertexFormats.ITEM || quads.getDrawMode() != GL11.GL_QUADS) broken = true;
        else if (size > 0) {
            boolean shines = GL11.glGetInteger(GL11.GL_DEPTH_FUNC) == GL11.GL_EQUAL;
            if (ways != 0 && !shines || mesh == null && shines) broken = true;
            numbers.clear();
            GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, numbers);
            for (int i = 0; i < 16; i++) {
                float v = numbers.get(i);
                if (mesh != null && v != seen[i]) broken = true;
                seen[i] = v;
            }
            if (shines) {
                int way = mesh != null && size == mesh.length ? shines(quads.getByteBuffer().getInt(12)) : 0;
                if (way == 0 || (ways & way) != 0) broken = true;
                ways |= way;
                quads.finishDrawing();
                quads.reset();
                return;
            }
            int from = mesh == null ? 0 : mesh.length;
            mesh = mesh == null ? new byte[size] : Arrays.copyOf(mesh, from + size);
            java.nio.ByteBuffer data = quads.getByteBuffer().duplicate();
            data.clear();
            if (stride == Things.CORNER) data.get(mesh, from, size);
            else for (int corner = 0, to = from; to < mesh.length; corner += stride, to += Things.CORNER) for (int i = 0; i < Things.CORNER; i++) mesh[to + i] = data.get(corner + (i < 24 ? i : i + 4));
        }
        quads.finishDrawing();
        quads.reset();
    }

    @SuppressWarnings({"unchecked", "rawtypes"}) private static LayerRenderer<EntityLivingBase>[] none() { return new LayerRenderer[0]; }

    /** Whether the game turns and scales this one as we do: names and servers can put somebody on their head. */
    private static boolean stands(Rig rig, float partial) {
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        rig.render.rotateCorpse(rig.who, rig.who.ticksExisted, 30, partial);
        rig.render.preRenderCallback(rig.who, partial);
        numbers.clear();
        GL11.glGetFloat(GL11.GL_MODELVIEW_MATRIX, numbers);
        GL11.glPopMatrix();
        rig.scale = numbers.get(5);
        float c = (float) Math.cos(Math.toRadians(150)) * rig.scale, s = (float) Math.sin(Math.toRadians(150)) * rig.scale;
        float[] want = {c, 0, -s, 0, 0, rig.scale, 0, 0, s, 0, c, 0, 0, 0, 0, 1};
        for (int i = 0; i < 16; i++) if (Math.abs(numbers.get(i) - want[i]) > 1e-4) return false;
        return rig.scale > 0;
    }

    /** Called by {@link com.atw.optimalzone.hook.CrowdHook} where a model would draw itself. */
    public static void model(ModelBase model, Entity who, float swing, float amount, float age, float head, float pitch, float scale) {
        if (broken) return;
        if (!(model instanceof ModelBiped) || scale != PIXEL || model.isChild) { broken = true; return; }
        model.setRotationAngles(swing, amount, age, head, pitch, scale, who);
        Lunar.body(model, who, swing, amount, age, head, pitch, scale);
        Class<?> type = model.getClass();
        if (type != ModelPlayer.class && type != ModelArmorStand.class && type != ModelBiped.class && !(model instanceof ModelArmorStandArmor)) { broken = true; return; }
        ModelRenderer[] parts = parts(model);
        if (type == ModelPlayer.class) worn = outer(parts);
        numbers.clear();
        GL11.glGetFloat(GL11.GL_CURRENT_COLOR, numbers);
        int color = Boxes.color(numbers.get(0), numbers.get(1), numbers.get(2), numbers.get(3)), texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean solid = !GL11.glIsEnabled(GL11.GL_BLEND);
        Atlas.Slot slot = null;
        boolean shine = GL11.glGetInteger(GL11.GL_DEPTH_FUNC) == GL11.GL_EQUAL;
        if (shine) {
            // Both passes have the same boxes. The first one is kept, the second only looked at.
            if (!shining(shines2 & 1)) { broken = true; return; }
            if ((shines2++ & 1) == 1) return;
        }
        for (int i = 0; i < parts.length; i++) {
            ModelRenderer part = parts[i];
            if (part.isHidden || !part.showModel) continue;
            Shape[] shapes = shapes(part);
            if (shapes == null) { broken = true; return; }
            if (!shine && slot == null && (slot = GlBoxes.slot(texture)) == null) { broken = true; return; }
            // On which part of the main model does it hang? An outer layer turns with what it covers, a stand's extra sticks turn by themselves.
            int base = i < 6 ? i : i == 6 ? 0 : type == ModelPlayer.class ? i - 6 : i;
            ModelRenderer from = main[base];
            if (from.rotateAngleX != part.rotateAngleX || from.rotateAngleY != part.rotateAngleY || from.rotateAngleZ != part.rotateAngleZ) { broken = true; return; }
            int pose = hang(base, (part.rotationPointX - from.rotationPointX) * PIXEL + part.offsetX - from.offsetX, (part.rotationPointY - from.rotationPointY) * PIXEL + part.offsetY - from.offsetY,
                    (part.rotationPointZ - from.rotationPointZ) * PIXEL + part.offsetZ - from.offsetZ);
            Cover cover = shine ? null : Covers.of(texture);
            for (Shape shape : shapes) {
                // A second layer nobody has painted.
                if (cover != null && cover.empty(shape, part.textureWidth, part.textureHeight)) continue;
                Piece piece = new Piece();
                if (cover != null) {
                    if (color >>> 24 == 255) piece.solidSides = cover.solidSides(shape, part.textureWidth, part.textureHeight);
                    piece.openSides = 63 & ~piece.solidSides & ~cover.emptySides(shape, part.textureWidth, part.textureHeight);
                }
                piece.closed = piece.solidSides == 63;
                piece.pose = pose;
                piece.turn = base > 5 || base < 2 ? 0 : 1 + (base & 1);
                piece.shape = shape;
                piece.slot = slot;
                piece.shine = shine;
                piece.texels = shine ? (int) part.textureWidth | (int) part.textureHeight << 16 : slot.texels(part.textureWidth, part.textureHeight);
                piece.color = color;
                piece.flash = flashing;
                piece.solid = solid;
                found.add(piece);
            }
        }
    }

    private static float shineAge;
    private static int shines2;

    /** Whether the game shines as our shader does: which picture, how it is added, and where it is by now. */
    private static boolean shining(int pass) {
        if (GL11.glGetInteger(GL11.GL_BLEND_SRC) != GL11.GL_SRC_COLOR || GL11.glGetInteger(GL11.GL_BLEND_DST) != GL11.GL_ONE || GL11.glIsEnabled(GL11.GL_LIGHTING)
                || GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D) != Minecraft.getMinecraft().getTextureManager().getTexture(Game.SHINE).getGlTextureId()) return false;
        numbers.clear();
        GL11.glGetFloat(GL11.GL_TEXTURE_MATRIX, numbers);
        double turn = Math.toRadians(30 - pass * 60), c = Math.cos(turn) / 3, s = Math.sin(turn) / 3, way = shineAge * (0.001F + pass * 0.003F) * 20;
        double[] want = {c, s, -s, c, -s * way, c * way};
        int[] at = {0, 1, 4, 5, 12, 13};
        for (int i = 0; i < 6; i++) if (Math.abs(numbers.get(at[i]) - want[i]) > 1e-3 * (1 + Math.abs(want[i]))) return false;
        return true;
    }

    private static int hang(int base, float x, float y, float z) {
        for (int i = 0; i < hung.size(); i++) {
            float[] h = hung.get(i);
            if (h[0] == base && Math.abs(h[1] - x) + Math.abs(h[2] - y) + Math.abs(h[3] - z) < 1e-5) return i;
        }
        hung.add(new float[]{base, x, y, z});
        return hung.size() - 1;
    }

    private static final Shape[] UNKNOWN = {};

    /** The part's boxes by the common rule, or null when a corner is somewhere else. */
    private static Shape[] shapes(ModelRenderer part) {
        Shape[] known = SHAPES.get(part);
        if (known == null) SHAPES.put(part, known = read(part));
        return known == UNKNOWN ? null : known;
    }

    private static Shape[] read(ModelRenderer part) {
        if (part.getClass() != ModelRenderer.class || part.childModels != null && !part.childModels.isEmpty() || Game.altered(part)) return UNKNOWN;
        Shape[] all = new Shape[part.cubeList.size()];
        for (int i = 0; i < all.length; i++) {
            TexturedQuad[] quads = part.cubeList.get(i).quadList;
            if (quads.length != 6) return UNKNOWN;
            float[] low = {9e9F, 9e9F, 9e9F}, high = {-9e9F, -9e9F, -9e9F};
            float[][] uv = new float[6][];
            for (int q = 0; q < 6; q++) {
                float[] r = uv[q] = new float[]{9e9F, 9e9F, -9e9F, -9e9F};
                if (quads[q].vertexPositions.length != 4) return UNKNOWN;
                for (PositionTextureVertex v : quads[q].vertexPositions) {
                    float[] p = {(float) v.vector3D.xCoord, (float) v.vector3D.yCoord, (float) v.vector3D.zCoord};
                    for (int k = 0; k < 3; k++) { low[k] = Math.min(low[k], p[k]); high[k] = Math.max(high[k], p[k]); }
                    r[0] = Math.min(r[0], v.texturePositionX * part.textureWidth); r[1] = Math.min(r[1], v.texturePositionY * part.textureHeight);
                    r[2] = Math.max(r[2], v.texturePositionX * part.textureWidth); r[3] = Math.max(r[3], v.texturePositionY * part.textureHeight);
                }
            }
            int deep = Math.round(uv[1][2] - uv[1][0]), tall = Math.round(uv[1][3] - uv[1][1]), wide = Math.round(uv[4][2] - uv[4][0]), u = Math.round(uv[1][0]), v = Math.round(uv[2][1]);
            Shape shape = null;
            for (int turn = 0; turn < 2 && shape == null; turn++) {
                Shape s = new Shape(low[0] * PIXEL, low[1] * PIXEL, low[2] * PIXEL, high[0] * PIXEL, high[1] * PIXEL, high[2] * PIXEL, turn == 1, u, v, wide, tall, deep);
                boolean fits = true;
                for (TexturedQuad quad : quads) for (PositionTextureVertex c : quad.vertexPositions)
                    fits &= s.has((float) c.vector3D.xCoord * PIXEL, (float) c.vector3D.yCoord * PIXEL, (float) c.vector3D.zCoord * PIXEL, c.texturePositionX * part.textureWidth, c.texturePositionY * part.textureHeight);
                if (fits) shape = s;
            }
            if (shape == null) return UNKNOWN;
            all[i] = shape;
        }
        return all;
    }
}
