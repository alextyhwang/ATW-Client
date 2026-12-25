package com.atw.rebrand.look;

/** Who is signed in. The token has no getter outside this package and never shows up in text. */
public final class Account {
    final String id, token;

    /** id is the player's UUID without dashes, or empty. */
    public Account(String id, String token) {
        this.id = id == null ? "" : id.replace("-", "");
        this.token = token == null ? "" : token;
    }

    /** Offline sessions carry a short placeholder. Anything a header cannot hold is no token either. */
    public boolean signedIn() { return !id.isEmpty() && token.matches("[A-Za-z0-9._~+/=-]{20,8192}"); }

    @Override public String toString() { return "Account"; }
}
