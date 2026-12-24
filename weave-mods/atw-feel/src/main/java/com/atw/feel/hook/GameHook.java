package com.atw.feel.hook;

import net.weavemc.api.Hook;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

/** The mouse is read again after the FPS limit's sleep, and a click counts for the player of the click. */
public final class GameHook extends Hook {
    public GameHook() { super("net/minecraft/client/Minecraft"); }

    @Override public void transform(ClassNode node, AssemblerConfig config) {
        Hooks.first(Hooks.find(node, "runGameLoop", "()V"), Hooks.with(Hooks.call("Input", "frame", "()V")));
        Hooks.last(Hooks.find(node, "updateDisplay", "()V"), Hooks.call("Input", "updated", "()V"));
        MethodNode click = Hooks.find(node, "clickMouse", "()V");
        Hooks.last(click, Hooks.call("Press", "clicked", "()V"));
        Hooks.first(click, Hooks.with(Hooks.call("Press", "click", "()V")));
    }
}
