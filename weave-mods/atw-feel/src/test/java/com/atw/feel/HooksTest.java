package com.atw.feel;

import static org.junit.jupiter.api.Assertions.*;

import com.atw.feel.hook.*;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;
import net.weavemc.api.Hook;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.util.CheckClassAdapter;

/** Every hook finds its place in Minecraft's own classes, and what comes out is valid. */
class HooksTest {
    private static List<String> calls(Hook hook, String name) throws Exception {
        ClassNode node = new ClassNode();
        try (InputStream in = HooksTest.class.getClassLoader().getResourceAsStream(name + ".class")) { new ClassReader(in).accept(node, 0); }
        hook.transform(node, new Hook.AssemblerConfig() { @Override public void computeFrames() { } });
        ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS | ClassWriter.COMPUTE_FRAMES) {
            @Override protected String getCommonSuperClass(String a, String b) { return "java/lang/Object"; }
        };
        node.accept(writer);
        StringWriter faults = new StringWriter();
        CheckClassAdapter.verify(new ClassReader(writer.toByteArray()), HooksTest.class.getClassLoader(), false, new PrintWriter(faults));
        assertFalse(faults.toString().contains("com/atw/feel"), faults.toString());
        List<String> found = new ArrayList<>();
        for (MethodNode method : node.methods) for (AbstractInsnNode one : method.instructions)
            if (one instanceof MethodInsnNode && ((MethodInsnNode) one).owner.startsWith("com/atw/feel/"))
                found.add(method.name + ">" + ((MethodInsnNode) one).name);
        return found;
    }

    @Test void game() throws Exception {
        List<String> calls = calls(new GameHook(), "net/minecraft/client/Minecraft");
        for (String one : new String[]{"runGameLoop>frame", "updateDisplay>updated", "clickMouse>click", "clickMouse>clicked"}) assertTrue(calls.contains(one), one + " in " + calls);
        assertEquals("clickMouse>click", calls.stream().filter(one -> one.startsWith("clickMouse")).findFirst().get());
    }
    @Test void pick() throws Exception { assertEquals(1, calls(new PickHook(), "net/minecraft/client/renderer/EntityRenderer").size()); }
    @Test void player() throws Exception {
        List<String> calls = calls(new PlayerHook(), "net/minecraft/client/multiplayer/PlayerControllerMP");
        for (String one : new String[]{"attackEntity>attacked", "sendUseItem>use", "onStoppedUsingItem>release", "onPlayerRightClick>placing", "onPlayerRightClick>placed"}) assertTrue(calls.contains(one), one + " in " + calls);
    }
    @Test void hurt() throws Exception { assertEquals("[handleStatusUpdate>hurting, handleStatusUpdate>hurtDone, updatePotionEffects>swirls, updatePotionEffects>swirlsDone]", calls(new HurtHook(), "net/minecraft/entity/EntityLivingBase").stream().sorted((a, b) -> a.split(">")[0].compareTo(b.split(">")[0])).collect(java.util.stream.Collectors.toList()).toString()); }
    @Test void server() throws Exception {
        List<String> calls = calls(new ServerHook(), "net/minecraft/client/network/NetHandlerPlayClient");
        assertTrue(calls.contains("handleSetSlot>old") && calls.contains("handleSpawnObject>spawned"), calls.toString());
    }
    @Test void particles() throws Exception {
        assertEquals("[onUpdate>burst, onUpdate>burstDone]", calls(new BurstHook(), "net/minecraft/client/particle/EntityParticleEmitter").toString());
        assertEquals("[spawnEntityFX>anywhere]", calls(new ParticleHook(), "net/minecraft/client/renderer/RenderGlobal").toString());
    }
    @Test void moves() throws Exception { assertEquals("[putEvent>join]", calls(new MoveHook(), "org/lwjgl/opengl/EventQueue").toString()); }
    @Test void sizes() throws Exception { assertEquals("[atw$nGetWindowWidth>known, atw$nGetWindowWidth>learn, atw$nGetWindowHeight>known, atw$nGetWindowHeight>learn]", calls(new SizeHook(), "org/lwjgl/opengl/LinuxMouse").toString()); }
    @Test void show() throws Exception { assertEquals(1, calls(new ShowHook(), "net/minecraft/client/renderer/entity/RenderManager").size()); }
}
