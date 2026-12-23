package com.atw.modern.cit;

import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/** Matching and model making of the custom item textures, without Minecraft. Run by test_cit_rules.py. */
public class CitRulesTest {
    static int checks;

    static void check(boolean good, String what) {
        checks++;
        if (!good) throw new AssertionError(what);
    }

    static Rule rule(String path, String text) throws Exception {
        Properties p = new Properties();
        p.load(new StringReader(text));
        return Rule.read(path, p);
    }

    static Rule.Stack stack(String name, List<String> lore, int damage, int count, Map<String, Integer> enchantments) {
        return new Rule.Stack() {
            public String name() { return name; }
            public List<String> lore() { return lore; }
            public int damage() { return damage; }
            public int maxDamage() { return 100; }
            public int count() { return count; }
            public Map<String, Integer> enchantments() { return enchantments; }
        };
    }

    static Rule.Stack named(String name, String... lore) {
        return stack(name, List.of(lore), 0, 1, Collections.emptyMap());
    }

    static void refused(String text) {
        try {
            rule("optifine/cit/x.properties", text);
        } catch (Exception e) {
            checks++;
            return;
        }
        throw new AssertionError("should be refused: " + text);
    }

    public static void main(String[] args) throws Exception {
        // words
        check(Words.of("ipattern:*go back*").test("\u00a7aGo Back"), "ipattern ignores case");
        check(!Words.of("pattern:*go back*").test("\u00a7aGo Back"), "pattern does not");
        check(Words.of("pattern:Slot ?").test("Slot 7") && !Words.of("pattern:Slot ?").test("Slot 12"), "? is one letter");
        check(Words.of("ipattern:*eView *b[MVP*c+*b] *ePerks").test("\u00a7eView \u00a7b[MVP\u00a7c+\u00a7b] \u00a7ePerks"), "brackets and plus are letters");
        check(Words.of("iregex:(\u00a7c|\u00a7e)Heal Pool").test("\u00a7cHeal pool") && !Words.of("iregex:(\u00a7c|\u00a7e)Heal Pool").test("\u00a7aHeal Pool"), "regex fits the whole text");
        check(Words.of("a.c").test("a.c") && !Words.of("a.c").test("abc"), "plain words are literal");
        check(!Words.of("!ipattern:*x*").test("axb") && Words.of("!ipattern:*x*").test("ab"), "! turns it around");
        check(Words.wild("", "*") && Words.wild("", "") && !Words.wild("a", "") && Words.wild("aab", "*ab"), "edges of patterns");

        // text back to color codes
        Legacy l = new Legacy();
        l.add("Trap", 0x55FF55, 0);
        l.add(" #1", 0x55FF55, 2);
        l.add("!", -1, 0);
        check(l.toString().equals("\u00a7aTrap\u00a7l #1\u00a7r!"), "codes: " + l);
        l = new Legacy();
        l.add("plain", -1, 0);
        check(l.toString().equals("plain"), "no codes for plain text");
        l = new Legacy();
        l.add("A", 0xFF5555, 2);
        l.add("B", 0x55FFFF, 2);
        check(l.toString().equals("\u00a7c\u00a7lA\u00a7b\u00a7lB"), "a color ends the formats: " + l);

        // rules
        Rule shop = rule("optifine/cit/gui/armor.properties", "type=item\nitems=minecraft:chainmail_boots 305\ntexture.chainmail_boots=armor.png\nnbt.display.Name=ipattern:*\\u00A7aArmor*\nnbt.display.Lore.*=ipattern:*Click to view!*\nweight=2");
        check(shop.items.equals(List.of("chainmail_boots", "305")), "names and numbers: " + shop.items);
        check(shop.fits(named("\u00a7aArmor", "\u00a77Many", "\u00a7eClick to view!"), true), "any line of the lore");
        check(!shop.fits(named("\u00a7aArmor"), true) && !shop.fits(named(null, "\u00a7eClick to view!"), true), "all conditions count");
        Rule worn = rule("optifine/cit/worn.properties", "items=iron_sword\ndamage=50%-100%\nstackSize=1-\nenchantmentIDs=16 minecraft:unbreaking\nenchantmentLevels=2-3");
        check(worn.fits(stack(null, List.of(), 60, 4, Map.of("sharpness", 3)), true), "percent, open range, old enchantment number");
        check(!worn.fits(stack(null, List.of(), 40, 4, Map.of("sharpness", 3)), true) && worn.fits(stack(null, List.of(), 40, 4, Map.of("sharpness", 3)), false), "damage may already be part of the item");
        check(!worn.fits(stack(null, List.of(), 60, 4, Map.of("sharpness", 5, "looting", 2)), true), "level and kind belong together");
        check(rule("optifine/cit/hype.properties", "items=diamond").textures.get("").equals("./hype"), "a rule without a picture uses its own name");
        check(rule("optifine/cit/a.properties", "type=armor\nitems=diamond") == null, "armor is not ours");
        refused("texture=x.png");
        refused("items=diamond\nnbt.ExtraAttributes.id=HYPERION");
        refused("items=diamond\nnbt.display.Name=regex:(");
        List<Rule> order = new java.util.ArrayList<>(List.of(rule("a/b.properties", "items=x"), rule("a/a.properties", "items=x"), rule("a/c.properties", "items=x\nweight=1")));
        Collections.sort(order);
        check(order.get(0).path.equals("a/c.properties") && order.get(1).path.equals("a/a.properties"), "weight, then name");

        check(rule("a/solo.properties", "items=x").compareTo(rule("a/more/solo.properties", "items=x")) < 0, "a folder comes before the folders in it");

        // models
        Map<String, String> files = new HashMap<>();
        files.put("models/item/sword.json", "{\"parent\":\"minecraft:item/handheld\",\"textures\":{\"layer0\":\"minecraft:item/sword\"}}");
        files.put("models/item/handheld.json", "{\"parent\":\"item/generated\"}");
        files.put("models/item/wool.json", "{\"parent\":\"minecraft:block/wool\"}");
        files.put("models/item/paper.json", "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"minecraft:item/paper\"}}");
        files.put("models/item/bow.json", "{\"parent\":\"item/generated\",\"textures\":{\"layer0\":\"item/bow\"},\"overrides\":[{\"predicate\":{\"pulling\":1},\"model\":\"item/bow_pulling_0\"}]}");
        files.put("models/item/bow_pulling_0.json", "{\"parent\":\"item/bow\",\"textures\":{\"layer0\":\"item/bow_pulling_0\"}}");
        files.put("items/sword.json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"minecraft:item/sword\",\"tints\":[1]}}");
        files.put("items/bow.json", "{\"model\":{\"type\":\"minecraft:condition\",\"property\":\"p\",\"on_false\":{\"type\":\"minecraft:model\",\"model\":\"minecraft:item/bow\"},\"on_true\":{\"type\":\"minecraft:model\",\"model\":\"minecraft:item/bow_pulling_0\"}}}");
        files.put("items/head.json", "{\"model\":{\"type\":\"minecraft:special\",\"base\":\"minecraft:item/template_skull\",\"model\":{\"type\":\"minecraft:player_head\"}}}");
        files.put("models/item/template_skull.json", "{\"parent\":\"builtin/entity\"}");
        files.put("optifine/cit/a.png", "A");
        files.put("optifine/cit/a.png.mcmeta", "{}");
        files.put("optifine/cit/m.json", "{\"parent\":\"builtin/generated\",\"textures\":{\"layer0\":\"./a.png\"},\"display\":{\"firstperson\":{},\"gui\":{\"scale\":[2,2,2]}}}");
        files.put("optifine/cit/head.json", "{\"parent\":\"item/skull_char\",\"display\":{\"gui\":{\"rotation\":[1,2,3]}}}");
        Maker old = maker(files, false), now = maker(files, true);
        String text = text(old, "models/item/", old.model(rule("optifine/cit/r.properties", "items=sword\ntexture=./a.png"), "sword"));
        check(text.contains("item/handheld") && text.contains("atwcit:item/"), "a sword stays in the hand like a sword: " + text);
        check(old.made.keySet().stream().anyMatch(n -> n.endsWith(".png.mcmeta")), "moving pictures keep moving");
        text = text(old, "models/item/", old.model(rule("optifine/cit/r.properties", "items=wool\ntexture=a"), "wool"));
        check(text.contains("item/generated"), "a block becomes a flat picture: " + text);
        text = text(old, "models/item/", old.model(rule("optifine/cit/r.properties", "items=wool\ntexture=a.png\nmodel=item/paper"), "wool"));
        check(text.contains("\"parent\":\"minecraft:item/paper\"") && text.contains("layer0"), "a model of the game with our picture: " + text);
        text = text(old, "models/item/", old.model(rule("optifine/cit/r.properties", "items=wool\nmodel=./m.json"), "wool"));
        check(text.contains("minecraft:item/generated") && !text.contains("firstperson") && text.contains("gui"), "a model of the pack: " + text);
        text = text(old, "models/item/", old.model(rule("optifine/cit/r.properties", "items=bow\ntexture.bow_standby=a\ntexture.bow_pulling_0=a"), "bow"));
        check(text.contains("overrides") && text.contains("pulling"), "states of a bow: " + text);
        check(old.model(rule("optifine/cit/r.properties", "items=sword\ntexture=missing"), "sword") == null, "a missing picture leaves the item alone");
        text = text(now, "items/", now.model(rule("optifine/cit/r.properties", "items=sword\ntexture=a"), "sword"));
        check(text.contains("minecraft:model") && text.contains("tints"), "item definition: " + text);
        text = text(now, "items/", now.model(rule("optifine/cit/r.properties", "items=bow\ntexture.bow_standby=a\ntexture.bow_pulling_0=a"), "bow"));
        check(text.contains("minecraft:condition") && !text.contains("minecraft:item/bow"), "states of a bow today: " + text);
        text = text(now, "items/", now.model(rule("optifine/cit/r.properties", "items=head\nmodel=head.json"), "head"));
        check(text.contains("minecraft:special") && text.contains("\"base\":\"atwcit:item/"), "a head stays a head: " + text);
        System.out.println("ok, " + checks + " checks");
    }

    static Maker maker(Map<String, String> files, boolean definitions) {
        return new Maker(path -> files.containsKey(path) ? files.get(path).getBytes(StandardCharsets.UTF_8) : null, definitions);
    }

    static String text(Maker maker, String folder, String name) {
        check(name != null, "no model was made");
        return new String(maker.made.get(folder + name + ".json"), StandardCharsets.UTF_8);
    }
}
