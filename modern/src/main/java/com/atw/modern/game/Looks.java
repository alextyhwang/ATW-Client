package com.atw.modern.game;

//#if MC >= 12109
import net.minecraft.core.ClientAsset;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
//#elif MC >= 12002
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.resources.ResourceLocation;
//#endif

/**
 * What our own player wears since the last change on the Skin page, on this screen only. A server
 * keeps handing out the look it saw at login.
 */
public final class Looks {
    public static Object skin, cape;
    public static boolean slim, capeChanged;
    private static String owner;

    private Looks() {}

    public static void wear(Object texture, boolean slimArms) {
        own();
        skin = texture;
        slim = slimArms;
        Faces.changed(texture);
    }

    /** Null takes the cape off. */
    public static void wearCape(Object texture) {
        own();
        cape = texture;
        capeChanged = true;
    }

    private static void own() {
        if (Mc.userId().equals(owner)) return;
        owner = Mc.userId();
        skin = cape = null;
        capeChanged = false;
    }

    public static boolean changed(Object player) {
        return owner != null && player == Mc.mc().player && owner.equals(Mc.userId());
    }

    //#if MC >= 12109
    private static ClientAsset.Texture asset(Object name) {
        //#if MC >= 12111
        var id = (net.minecraft.resources.Identifier) name;
        //#else
        var id = (net.minecraft.resources.ResourceLocation) name;
        //#endif
        return new ClientAsset.ResourceTexture(id, id);
    }

    public static PlayerSkin with(PlayerSkin was) {
        return new PlayerSkin(skin == null ? was.body() : asset(skin), !capeChanged ? was.cape() : cape == null ? null : asset(cape), !capeChanged ? was.elytra() : cape == null ? null : asset(cape),
                skin == null ? was.model() : slim ? PlayerModelType.SLIM : PlayerModelType.WIDE, was.secure());
    }
    //#elif MC >= 12002
    public static PlayerSkin with(PlayerSkin was) {
        return new PlayerSkin(skin == null ? was.texture() : (ResourceLocation) skin, was.textureUrl(), !capeChanged ? was.capeTexture() : (ResourceLocation) cape,
                !capeChanged ? was.elytraTexture() : (ResourceLocation) cape, skin == null ? was.model() : slim ? PlayerSkin.Model.SLIM : PlayerSkin.Model.WIDE, was.secure());
    }
    //#endif
}
