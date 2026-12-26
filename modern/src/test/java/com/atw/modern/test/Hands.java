//#only MC >= 260200 || MC == 12111
package com.atw.modern.test;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;

/** Everything a hand can hold that is drawn in a way of its own, for pictures of the copies beside the game's way: the step "hands", after the players are there. */
public final class Hands {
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

    /** The same things in the hands of armor stands, which never sway: here two pictures can be the same to the last pixel, but for what shines. */
    static void stands(net.minecraft.client.multiplayer.ClientLevel level, double x, double y, double z) {
        for (int i = 0; i < THINGS.length; i++) {
            String what = THINGS[i], name = what.replaceAll("[*!#-]", "");
            var stand = new net.minecraft.world.entity.decoration.ArmorStand(level, x + (i % 9 - 4) * 1.5, y + (3 - i / 9) * 2.1 - 3, z + 5);
            stand.setId(-700 - i);
            stand.setShowArms(true);
            stand.setNoGravity(true);
            stand.setYRot(140 + i * 17 % 80);
            stand.setYBodyRot(stand.getYRot());
            stand.yBodyRotO = stand.yRotO = stand.getYRot();
            ItemStack stack = new ItemStack(item(name));
            if (what.contains("*")) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            if (what.contains("#")) stack.set(DataComponents.DYED_COLOR, new DyedItemColor(0x3F76E4 + i * 0x1F0A03));
            stand.setItemSlot(what.contains("-") ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND, stack);
            if (i % 3 == 0) stand.setItemSlot(EquipmentSlot.HEAD, new ItemStack(item(new String[]{"carved_pumpkin", "stone", "oak_leaves"}[i / 3 % 3])));
            level.addEntity(stand);
        }
    }

    private static Item item(String name) { return net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.withDefaultNamespace(name)); }

    /** A switch of a mod: CLASS FIELD true or false. */
    static void set(String[] w) throws ReflectiveOperationException { Class.forName(w[0]).getField(w[1]).setBoolean(null, Boolean.parseBoolean(w[2])); }

    /** In every tick: arms sway with a player's age, and two pictures shall be of the same moment. */
    static void hold() { for (RemotePlayer p : HELD) p.tickCount = 40; }

    /** With the step "poses": every made-up player looks another way that a body can look, and stands still in it, so that two pictures can be the same. */
    static boolean poses;

    public static void pose(net.minecraft.client.renderer.entity.state.AvatarRenderState s) {
        if (!poses) return;
        s.ageInTicks = 40;
        if (s.id > -1000) return;
        int which = -1000 - s.id;
        s.walkAnimationPos = which;
        switch (which % 24) {
            case 0: break;
            case 1: s.hasRedOverlay = true; break;
            case 2: s.isFullyFrozen = true; break;
            case 3: s.isCrouching = true; s.pose = net.minecraft.world.entity.Pose.CROUCHING; break;
            case 4: s.isVisuallySwimming = true; s.swimAmount = 1; s.xRot = 20; s.pose = net.minecraft.world.entity.Pose.SWIMMING; break;
            case 5: s.isPassenger = true; break;
            case 6: s.pose = net.minecraft.world.entity.Pose.SLEEPING; break;
            case 7: s.isUpsideDown = true; break;
            case 8: s.isInvisible = true; s.isInvisibleToPlayer = false; break;
            case 9: s.isInvisible = s.isInvisibleToPlayer = true; break;
            case 10: s.isSpectator = true; break;
            case 11: s.showHat = s.showJacket = s.showLeftSleeve = s.showRightPants = false; break;
            case 12: s.arrowCount = 6; s.stingerCount = 3; break;
            case 13: s.isBaby = true; break;
            case 14: s.isFallFlying = true; s.fallFlyingTimeInTicks = 20; s.pose = net.minecraft.world.entity.Pose.FALL_FLYING; break;
            case 15: s.walkAnimationSpeed = 1; break;
            case 16: s.deathTime = 8; s.hasRedOverlay = true; break;
            case 17: s.scale = 1.6F; break;
            case 18: s.isAutoSpinAttack = true; s.pose = net.minecraft.world.entity.Pose.SPIN_ATTACK; break;
            case 19: s.outlineColor = 0xFF40C040; break;
            case 20: s.xRot = 70; s.yRot = 60; break;
            case 21: s.lightCoords = 0x300010; break;
            case 22: s.displayFireAnimation = true; break;
            default: s.isCrouching = true; s.walkAnimationSpeed = 0.7F;
        }
    }

    /** Armor stands as servers use them: small, without a plate, turned in every joint, or not there but for what they wear. */
    static void turned(net.minecraft.client.multiplayer.ClientLevel level, double x, double y, double z) {
        for (int i = 0; i < 18; i++) {
            var stand = new net.minecraft.world.entity.decoration.ArmorStand(level, x + (i % 9 - 4) * 1.5, y + (1 - i / 9) * 2.1 - 1, z + 5);
            stand.setId(-800 - i);
            stand.setNoGravity(true);
            stand.setShowArms(i % 2 == 0);
            stand.setNoBasePlate(i % 3 == 0);
            byte flags = stand.getEntityData().get(net.minecraft.world.entity.decoration.ArmorStand.DATA_CLIENT_FLAGS);
            if (i % 4 == 1) stand.getEntityData().set(net.minecraft.world.entity.decoration.ArmorStand.DATA_CLIENT_FLAGS, (byte) (flags | net.minecraft.world.entity.decoration.ArmorStand.CLIENT_FLAG_SMALL));
            stand.setHeadPose(new net.minecraft.core.Rotations(i * 11 % 60, i * 23 % 90, i * 7 % 40));
            stand.setBodyPose(new net.minecraft.core.Rotations(i * 5 % 20, 0, i * 3 % 15));
            stand.setRightArmPose(new net.minecraft.core.Rotations(-i * 19 % 170, i * 13 % 50, 0));
            stand.setLeftLegPose(new net.minecraft.core.Rotations(i * 17 % 60, 0, -10));
            stand.setYRot(120 + i * 37 % 120);
            stand.setYBodyRot(stand.getYRot());
            stand.yBodyRotO = stand.yRotO = stand.getYRot();
            stand.setInvisible(i % 7 == 6);
            level.addEntity(stand);
        }
    }
}
