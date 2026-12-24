package com.atw.rebrand.connect;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.atw.rebrand.hook.ConnectHook;
import io.netty.buffer.Unpooled;
import io.netty.channel.ConnectTimeoutException;
import io.netty.channel.embedded.EmbeddedChannel;
import java.net.ConnectException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipFile;
import net.weavemc.api.Hook;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.*;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicVerifier;

class AttemptTest {
    private long now = 5_000;
    private final Attempt attempt = new Attempt(() -> now);

    @Test void saysSoAfterEightSecondsAndEndsAfterThirty() {
        assertEquals(Attempt.State.WAITING, attempt.state());
        now += 7_999;
        assertEquals(Attempt.State.WAITING, attempt.state());
        now += 1;
        assertEquals(Attempt.State.SLOW, attempt.state());
        now += 21_999;
        assertEquals(Attempt.State.SLOW, attempt.state());
        now += 1;
        assertEquals(Attempt.State.TIMED_OUT, attempt.state());
    }

    @Test void aSlowButLivingServerIsNotCutOff() {
        for (int step = 0; step < 20; step++) {
            now += 25_000;
            assertEquals(Attempt.State.SLOW, attempt.state());
            attempt.progress();
            assertEquals(Attempt.State.WAITING, attempt.state());
        }
    }

    @Test void nothingEndsAQueueAfterTheLogin() {
        attempt.accepted();
        now += 600_000;
        assertEquals(Attempt.State.WAITING, attempt.state());
    }

    @Test void overStaysOver() {
        AtomicInteger cuts = new AtomicInteger();
        assertTrue(attempt.opened(cuts::incrementAndGet));
        assertTrue(attempt.end());
        assertFalse(attempt.end());
        assertEquals(1, cuts.get());
        attempt.progress();
        attempt.accepted();
        assertEquals(Attempt.State.OVER, attempt.state());
        assertFalse(attempt.joined(), "a cancelled server must not be joined");
    }

    @Test void aConnectionThatComesUpTooLateIsCut() {
        AtomicInteger cuts = new AtomicInteger();
        attempt.end();
        assertFalse(attempt.opened(cuts::incrementAndGet));
        assertEquals(1, cuts.get());
    }

    @Test void aJoinedWorldKeepsItsConnection() {
        AtomicInteger cuts = new AtomicInteger();
        attempt.opened(cuts::incrementAndGet);
        assertTrue(attempt.joined());
        attempt.end();
        assertEquals(0, cuts.get());
    }

    /** Cancel and the connection come from two threads: whoever is first, the connection is cut exactly once. */
    @Test void cancelAndConnectAtTheSameMoment() throws Exception {
        for (int round = 0; round < 500; round++) {
            Attempt one = new Attempt();
            AtomicInteger cuts = new AtomicInteger();
            CountDownLatch go = new CountDownLatch(1);
            Thread network = new Thread(() -> { try { go.await(); } catch (InterruptedException end) { return; } one.opened(cuts::incrementAndGet); });
            network.start();
            go.countDown();
            one.end();
            network.join();
            assertEquals(1, cuts.get());
        }
    }

    @Test void everyByteCounts() {
        EmbeddedChannel channel = new EmbeddedChannel(new Pulse(attempt));
        now += 20_000;
        assertEquals(Attempt.State.SLOW, attempt.state());
        channel.writeInbound(Unpooled.wrappedBuffer(new byte[] {1}));
        assertEquals(Attempt.State.WAITING, attempt.state());
        assertNotNull(channel.readInbound(), "the game still gets the bytes");
    }

    @Test void timeoutsAreRecognised() {
        assertTrue(Connecting.timedOut(new ConnectTimeoutException("connection timed out: /192.0.2.1:25565")));
        assertTrue(Connecting.timedOut(new ConnectException("Connection timed out: no further information: /192.0.2.1:25565")));
        assertFalse(Connecting.timedOut(new ConnectException("Connection refused: no further information: /127.0.0.1:1")));
        assertFalse(Connecting.timedOut(new ConnectException()));
    }

    @Test void messagesDoNotRepeatTheAddress() {
        assertEquals("java.net.ConnectException: Connection refused: no further information:",
                Connecting.plain("java.net.ConnectException: Connection refused: no further information: play.test/127.0.0.1:25565", "play.test", 25565));
        assertEquals("java.net.ConnectException: Connection refused: no further information:",
                Connecting.plain("java.net.ConnectException: Connection refused: no further information: /0:0:0:0:0:0:0:1:25570", "::1", 25570));
    }

    @Test void realMinecraftAcceptsTheHook() throws Exception {
        String jar = System.getProperty("atw.namedJar", "");
        Assumptions.assumeFalse(jar.isEmpty(), "set ATW_NAMED_JAR to check the real classes");
        try (ZipFile zip = new ZipFile(jar)) {
            verify(zip, "net/minecraft/client/multiplayer/GuiConnecting", 7);
            verify(zip, "net/minecraft/client/multiplayer/GuiConnecting$1", 4);
            verify(zip, "net/minecraft/client/multiplayer/ServerAddress", 1);
            verify(zip, "net/minecraft/client/network/NetHandlerPlayClient", 1);
            verify(zip, "net/minecraft/network/NetworkManager", 1);
            ClassNode once = verify(zip, "net/minecraft/util/LazyLoadBase", 0);
            assertEquals(1, once.methods.stream().filter(m -> (m.access & org.objectweb.asm.Opcodes.ACC_SYNCHRONIZED) != 0).count());
        }
    }

    private static ClassNode verify(ZipFile zip, String name, int wanted) throws Exception {
        ClassNode node = new ClassNode();
        new ClassReader(zip.getInputStream(zip.getEntry(name + ".class")).readAllBytes()).accept(node, ClassReader.SKIP_FRAMES);
        new ConnectHook().transform(node, mock(Hook.AssemblerConfig.class));
        int calls = 0;
        for (MethodNode method : node.methods) {
            method.maxStack += 16;
            new Analyzer<>(new BasicVerifier()).analyze(node.name, method);
            for (AbstractInsnNode insn : method.instructions.toArray())
                if (insn instanceof MethodInsnNode && ((MethodInsnNode) insn).owner.equals("com/atw/rebrand/connect/Connecting")) calls++;
        }
        assertEquals(wanted, calls, name);
        return node;
    }
}
