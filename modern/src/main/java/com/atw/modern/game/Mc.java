package com.atw.modern.game;

import java.util.ArrayList;
import java.util.List;
//#if MC < 260200
import net.minecraft.ChatFormatting;
//#endif
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
//#if MC < 11900
import net.minecraft.network.chat.TextComponent;
//#endif
//#if MC >= 12111
import net.minecraft.resources.Identifier;
//#else
import net.minecraft.resources.ResourceLocation;
//#endif
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;

/** The parts of the game that were renamed or moved between versions. */
public final class Mc {
    private static final int[] CODES = {0, 0xAA, 0xAA00, 0xAAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA, 0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF};

    private Mc() {}

    public static Minecraft mc() {
        return Minecraft.getInstance();
    }

    //#if MC >= 12111
    public static Identifier id(String space, String path) {
        return Identifier.fromNamespaceAndPath(space, path);
    }
    //#elif MC >= 12100
    public static ResourceLocation id(String space, String path) {
        return ResourceLocation.fromNamespaceAndPath(space, path);
    }
    //#else
    public static ResourceLocation id(String space, String path) {
        return new ResourceLocation(space, path);
    }
    //#endif

    public static Component words(String text) {
        //#if MC >= 11900
        return Component.literal(text);
        //#else
        return new TextComponent(text);
        //#endif
    }

    /** A line only this player sees. */
    public static void say(String text) {
        LocalPlayer player = mc().player;
        if (player == null) return;
        //#if MC >= 260100
        player.sendSystemMessage(words(text));
        //#else
        player.displayClientMessage(words(text), false);
        //#endif
    }

    public static Screen screen() {
        //#if MC >= 260200
        return mc().gui.screen();
        //#else
        return mc().screen;
        //#endif
    }

    public static void open(Screen screen) {
        //#if MC >= 260200
        mc().gui.setScreen(screen);
        //#else
        mc().setScreen(screen);
        //#endif
    }

    public static boolean hudHidden() {
        //#if MC >= 260200
        return mc().gui.hud.isHidden();
        //#else
        return mc().options.hideGui;
        //#endif
    }

    // ---- camera

    public static Camera camera() {
        //#if MC >= 260200
        return mc().gameRenderer.mainCamera();
        //#else
        return mc().gameRenderer.getMainCamera();
        //#endif
    }

    public static Vec3 eye() {
        //#if MC >= 12111
        return camera().position();
        //#else
        return camera().getPosition();
        //#endif
    }

    public static float yaw() {
        //#if MC >= 12111
        return camera().yRot();
        //#else
        return camera().getYRot();
        //#endif
    }

    public static float pitch() {
        //#if MC >= 12111
        return camera().xRot();
        //#else
        return camera().getXRot();
        //#endif
    }

    public static double fov(float partial) {
        //#if MC >= 260100
        return camera().getFov();
        //#else
        return ((com.atw.modern.mixin.FovAccess) mc().gameRenderer).atw$fov(camera(), partial, true);
        //#endif
    }

    // ---- players

    public static List<AbstractClientPlayer> others() {
        List<AbstractClientPlayer> out = new ArrayList<>();
        if (mc().level != null) for (AbstractClientPlayer p : mc().level.players()) if (p != mc().player) out.add(p);
        return out;
    }

    public static String name(AbstractClientPlayer player) {
        //#if MC >= 12109
        return player.getGameProfile().name();
        //#else
        return player.getGameProfile().getName();
        //#endif
    }

    public static PlayerInfo info(AbstractClientPlayer player) {
        return mc().getConnection() == null ? null : mc().getConnection().getPlayerInfo(player.getUUID());
    }

    public static Object skin(AbstractClientPlayer player) {
        //#if MC >= 12109
        return player.getSkin().body().texturePath();
        //#elif MC >= 12002
        return player.getSkin().texture();
        //#else
        return player.getSkinTextureLocation();
        //#endif
    }

    /** The colour of a player's team or name, as RGB, or -1. */
    public static int teamColor(AbstractClientPlayer player) {
        //#if MC >= 260100
        PlayerTeam team = player.getTeam();
        //#else
        PlayerTeam team = (PlayerTeam) player.getTeam();
        //#endif
        if (team != null) {
            //#if MC >= 260200
            var teamColor = team.getColor();
            if (teamColor.isPresent()) return teamColor.get().rgb() & 0xFFFFFF;
            //#else
            ChatFormatting c = team.getColor();
            if (c != null && c.getColor() != null) return c.getColor();
            //#endif
        }
        int[] found = {-1};
        net.minecraft.network.chat.FormattedText.StyledContentConsumer<Object> look = (style, part) -> {
            if (found[0] < 0 && style.getColor() != null && !part.isBlank()) found[0] = style.getColor().getValue();
            if (found[0] < 0) {
                int at = part.indexOf('\u00a7');
                int code = at >= 0 && at + 1 < part.length() ? "0123456789abcdef".indexOf(Character.toLowerCase(part.charAt(at + 1))) : -1;
                if (code >= 0) found[0] = CODES[code];
            }
            return java.util.Optional.empty();
        };
        //#if MC >= 260400
        player.getDisplayName().visit(look, null, net.minecraft.network.chat.Style.EMPTY);
        //#else
        player.getDisplayName().visit(look, net.minecraft.network.chat.Style.EMPTY);
        //#endif
        return found[0];
    }

