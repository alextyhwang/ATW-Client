package com.atw.modern.game;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.resources.language.LanguageInfo;
import net.minecraft.client.resources.language.LanguageManager;

/** Minecraft's languages. A new one is loaded when the player leaves the settings, because that takes a moment. */
public final class Languages {
    private static String wanted;

    private Languages() {}

    private static LanguageManager manager() { return Mc.mc().getLanguageManager(); }

    private static String current() {
        //#if MC >= 11904
        return manager().getSelected();
        //#else
        return manager().getSelected().getCode();
        //#endif
    }

    /** Only English titles have capitals that our rows do without. */
    public static boolean english() { return current().startsWith("en_"); }

    /** The one in use comes first. */
    public static List<Setting> all() {
        List<Setting> all = new ArrayList<>();
        //#if MC >= 11904
        manager().getLanguages().forEach((code, language) -> add(all, code, language.name(), language.region()));
        //#else
        for (LanguageInfo language : manager().getLanguages()) add(all, language.getCode(), language.getName(), language.getRegion());
        //#endif
        return all;
    }

    private static void add(List<Setting> all, String code, String name, String region) {
        all.add(code.equals(current()) ? 0 : all.size(), new Setting(Setting.Kind.PICK, "language." + code, name) {
            @Override public boolean on() { return code.equals(wanted == null ? current() : wanted); }

            @Override public String value() { return region; }

            @Override public String text() { return code.equals(current()) ? "" : "It changes when you leave the settings."; }

            @Override public void press() { wanted = code.equals(current()) ? null : code; }
        });
    }

    /** True when a new one is being loaded. */
    static boolean apply() {
        if (wanted == null) return false;
        String code = wanted;
        wanted = null;
        //#if MC >= 11904
        manager().setSelected(code);
        //#else
        for (LanguageInfo language : manager().getLanguages()) if (language.getCode().equals(code)) manager().setSelected(language);
        //#endif
        GameOptions.options().languageCode = code;
        GameOptions.options().save();
        Mc.mc().reloadResourcePacks();
        return true;
    }
}
