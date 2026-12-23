package com.atw.rebrand.look;

/** Everything that can go wrong, in the words the page shows. Server text is never repeated. */
public enum Problem {
    SIGNED_OUT("You are not signed in. Sign in from the launcher to change your look."),
    EXPIRED("Minecraft did not accept your sign-in. Close the game and start it again from the launcher."),
    OFFLINE("Minecraft's servers could not be reached. Check your internet connection."),
    RATE_LIMITED("Too many changes in a short time."),
    NO_PROFILE("This account has no Minecraft profile yet."),
    FORBIDDEN("Minecraft does not allow this account to change its look right now."),
    PICTURE("Minecraft did not accept this skin. Try another file."),
    CAPE("This account cannot wear that cape."),
    SERVICE("Minecraft's skin service has a problem. Try again later.");

    public final String text;

    Problem(String text) { this.text = text; }
}
