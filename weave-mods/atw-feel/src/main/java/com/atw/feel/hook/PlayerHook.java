package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/** What the player does: hits, throws and blocks. */
public final class PlayerHook extends Hook {
    public PlayerHook() { super("net/minecraft/client/multiplayer/PlayerControllerMP"); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        Hooks.last(Hooks.find(node, "attackEntity", "(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/entity/Entity;)V"),
                Hooks.call("Hits", "attacked", "(Lnet/minecraft/entity/Entity;)V"), 2);
        Hooks.first(Hooks.find(node, "sendUseItem", "(Lnet/minecraft/entity/player/EntityPlayer;Lnet/minecraft/world/World;Lnet/minecraft/item/ItemStack;)Z"),
                Hooks.with(Hooks.call("Throws", "use", "(Lnet/minecraft/item/ItemStack;)V"), 3));
        Hooks.first(Hooks.find(node, "onStoppedUsingItem", "(Lnet/minecraft/entity/player/EntityPlayer;)V"), Hooks.with(Hooks.call("Throws", "release", "()V")));
        MethodNode place = Hooks.find(node, "onPlayerRightClick", "(Lnet/minecraft/client/entity/EntityPlayerSP;Lnet/minecraft/client/multiplayer/WorldClient;Lnet/minecraft/item/ItemStack;"
                + "Lnet/minecraft/util/BlockPos;Lnet/minecraft/util/EnumFacing;Lnet/minecraft/util/Vec3;)Z");
        Hooks.last(place, Hooks.call("Count", "placed", "()V"));
        Hooks.first(place, Hooks.with(Hooks.call("Count", "placing", "()V")));
    }
}