    public static Vec3 at(Entity e, float partial) {
        return new Vec3(e.xo + (e.getX() - e.xo) * partial, e.yo + (e.getY() - e.yo) * partial, e.zo + (e.getZ() - e.zo) * partial);
    }

    public static boolean grounded(Entity e) {
        //#if MC >= 12000
        return e.onGround();
        //#else
        return e.isOnGround();
        //#endif
    }

    public static float bodyYaw(Entity e) {
        //#if MC >= 11700
        return e.getYRot();
        //#else
        return e.yRot;
        //#endif
    }

    public static float bodyPitch(Entity e) {
        //#if MC >= 11700
        return e.getXRot();
        //#else
        return e.xRot;
        //#endif
    }

    public static boolean flying(LocalPlayer p) {
        //#if MC >= 11700
        return p.getAbilities().flying;
        //#else
        return p.abilities.flying;
        //#endif
    }

    // ---- world

    public static HitResult ray(Vec3 from, Vec3 to) {
        BlockHitResult hit = mc().level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc().player));
        return hit;
    }

    public static boolean sees(Vec3 from, Vec3 to) {
        return ray(from, to).getType() == HitResult.Type.MISS;
    }

    public static int bottom() {
        //#if MC >= 12102
        return mc().level.getMinY();
        //#elif MC >= 11700
        return mc().level.getMinBuildHeight();
        //#else
        return 0;
        //#endif
    }

    public static int surface(int x, int z) {
        return mc().level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
    }

    public static boolean loaded(int chunkX, int chunkZ) {
        return mc().level.getChunkSource().hasChunk(chunkX, chunkZ);
    }

    /** The colour Minecraft's own maps give a block, or 0 for none. */
    public static int mapColor(BlockState state, BlockPos pos) {
        return state.getMapColor(mc().level, pos).col;
    }

    // ---- server

    public static String server() {
        ServerData data = mc().getCurrentServer();
        return data == null || data.ip == null ? "" : data.ip;
    }

    /** The lines of the sidebar with its title first, without colours. Empty when there is none. */
    public static List<String> sidebar() {
        List<String> out = new ArrayList<>();
        if (mc().level == null) return out;
        var board = mc().level.getScoreboard();
        //#if MC >= 12002
        var objective = board.getDisplayObjective(net.minecraft.world.scores.DisplaySlot.SIDEBAR);
        //#else
        var objective = board.getDisplayObjective(1);
        //#endif
        if (objective == null) return out;
        out.add(plain(objective.getDisplayName().getString()));
        //#if MC >= 12003
        for (var entry : board.listPlayerScores(objective)) {
            if (entry.isHidden()) continue;
            PlayerTeam team = board.getPlayersTeam(entry.owner());
            out.add(plain(PlayerTeam.formatNameForTeam(team, entry.ownerName()).getString()));
        }
        //#else
        for (var score : board.getPlayerScores(objective)) {
            if (score.getOwner() == null || score.getOwner().startsWith("#")) continue;
            PlayerTeam team = board.getPlayersTeam(score.getOwner());
            out.add(plain(PlayerTeam.formatNameForTeam(team, words(score.getOwner())).getString()));
        }
        //#endif
        return out;
    }

    public static String plain(String text) {
        return text == null ? "" : text.replaceAll("\u00a7.", "").trim();
    }

    // ---- keys

    /** key is GLFW's number, see Keys. */
    public static boolean down(int glfw) {
        int key = Keys.toGame(glfw);
        if (key <= 0) return false;
        //#if MC >= 260300
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(key);
        //#elif MC >= 12109
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(mc().getWindow(), key);
        //#else
        return com.mojang.blaze3d.platform.InputConstants.isKeyDown(mc().getWindow().getWindow(), key);
        //#endif
    }

    public static String keyName(int glfw) {
        int key = Keys.toGame(glfw);
        //#if MC >= 260300
        return key <= 0 ? "None" : com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(key).getDisplayName().getString();
        //#else
        return key <= 0 ? "None" : com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
        //#endif
    }
}
