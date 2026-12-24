package com.atw.rebrand.skin;

import com.atw.rebrand.ATWRebrand;
import com.atw.rebrand.look.Look;
import com.atw.rebrand.look.SkinImage;
import java.lang.reflect.Field;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;
import net.weavemc.api.event.EventBus;
import net.weavemc.api.event.TickEvent;

/**
 * Shows a changed skin or cape on the player right away. A server keeps handing out the look it saw
 * at login, so this replaces it for our own player, on this screen only. Nothing runs before a change.
 */
final class LookInGame {
    private static boolean listening, failed, skinChanged, capeChanged;
    private static ResourceLocation skin, cape;
    private static String owner, arms;
    private static Field skinField, capeField, armsField;

    private LookInGame() {}

    /** Called from the page's worker. */
    static void show(Look.Change change) {
        Minecraft.getMinecraft().addScheduledTask(() -> {
            if (failed) return;
            try { accept(Minecraft.getMinecraft(), change); }
            catch (ReflectiveOperationException | RuntimeException | LinkageError error) { stop(error); }
        });
    }

    private static void accept(Minecraft game, Look.Change change) throws ReflectiveOperationException {
        if (skinField == null) {
            armsField = field("skinType");
            capeField = field("locationCape");
            skinField = field("locationSkin");
        }
        String now = game.getSession().getPlayerID();
        if (!now.equals(owner)) { skinChanged = capeChanged = false; owner = now; }
        if (change.skinChanged()) {
            UUID id = id(now);
            boolean stock = change.skin() == SkinImage.DEFAULT;
            skin = stock ? DefaultPlayerSkin.getDefaultSkin(id) : game.getTextureManager().getDynamicTextureLocation("atw_skin", new DynamicTexture(change.skin().picture));
            arms = stock ? DefaultPlayerSkin.getSkinType(id) : change.skin().slim ? "slim" : "default";
            skinChanged = true;
            Sprites.changed(skin);
        }
        if (change.capeChanged()) {
            cape = change.cape() == null ? null : game.getTextureManager().getDynamicTextureLocation("atw_cape", new DynamicTexture(change.cape()));
            capeChanged = true;
        }
        if (!listening) { listening = true; EventBus.subscribe(TickEvent.Post.class, LookInGame::tick); }
        tick(null);
    }

    private static Field field(String name) throws NoSuchFieldException {
        Field field = NetworkPlayerInfo.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** A lobby change brings a new entry with the old look, which also loads late; so look every tick. */
    private static void tick(TickEvent.Post event) {
        Minecraft game = Minecraft.getMinecraft();
        if (failed || game.thePlayer == null || game.getNetHandler() == null || !game.getSession().getPlayerID().equals(owner)) return;
        try {
            NetworkPlayerInfo info = game.getNetHandler().getPlayerInfo(game.thePlayer.getUniqueID());
            if (info == null) return;
            if (skinChanged && skinField.get(info) != skin) { skinField.set(info, skin); armsField.set(info, arms); }
            if (skinChanged && !arms.equals(armsField.get(info))) armsField.set(info, arms);
            if (capeChanged && capeField.get(info) != cape) capeField.set(info, cape);
        } catch (IllegalAccessException | RuntimeException error) { stop(error); }
    }

    private static void stop(Throwable error) {
        failed = true;
        ATWRebrand.log("Your new look shows after rejoining: " + error);
    }

    /** Sessions write the id without dashes. */
    static UUID id(String player) {
        try { return UUID.fromString(player.replace("-", "").replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5")); }
        catch (RuntimeException unusual) { return new UUID(0, 0); }
    }

    /** The launcher's sign-in over the game. */
    static void signIn() { SignIn.begin(); }

    static boolean signingIn() { return SignIn.running(); }
}
