package com.atw.modern.game;

import java.util.ArrayList;
import java.util.List;
//#if MC < 260200
import net.minecraft.ChatFormatting;
//#endif
import net.minecraft.client.Camera;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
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

    /** Whether the F3 screen is open. */
    public static boolean debugging() {
        //#if MC >= 12002
        return mc().getDebugOverlay().showDebugScreen();
        //#else
        return mc().options.renderDebug;
        //#endif
    }

    // ---- the controls on Minecraft's screens

    //#if MC >= 11903
    public static int x(AbstractWidget w) {
        return w.getX();
    }

    public static int y(AbstractWidget w) {
        return w.getY();
    }
    //#else
    public static int x(AbstractWidget w) {
        return w.x;
    }

    public static int y(AbstractWidget w) {
        return w.y;
    }
    //#endif

    /** Under the pointer, or chosen with the keyboard. */
    public static boolean lit(AbstractWidget w) {
        //#if MC >= 260400
        return w.isHighlighted();
        //#elif MC >= 11800
        return w.isHoveredOrFocused();
        //#else
        return w.isHovered();
        //#endif
    }

    /** Whether the player moves through the screen with the keyboard and stands on this. */
    public static boolean marked(AbstractWidget w) {
        //#if MC >= 11904
        return w.isFocused() && mc().getLastInputType().isKeyboard();
        //#else
        return false;
        //#endif
    }

    /** What a label says, without colors. */
    public static final class Label {
        public final StringBuilder text = new StringBuilder();
        /** Minecraft marks trouble, such as a key used twice, with red alone on some versions. */
        public boolean red;
        /** Set when it has letters or pictures from another font, which only the game can draw. */
        public boolean special;
    }

    public static Label label(Component words) {
        Label out = new Label();
        net.minecraft.network.chat.Style plain = net.minecraft.network.chat.Style.EMPTY;
        net.minecraft.network.chat.FormattedText.StyledContentConsumer<Object> read = (style, part) -> {
            if (!style.getFont().equals(plain.getFont())) out.special = true;
            if (style.getColor() != null && style.getColor().getValue() == 0xFF5555) out.red = true;
            out.text.append(part);
            return java.util.Optional.empty();
        };
        //#if MC >= 260400
        words.visit(read, null, plain);
        //#else
        words.visit(read, plain);
        //#endif
        return out;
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

    public static java.util.UUID id(PlayerInfo player) {
        //#if MC >= 12109
        return player.getProfile().id();
        //#else
        return player.getProfile().getId();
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

    /** The name of the biome the player is in. */
    public static String biome() {
        var biome = mc().level.getBiome(mc().player.blockPosition());
        //#if MC >= 12111
        var key = biome.unwrapKey();
        return key.isEmpty() ? "" : net.minecraft.client.resources.language.I18n.get(key.get().identifier().toLanguageKey("biome"));
        //#elif MC >= 11802
        var key = biome.unwrapKey();
        return key.isEmpty() ? "" : net.minecraft.client.resources.language.I18n.get(net.minecraft.Util.makeDescriptionId("biome", key.get().location()));
        //#else
        var key = mc().level.registryAccess().registryOrThrow(net.minecraft.core.Registry.BIOME_REGISTRY).getKey(biome);
        return key == null ? "" : net.minecraft.client.resources.language.I18n.get(net.minecraft.Util.makeDescriptionId("biome", key));
        //#endif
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

    /** The pointer in interface pixels. */
    public static double pointerX() {
        //#if MC >= 260400
        return mc().mouseHandler.getScaledXPos(mc().getWindow());
        //#else
        return mc().mouseHandler.xpos() * mc().getWindow().getGuiScaledWidth() / Math.max(1, mc().getWindow().getScreenWidth());
        //#endif
    }

    public static double pointerY() {
        //#if MC >= 260400
        return mc().mouseHandler.getScaledYPos(mc().getWindow());
        //#else
        return mc().mouseHandler.ypos() * mc().getWindow().getGuiScaledHeight() / Math.max(1, mc().getWindow().getScreenHeight());
        //#endif
    }

    public static String clipboard() {
        String words = mc().keyboardHandler.getClipboard();
        return words == null ? "" : words;
    }

    public static void clipboard(String words) { mc().keyboardHandler.setClipboard(words); }

    public static String keyName(int glfw) {
        int key = Keys.toGame(glfw);
        //#if MC >= 260300
        return key <= 0 ? "None" : com.mojang.blaze3d.platform.InputConstants.Type.KEYBOARD.getOrCreate(key).getDisplayName().getString();
        //#else
        return key <= 0 ? "None" : com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM.getOrCreate(key).getDisplayName().getString();
        //#endif
    }

    // ---- the player's account and looks

    public static String userId() {
        //#if MC >= 12002
        return String.valueOf(mc().getUser().getProfileId());
        //#else
        return mc().getUser().getUuid();
        //#endif
    }

    /** The skin Minecraft gives an account without one. */
    public static Object stockSkin(java.util.UUID id) {
        //#if MC >= 12109
        return net.minecraft.client.resources.DefaultPlayerSkin.get(id).body().texturePath();
        //#elif MC >= 12002
        return net.minecraft.client.resources.DefaultPlayerSkin.get(id).texture();
        //#else
        return net.minecraft.client.resources.DefaultPlayerSkin.getDefaultSkin(id);
        //#endif
    }

    public static boolean stockSlim(java.util.UUID id) {
        //#if MC >= 12109
        return net.minecraft.client.resources.DefaultPlayerSkin.get(id).model() == net.minecraft.world.entity.player.PlayerModelType.SLIM;
        //#elif MC >= 12002
        return net.minecraft.client.resources.DefaultPlayerSkin.get(id).model() == net.minecraft.client.resources.PlayerSkin.Model.SLIM;
        //#else
        return "slim".equals(net.minecraft.client.resources.DefaultPlayerSkin.getSkinModelName(id));
        //#endif
    }

    /** A file of the game or a resource pack, or null. */
    public static java.io.InputStream resource(Object name) throws java.io.IOException {
        //#if MC >= 12111
        var found = mc().getResourceManager().getResource((Identifier) name);
        //#elif MC >= 11900
        var found = mc().getResourceManager().getResource((ResourceLocation) name);
        //#else
        return mc().getResourceManager().getResource((ResourceLocation) name).getInputStream();
        //#endif
        //#if MC >= 11900
        return found.isPresent() ? found.get().open() : null;
        //#endif
    }

    /** Menu clicks use the game sound, including any resource pack override. */
    public static void play(String name) {
        mc().getSoundManager().play(sound(name));
    }

    public static net.minecraft.client.resources.sounds.SoundInstance sound(String name) {
        if ("click".equals(name)) {
            var click = net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK;
            //#if MC >= 260400
            return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(click);
            //#else
            return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(click, 1);
            //#endif
        }
        float volume = "techno".equals(name) ? 1 : .25f;
        //#if MC >= 11903
        var sound = net.minecraft.sounds.SoundEvent.createVariableRangeEvent(id("atw", name));
        //#else
        var sound = new net.minecraft.sounds.SoundEvent(id("atw", name));
        //#endif
        //#if MC >= 260400
        return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.core.Holder.direct(sound), 1, volume);
        //#else
        return net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(sound, 1, volume);
        //#endif
    }

    /** The game starts in a small window and only then fills the screen. */
    public static boolean fullScreenPending() {
        //#if MC >= 260300
        return mc().options.fullscreen().get() && !mc().getWindow().isExclusiveFullscreen() && mc().getWindow().getWidth() < 1600;
        //#else
        return fullScreenWanted() && !mc().getWindow().isFullscreen();
        //#endif
    }

    public static boolean fullScreenWanted() {
        //#if MC >= 11900
        return mc().options.fullscreen().get();
        //#else
        return mc().options.fullscreen;
        //#endif
    }

    public static String serverName() {
        ServerData data = mc().getCurrentServer();
        return data == null || data.name == null ? "" : data.name;
    }

    public static String worldName() {
        return mc().getSingleplayerServer() == null ? "" : mc().getSingleplayerServer().getWorldData().getLevelName();
    }

    /** Presses and lets go of a key, as the player would. key is this Minecraft's own number. */
    public static void press(int key) {
        //#if MC >= 12109
        long window = mc().getWindow().handle();
        //#else
        long window = mc().getWindow().getWindow();
        //#endif
        for (int action = 1; action >= 0; action--) {
            //#if MC >= 260400
            mc().keyboardHandler.keyPress(window, action, new net.minecraft.client.input.KeyEvent(key, 0, 0, false));
            //#elif MC >= 12109
            ((com.atw.modern.mixin.KeyboardAccess) mc().keyboardHandler).atw$press(window, action, new net.minecraft.client.input.KeyEvent(key, 0, 0));
            //#else
            mc().keyboardHandler.keyPress(window, key, 0, action, 0);
            //#endif
        }
    }

    /** Whether the game's loading screen is over everything. */
    public static boolean loading() {
        //#if MC >= 260200
        return mc().gui.overlay() != null;
        //#else
        return mc().getOverlay() != null;
        //#endif
    }

    /** Takes the loading screen away without its fade. */
    public static void endLoading() {
        //#if MC >= 260200
        mc().gui.setOverlay(null);
        //#else
        mc().setOverlay(null);
        //#endif
    }

    /** The interface at the size that is set now. */
    public static void resizeInterface() {
        //#if MC >= 260100
        mc().resizeGui();
        //#else
        mc().resizeDisplay();
        //#endif
    }

    /** Builds what is seen of the world anew. */
    public static void rebuildWorld() {
        //#if MC >= 260200
        if (mc().levelExtractor != null) mc().levelExtractor.allChanged();
        //#else
        if (mc().levelRenderer != null) mc().levelRenderer.allChanged();
        //#endif
    }

    /** Whether the player may use the commands of an operator. */
    public static boolean operator() {
        if (mc().player == null) return false;
        //#if MC >= 12111
        return mc().player.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
        //#else
        return mc().player.hasPermissions(2);
        //#endif
    }

    /** For tests: what the wheel and the keyboard would send to the open screen. */
    public static void wheel(double by) {
        //#if MC >= 12002
        screen().mouseScrolled(1, 1, 0, by);
        //#else
        screen().mouseScrolled(1, 1, by);
        //#endif
    }

    /**
     * Since 26.3 (SDL3) the game hears no letters, only keys, until somebody asks for them. Minecraft's own fields do so when they are clicked, and ours
     * have to as well. field is who asks; one that is no longer the last to have asked stops nothing.
     */
    public static void typing(Object field, boolean on) {
        //#if MC >= 260300
        mc().textInputManager().onTextInputFocusChange(field, on);
        //#elif MC < 11903
        // Held keys repeat only for who asks.
        mc().keyboardHandler.setSendRepeatsToGui(on);
        //#endif
    }

    /** Nobody of ours asks for letters any more: the screen is closed. */
    public static void stopTyping() {
        //#if MC >= 260300
        mc().textInputManager().stopTextInput();
        //#elif MC < 11903
        mc().keyboardHandler.setSendRepeatsToGui(false);
        //#endif
    }

    public static void type(char c) {
        //#if MC >= 260100
        screen().charTyped(new net.minecraft.client.input.CharacterEvent(c));
        //#elif MC >= 12109
        screen().charTyped(new net.minecraft.client.input.CharacterEvent(c, 0));
        //#else
        screen().charTyped(c, 0);
        //#endif
    }
}
