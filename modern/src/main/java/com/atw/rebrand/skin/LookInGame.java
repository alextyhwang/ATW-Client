package com.atw.rebrand.skin;

import com.atw.modern.game.Faces;
import com.atw.modern.game.Looks;
import com.atw.modern.game.Mc;
import com.atw.modern.game.Pixels;
import com.atw.rebrand.look.Look;
import com.atw.rebrand.look.SkinImage;
import java.util.UUID;

/** Shows a changed skin or cape on the player right away. */
final class LookInGame {
    private static int made;

    private LookInGame() {}

    /** Called from the page's worker. */
    static void show(Look.Change change) {
        Mc.mc().execute(() -> com.atw.modern.Atw.guard("New look", () -> {
            if (change.skinChanged()) {
                UUID id = id(Mc.userId());
                if (change.skin() == SkinImage.DEFAULT) Looks.wear(Mc.stockSkin(id), Mc.stockSlim(id));
                else Looks.wear(Pixels.of("worn/skin" + made++, change.skin().picture).id, change.skin().slim);
            }
            if (change.capeChanged()) Looks.wearCape(change.cape() == null ? null : Pixels.of("worn/cape" + made++, change.cape()).id);
        }));
    }

    static UUID id(String player) { return Faces.id(player); }

    /** The launcher's sign-in over the game. */
    static void signIn() { com.atw.modern.link.Bridge.addAccount(); }

    static boolean signingIn() { return com.atw.modern.link.Bridge.signingIn(); }
}
