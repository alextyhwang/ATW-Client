package com.atw.rebrand.skin;

/** The heading style of the 1.8.9 options page, for the shared Packs page. */
final class OptionsPage {
    private OptionsPage() {}

    static void heading(String text, float x, float y) { Page.text(text, x + 2, y + 8, 17, Surface.QUIET); }
}
