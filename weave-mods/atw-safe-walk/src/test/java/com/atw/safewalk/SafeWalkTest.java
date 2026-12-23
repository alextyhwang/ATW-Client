package com.atw.safewalk;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S00PacketKeepAlive;
import net.minecraft.util.IChatComponent;
import net.weavemc.api.Hook;
import net.weavemc.api.event.PacketEvent;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SafeWalkTest {
    private ClassNode mappedEntity() throws Exception {
        ClassNode entity = new ClassNode();
        try (InputStream stream = getClass().getResourceAsStream("/net/minecraft/entity/Entity.class")) {
            assertNotNull(stream);
            new ClassReader(stream).accept(entity, 0);
        }
        return entity;
    }

    private static MethodNode movement(ClassNode entity) {
        return entity.methods.stream().filter(m -> m.name.equals("moveEntity") && m.desc.equals("(DDD)V"))
                .findFirst().orElseThrow();
    }

    @Test
    void mappedMovementHasOneVerifiableGuardEvenOnRepeat() throws Exception {
        ClassNode entity = mappedEntity();
        LedgeHook hook = new LedgeHook();
        Hook.AssemblerConfig config = mock(Hook.AssemblerConfig.class);
        hook.transform(entity, config);
        hook.transform(entity, config);
        int guards = 0;
        for (MethodNode method : entity.methods) {
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.name.equals("guardEdge")) {
                    assertEquals("moveEntity", method.name);
                    assertEquals(3, ((VarInsnNode) call.getPrevious()).var);
                    assertEquals(Opcodes.DLOAD, call.getPrevious().getOpcode());
                    new Analyzer<>(new BasicVerifier()).analyze(entity.name, method);
                    guards++;
                }
            }
        }
        assertEquals(1, guards);
    }

    @Test
    void guardOnlyChangesTheLedgeBranchAndPreservesTheWalkingEffectsFlag() throws Exception {
        ClassNode entity = mappedEntity();
        MethodNode move = movement(entity);
        var instructions = move.instructions;
        VarInsnNode edge = null, walking = null;
        for (AbstractInsnNode instruction : instructions) {
            if (!(instruction instanceof VarInsnNode read) || read.getOpcode() != Opcodes.ILOAD) continue;
            if (edge == null && read.getNext().getOpcode() == Opcodes.IFEQ
                    && nextOpcode(read.getNext()) instanceof LdcInsnNode step && step.cst.equals(0.05d)) {
                edge = read;
            } else if (edge != null && read.var == edge.var) {
                walking = read;
                break;
            }
        }
        assertNotNull(edge);
        assertNotNull(walking);
        var edgeBranch = edge.getNext();
        var walkingBranch = walking.getNext();
        assertEquals(Opcodes.IFNE, walkingBranch.getOpcode());
        new LedgeHook().transform(entity, mock(Hook.AssemblerConfig.class));
        assertSame(walkingBranch, walking.getNext());
        var guard = assertInstanceOf(MethodInsnNode.class, edgeBranch.getPrevious());
        assertEquals("guardEdge", guard.name);
        assertSame(edge, guard.getPrevious().getPrevious().getPrevious());
    }

    private static AbstractInsnNode nextOpcode(AbstractInsnNode instruction) {
        do instruction = instruction.getNext(); while (instruction.getOpcode() < 0);
        return instruction;
    }

    @Test
    void skipsUnrecognizedOrAmbiguousMovement() throws Exception {
        for (boolean duplicate : new boolean[]{false, true}) {
            ClassNode entity = mappedEntity();
            MethodNode move = movement(entity);
            if (duplicate) {
                move.instructions.add(movement(mappedEntity()).instructions);
            } else {
                for (AbstractInsnNode instruction : move.instructions) {
                    if (instruction instanceof LdcInsnNode step && step.cst.equals(0.05d)) step.cst = 0.1d;
                }
            }
            int size = move.instructions.size();
            new LedgeHook().transform(entity, mock(Hook.AssemblerConfig.class));
            assertEquals(size, move.instructions.size());
        }
    }

    @Test
    void serverPositionCounterIsReadOnlyAndResetsBetweenComparisons() {
        try (var game = mockStatic(Minecraft.class)) {
            Minecraft client = mock(Minecraft.class);
            game.when(Minecraft::getMinecraft).thenReturn(client);
            EntityPlayerSP player = client.thePlayer = mock(EntityPlayerSP.class);
            SafeWalk.apply("on");
            var position = new S08PacketPlayerPosLook();
            var event = new PacketEvent.Receive(position);
            SafeWalk.observePosition(event);
            assertSame(position, event.getPacket());
            assertFalse(event.isCancelled());
            SafeWalk.observePosition(new PacketEvent.Receive(new S00PacketKeepAlive()));
            SafeWalk.apply("status");
            SafeWalk.apply("status");
            verify(player, times(2)).addChatMessage(argThat((IChatComponent c) ->
                    c.getUnformattedText().endsWith("updates: 1")));
            SafeWalk.apply("off");
            SafeWalk.apply("status");
            verify(player).addChatMessage(argThat((IChatComponent c) ->
                    c.getUnformattedText().endsWith("updates: 0")));
        }
    }

    @Test
    void toggleProtectsLocalWalkingButAllowsJumpFlightRidingAndSpectating() {
        try (var game = mockStatic(Minecraft.class)) {
            Minecraft client = mock(Minecraft.class);
            game.when(Minecraft::getMinecraft).thenReturn(client);
            EntityPlayerSP player = mock(EntityPlayerSP.class);
            client.thePlayer = player;
            player.onGround = true;
            player.capabilities = new PlayerCapabilities();
            SafeWalk.apply("off");
            assertFalse(SafeWalk.guardEdge(false, player, 0));
            assertTrue(SafeWalk.guardEdge(true, player, 0));
            SafeWalk.apply("toggle");
            assertTrue(SafeWalk.guardEdge(false, player, -0.08));
            assertTrue(SafeWalk.guardEdge(false, player, 0));
            assertFalse(SafeWalk.guardEdge(false, new Object(), 0));
            EntityPlayerSP other = mock(EntityPlayerSP.class);
            other.onGround = true;
            assertFalse(SafeWalk.guardEdge(false, other, 0));
            assertFalse(SafeWalk.guardEdge(false, player, 0.42));
            player.onGround = false;
            assertFalse(SafeWalk.guardEdge(false, player, -0.08));
            assertFalse(SafeWalk.guardEdge(false, player, 0));
            player.onGround = true;
            player.capabilities.isFlying = true;
            assertFalse(SafeWalk.guardEdge(false, player, 0));
            player.capabilities.isFlying = false;
            when(player.isRiding()).thenReturn(true);
            assertFalse(SafeWalk.guardEdge(false, player, 0));
            when(player.isRiding()).thenReturn(false);
            when(player.isSpectator()).thenReturn(true);
            assertFalse(SafeWalk.guardEdge(false, player, 0));
            assertTrue(SafeWalk.guardEdge(true, player, 0));
            SafeWalk.apply("off");
        }
    }

    @Test
    void menuAndCommandShareTheSwitchAndTheKeyLasts() {
        try (var game = mockStatic(Minecraft.class)) {
            Minecraft client = mock(Minecraft.class);
            game.when(Minecraft::getMinecraft).thenReturn(client);
            client.thePlayer = mock(EntityPlayerSP.class);
            var page = SafeWalkSettings.describe();
            SafeWalk.apply("on");
            assertEquals(true, ((java.util.function.Supplier<?>) page.get("get")).get());
            SafeWalk.turn(false);
            verify(client.thePlayer, times(1)).addChatMessage(any());
            assertFalse(SafeWalk.enabled());
        }
        SafeWalkSettings.choose(org.lwjgl.input.Keyboard.KEY_J);
        SafeWalkSettings.key = 0;
        SafeWalkSettings.load();
        assertEquals(org.lwjgl.input.Keyboard.KEY_J, SafeWalkSettings.key);
        SafeWalkSettings.choose(org.lwjgl.input.Keyboard.KEY_K);
    }
}
