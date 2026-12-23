package com.atw.modern.cit;

import com.atw.modern.Part;
import com.atw.modern.game.Mc;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.util.datafix.fixes.ItemIdFix;
import net.minecraft.util.datafix.fixes.ItemStackTheFlatteningFix;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
//#if MC >= 12005
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.ItemEnchantments;
//#else
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
//#endif
//#if MC >= 11903
import net.minecraft.core.registries.BuiltInRegistries;
//#else
import net.minecraft.core.Registry;
//#endif
//#if MC < 12104
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
//#endif

/**
 * Custom item textures as MCPatcher and OptiFine have them: assets/minecraft/{mcpatcher,optifine}/cit.
 *
 * When packs load, every rule becomes an ordinary item model (Maker) in a pack of our own that the game loads with the
 * others. While playing, a stack is looked up by its item; almost all items end there. For the rest the answer
 * is kept on the stack until its name, lore, damage, count or enchantments change.
 */
public final class Cit {
    /** Color for titles that Minecraft draws in dark gray, from the pack (assets/atw/look.json), or -1. */
    public static volatile int title = -1;

    private static volatile State active;
    private static State next;

    private Cit() {}

    private static final class Choice {
        final Rule rule;
        final boolean askDamage;
        final Object model;

        Choice(Rule rule, boolean askDamage, Object model) {
            this.rule = rule;
            this.askDamage = askDamage;
            this.model = model;
        }
    }

    private static final class State {
        final Map<Item, Choice[]> items = new IdentityHashMap<>();
        final Set<String> models = new LinkedHashSet<>();
        int title = -1;
    }

    /** What a stack was when it was last looked at. */
    public static final class Memo {
        private State state;
        private Object name, lore, enchantments, model;
        private int damage, count;
    }

    // ---- loading

    /** The packs the game is about to load, with ours behind them if any of them has rules. */
    public static List<PackResources> with(List<PackResources> packs) {
        next = new State();
        try {
            return prepare(packs);
        } catch (RuntimeException e) {
            System.out.println("[ATW] Custom item textures failed: " + e);
            next = new State();
            return packs;
        }
    }

    public static void loaded(boolean good) {
        State state = next;
        title = good && state != null ? state.title : -1;
        active = good && state != null && !state.items.isEmpty() ? state : null;
    }

    /** Names of the models the game has to bake besides its own; up to 1.21.3 it only bakes what it is told. */
    public static Set<String> models() {
        return next == null ? Collections.emptySet() : next.models;
    }

    private static List<PackResources> prepare(List<PackResources> packs) {
        long start = System.nanoTime();
        look(packs);
        Map<String, Integer> found = new TreeMap<>();              // rule -> the highest pack that has it
        List<PackResources> own = new ArrayList<>();               // mods bring many packs without a file for Minecraft itself
        for (PackResources pack : packs) if (pack.getNamespaces(PackType.CLIENT_RESOURCES).contains("minecraft")) own.add(pack);
        for (int i = 0; i < own.size(); i++)
            for (String folder : new String[] {"mcpatcher/cit", "optifine/cit"})
                for (String path : CitPack.list(own.get(i), folder)) if (path.endsWith(".properties") && !path.endsWith("/cit.properties")) found.put(path, i);
        if (found.isEmpty()) return packs;
        Map<String, byte[]> seen = new HashMap<>();
        Maker maker = new Maker(path -> {
            if (seen.containsKey(path)) return seen.get(path);
            byte[] data = null;
            for (int i = own.size() - 1; i >= 0 && data == null; i--) data = CitPack.read(own.get(i), "minecraft", path);
            seen.put(path, data);
            return data;
        }, definitions());
        List<Rule> rules = new ArrayList<>();
        int skipped = 0;
        for (Map.Entry<String, Integer> e : found.entrySet()) {
            try {
                Properties values = new Properties();
                values.load(new InputStreamReader(new ByteArrayInputStream(CitPack.read(own.get(e.getValue()), "minecraft", e.getKey())), StandardCharsets.UTF_8));
                Rule rule = Rule.read(e.getKey(), values);
                if (rule != null) rules.add(rule);
                else skipped++;
            } catch (Exception x) {
                System.out.println("[ATW] Custom item texture " + e.getKey() + " is left out: " + x.getMessage());
            }
        }
        Collections.sort(rules);
        Map<Item, List<Choice>> items = new IdentityHashMap<>();
        for (Rule rule : rules) {
            boolean any = false;
            for (String id : rule.items) {
                boolean[] ask = {true};
                for (String today : names(id, rule.damage, ask)) {
                    Item item = item(today);
                    if (item == null) continue;
                    String made = maker.model(rule, today);
                    if (made == null) continue;
                    any = true;
                    items.computeIfAbsent(item, k -> new ArrayList<>()).add(new Choice(rule, ask[0], reference(made)));
                    next.models.add(made);
                }
            }
            if (!any) System.out.println("[ATW] Custom item texture " + rule.path + " has no item or picture in this version");
        }
        items.forEach((item, list) -> next.items.put(item, list.toArray(new Choice[0])));
        System.out.println("[ATW] Custom item textures: " + rules.size() + " rules for " + items.size() + " items, " + maker.made.size() + " files in " + (System.nanoTime() - start) / 1000000
            + " ms" + (skipped > 0 ? "; " + skipped + " for armor or enchantments left out" : ""));
        if (items.isEmpty()) return packs;
        List<PackResources> all = new ArrayList<>(packs);
        all.add(new CitPack(maker.made));
        return all;
    }

