package com.atw.modern.old;

import com.atw.modern.game.Mc;

public final class Session {
    public String getUsername() {
        return Mc.mc().getUser().getName();
    }

    public String getPlayerID() {
        return Mc.userId();
    }

    public String getToken() {
        return Mc.mc().getUser().getAccessToken();
    }
}
