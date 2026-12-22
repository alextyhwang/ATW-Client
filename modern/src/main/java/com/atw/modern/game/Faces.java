package com.atw.modern.game;

import com.mojang.authlib.GameProfile;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Skins by account, loaded by the game. Null until they are there, and for good without a connection. */
public final class Faces {
    private static final Map<UUID, Object> FOUND = new HashMap<>();
    private static final java.util.Set<UUID> ASKED = new java.util.HashSet<>();
    private static Object changed;
    private static String changedFor;

    private Faces() {}

    /** The Skin page changed what this account wears. */
    public static void changed(Object skin) {
        changed = skin;
        changedFor = Mc.userId();
    }

    public static Object own() {
        if (changed != null && Mc.userId().equals(changedFor)) return changed;
        return of(id(Mc.userId()), Mc.mc().getUser().getName());
    }

    public static UUID id(String text) {
        try {
            return UUID.fromString(text.replace("-", "").replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5"));
        } catch (RuntimeException unusual) {
            return new UUID(0, 0);
        }
    }

    public static Object of(UUID id, String name) {
        // Offline names have a made-up id that no server knows.
        if (id.version() != 4 || !ASKED.add(id)) return FOUND.get(id);
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            GameProfile profile = profile(id, name);
            Mc.mc().execute(() -> com.atw.modern.Atw.guard("Face", () -> skin(id, profile)));
        });
        return null;
    }

    private static GameProfile profile(UUID id, String name) {
        //#if MC >= 12109
        var found = Mc.mc().services().sessionService().fetchProfile(id, true);
        return found == null ? new GameProfile(id, name) : found.profile();
        //#elif MC >= 12002
        var found = Mc.mc().getMinecraftSessionService().fetchProfile(id, true);
        return found == null ? new GameProfile(id, name) : found.profile();
        //#else
        return Mc.mc().getMinecraftSessionService().fillProfileProperties(new GameProfile(id, name), true);
        //#endif
    }

    private static void skin(UUID id, GameProfile profile) {
        //#if MC >= 12109
        Mc.mc().getSkinManager().get(profile).thenAccept(skin -> skin.ifPresent(s -> FOUND.put(id, s.body().texturePath())));
        //#elif MC >= 12104
        Mc.mc().getSkinManager().getOrLoad(profile).thenAccept(skin -> skin.ifPresent(s -> FOUND.put(id, s.texture())));
        //#elif MC >= 12002
        Mc.mc().getSkinManager().getOrLoad(profile).thenAccept(skin -> FOUND.put(id, skin.texture()));
        //#else
        Mc.mc().getSkinManager().registerSkins(profile, (type, location, texture) -> {
            if (type == com.mojang.authlib.minecraft.MinecraftProfileTexture.Type.SKIN) FOUND.put(id, location);
        }, false);
        //#endif
    }
}
