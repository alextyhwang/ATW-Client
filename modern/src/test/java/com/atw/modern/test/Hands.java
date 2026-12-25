//#only MC == 260401 || MC == 12111
package com.atw.modern.test;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;

/** Everything a hand can hold that is drawn in a way of its own, for pictures of the copies beside the game's way: the step "hands", after the players are there. */
final class Hands {
    private static final List<RemotePlayer> HELD = new ArrayList<>();
    /** A star: it shines. A minus: in the left hand. An exclamation mark: in use. A number sign: dyed. */
    private static final String[] THINGS = {"diamond_sword", "diamond_sword*", "bow", "bow!", "shield", "shield!", "stone", "filled_map", "trident", "trident!", "spyglass", "spyglass!", "leather_helmet#",
            "leather_boots#*", "diamond_axe-", "netherite_pickaxe*-", "compass", "compass*", "clock*", "potion", "nether_star", "ender_pearl", "torch", "white_stained_glass", "slime_block", "player_head", "crossbow",
            "crossbow!", "mace*", "white_banner", "lantern", "prismarine", "golden_apple", "enchanted_golden_apple", "fishing_rod", "elytra"};

    private Hands() {}

    static void fill(List<RemotePlayer> players) {
        HELD.clear();
        for (int i = 0; i < players.size(); i++) {
            String what = THINGS[i % THINGS.length], name = what.replaceAll("[*!#-]", "");
            ItemStack stack = new ItemStack(item(name));
            if (what.contains("*")) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            if (what.contains("#")) stack.set(DataComponents.DYED_COLOR, new DyedItemColor(0x3F76E4 + i * 0x1F0A03));
            RemotePlayer p = players.get(i);
            p.setItemSlot(what.contains("-") ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND, stack);
            if (what.contains("!")) p.startUsingItem(InteractionHand.MAIN_HAND);
            HELD.add(p);
        }
    }

    private static Item item(String name) {
        for (var field : Items.class.getFields()) if (field.getName().equalsIgnoreCase(name)) try { if (field.get(null) instanceof Item item) return item; } catch (IllegalAccessException never) { }
        return Items.STICK;
    }

    /** In every tick: arms sway with a player's age, and two pictures shall be of the same moment. */
    static void hold() { for (RemotePlayer p : HELD) p.tickCount = 40; }
}