    /** The title color belongs to the pack that also draws the screens. */
    private static void look(List<PackResources> packs) {
        for (int i = packs.size() - 1; i >= 0; i--) {
            byte[] data = CitPack.read(packs.get(i), "atw", "look.json");
            if (data != null) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"title\"\\s*:\\s*\"#([0-9a-fA-F]{6})\"").matcher(new String(data, StandardCharsets.UTF_8));
                if (m.find()) next.title = Integer.parseInt(m.group(1), 16);
                return;
            }
            if (CitPack.read(packs.get(i), "minecraft", "textures/gui/container/generic_54.png") != null) return;
        }
    }

    private static boolean definitions() {
        //#if MC >= 12104
        return true;
        //#else
        return false;
        //#endif
    }

    // ---- items of 1.8 and today

    /** Today's names for an item of a rule. Old kinds that were told apart by damage are items of their own now. */
    static Set<String> names(String id, int[][] damage, boolean[] askDamage) {
        Set<String> out = new LinkedHashSet<>(), kinds = new LinkedHashSet<>();
        String name = id;
        if (!id.isEmpty() && id.chars().allMatch(Character::isDigit)) {
            name = ItemIdFix.getItem(Integer.parseInt(id));
            name = name == null ? "" : name.substring(name.indexOf(':') + 1);
        }
        boolean anyBed = name.equals("bed");                         // 1.8 had one bed; servers of any age may send any color
        for (int kind = 0; kind < 16; kind++) {
            String now = ItemStackTheFlatteningFix.updateItem("minecraft:" + name, kind);
            if (now == null) continue;
            kinds.add(now);
            if (damage == null || anyBed || Rule.in(damage, kind)) today(name, kind, now.substring(now.indexOf(':') + 1), out);
        }
        if (kinds.size() > 1) askDamage[0] = false;
        else today(name, 0, kinds.isEmpty() ? name : kinds.iterator().next().substring(10), out);
        out.add(name);
        return out;
    }

    /** Names changed again after 1.13. */
    private static void today(String old, int kind, String name, Set<String> out) {
        out.add(name);
        String[] renamed = {"sign oak_sign", "rose_red red_dye", "cactus_green green_dye", "dandelion_yellow yellow_dye", "grass short_grass", "zombie_pigman_spawn_egg zombified_piglin_spawn_egg"};
        for (String pair : renamed) if (pair.startsWith(name + " ")) out.add(pair.substring(name.length() + 1));
        if (old.equals("dye")) {
            String[] own = {"0 black_dye", "3 brown_dye", "4 blue_dye", "15 white_dye"};
            for (String pair : own) if (pair.startsWith(kind + " ")) out.add(pair.substring(pair.indexOf(' ') + 1));
        }
    }

    private static Item item(String name) {
        if (!name.matches("[a-z0-9_./-]+")) return null;
        //#if MC >= 12102
        return BuiltInRegistries.ITEM.containsKey(Mc.id("minecraft", name)) ? BuiltInRegistries.ITEM.getValue(Mc.id("minecraft", name)) : null;
        //#elif MC >= 11903
        return BuiltInRegistries.ITEM.containsKey(Mc.id("minecraft", name)) ? BuiltInRegistries.ITEM.get(Mc.id("minecraft", name)) : null;
        //#else
        return Registry.ITEM.containsKey(Mc.id("minecraft", name)) ? Registry.ITEM.get(Mc.id("minecraft", name)) : null;
        //#endif
    }

    // ---- looking up

    /** The model a stack should have instead of its own, or null. Since 1.21.4 its name, before that the model. */
    public static Object find(ItemStack stack) {
        State state = active;
        if (state == null) return null;
        Choice[] choices = state.items.get(stack.getItem());
        if (choices == null || Part.TEXTURES.broken()) return null;
        try {
            Object model = pick(state, choices, stack);
            Part.TEXTURES.fine();
            return model;
        } catch (Throwable t) {
            Part.TEXTURES.failed(t);
            return null;
        }
    }

    private static Object pick(State state, Choice[] choices, ItemStack stack) {
        Memo memo = ((CitStack) (Object) stack).atw$cit();
        //#if MC >= 12005
        Object name = stack.get(DataComponents.CUSTOM_NAME), lore = stack.get(DataComponents.LORE), enchantments = stack.get(DataComponents.ENCHANTMENTS);
        //#else
        CompoundTag tag = stack.getTag(), display = tag != null && tag.contains("display", 10) ? tag.getCompound("display") : null;
        Object name = display == null ? null : display.get("Name"), lore = display == null ? null : display.get("Lore"), enchantments = tag == null ? null : tag.get("Enchantments");
        //#endif
        int damage = stack.getDamageValue(), count = stack.getCount();
        if (memo == null) ((CitStack) (Object) stack).atw$cit(memo = new Memo());
        else if (memo.state == state && memo.name == name && memo.lore == lore && memo.enchantments == enchantments && memo.damage == damage && memo.count == count) return memo.model;
        memo.state = state;
        memo.name = name;
        memo.lore = lore;
        memo.enchantments = enchantments;
        memo.damage = damage;
        memo.count = count;
        memo.model = null;
        Facts facts = new Facts(stack, name, lore);
        for (Choice choice : choices) {
            if (choice.rule.fits(facts, choice.askDamage)) {
                memo.model = finished(choice.model);
                break;
            }
        }
        return memo.model;
    }

    private static Object reference(String made) {
        //#if MC >= 12104
        return Mc.id(Maker.SPACE, made);
        //#elif MC >= 12100
        return ModelResourceLocation.inventory(Mc.id(Maker.SPACE, made));
        //#else
        return new ModelResourceLocation(Mc.id(Maker.SPACE, made), "inventory");
        //#endif
    }

    private static Object finished(Object reference) {
        //#if MC >= 12104
        return reference;
        //#else
        BakedModel model = Mc.mc().getModelManager().getModel((ModelResourceLocation) reference);
        return model == Mc.mc().getModelManager().getMissingModel() ? null : model;
        //#endif
    }

    private static final class Facts implements Rule.Stack {
        private final ItemStack stack;
        private final Object name, lore;
        private String nameText;
        private List<String> loreText;

        Facts(ItemStack stack, Object name, Object lore) {
            this.stack = stack;
            this.name = name;
            this.lore = lore;
        }

        @Override
        public String name() {
            if (name == null || nameText != null) return nameText;
            //#if MC >= 12005
            return nameText = legacy((Component) name);
            //#else
            return nameText = legacy(stack.getHoverName());
            //#endif
        }

        @Override
        public List<String> lore() {
            if (loreText != null) return loreText;
            loreText = new ArrayList<>();
            //#if MC >= 12005
            if (lore != null) for (Component line : ((ItemLore) lore).lines()) loreText.add(legacy(line));
            //#else
            if (lore instanceof ListTag) {
                for (int i = 0; i < ((ListTag) lore).size(); i++) {
                    String text = ((ListTag) lore).getString(i);
                    try {
                        Component line = Component.Serializer.fromJson(text);
                        loreText.add(line == null ? text : legacy(line));
                    } catch (RuntimeException e) {
                        loreText.add(text);
                    }
                }
            }
            //#endif
            return loreText;
        }

        @Override
        public int damage() {
            return stack.getDamageValue();
        }

        @Override
        public int maxDamage() {
            return stack.getMaxDamage();
        }

        @Override
        public int count() {
            return stack.getCount();
        }

        @Override
        public Map<String, Integer> enchantments() {
            Map<String, Integer> out = new HashMap<>();
            //#if MC >= 12005
            for (var type : List.of(DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS)) {
                ItemEnchantments list = stack.get(type);
                if (list != null) for (var e : list.entrySet()) out.put(e.getKey().unwrapKey().map(Cit::path).orElse(""), e.getIntValue());
            }
            //#else
            CompoundTag tag = stack.getTag();
            if (tag != null) for (String key : new String[] {"Enchantments", "StoredEnchantments"}) {
                ListTag list = tag.getList(key, 10);
                for (int i = 0; i < list.size(); i++) out.put(list.getCompound(i).getString("id").replace("minecraft:", ""), list.getCompound(i).getInt("lvl"));
            }
            //#endif
            return out;
        }
    }

    //#if MC >= 12111
    private static String path(net.minecraft.resources.ResourceKey<?> key) {
        return key.identifier().getPath();
    }
    //#elif MC >= 12005
    private static String path(net.minecraft.resources.ResourceKey<?> key) {
        return key.location().getPath();
    }
    //#endif

    static String legacy(Component text) {
        Legacy out = new Legacy();
        FormattedText.StyledContentConsumer<Object> each = (style, part) -> {
            out.add(part, style.getColor() == null ? -1 : style.getColor().getValue(), (style.isObfuscated() ? 1 : 0) | (style.isBold() ? 2 : 0) | (style.isStrikethrough() ? 4 : 0)
                | (style.isUnderlined() ? 8 : 0) | (style.isItalic() ? 16 : 0));
            return java.util.Optional.empty();
        };
        //#if MC >= 260400
        text.visit(each, null, Style.EMPTY);
        //#else
        text.visit(each, Style.EMPTY);
        //#endif
        return out.toString();
    }
}
