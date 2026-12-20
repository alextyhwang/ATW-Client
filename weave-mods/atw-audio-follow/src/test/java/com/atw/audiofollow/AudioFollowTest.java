package com.atw.audiofollow;

import static org.junit.jupiter.api.Assertions.*;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AudioFollowTest {
    private static final long S = 1_000_000_000L;

    @Test void checksEveryFifthTick() {
        ReloadPolicy policy = new ReloadPolicy(0);
        StringBuilder pattern = new StringBuilder();
        for (int i = 0; i < 15; i++) pattern.append(policy.tick() ? 'x' : '.');
        assertEquals("....x....x....x", pattern.toString());
    }

    @Test void existingSignalAtStartupDoesNotReload() {
        ReloadPolicy policy = new ReloadPolicy(1_000);
        assertNull(policy.check(10 * S, 1_000, false));
        assertNull(policy.check(20 * S, 0, false), "file deleted later is not a change");
    }

    @Test void newerSignalReloadsOnce() {
        ReloadPolicy policy = new ReloadPolicy(1_000);
        assertEquals(ReloadPolicy.REASON_SIGNAL, policy.check(10 * S, 2_000, false));
        assertNull(policy.check(20 * S, 2_000, false), "same mtime is already seen");
        assertEquals(ReloadPolicy.REASON_SIGNAL, policy.check(30 * S, 3_000, false));
    }

    @Test void signalCreatedAfterStartupReloads() {
        ReloadPolicy policy = new ReloadPolicy(0);
        assertNull(policy.check(1 * S, 0, false));
        assertEquals(ReloadPolicy.REASON_SIGNAL, policy.check(2 * S, 5_000, false));
    }

    @Test void deviceLostReloads() {
        ReloadPolicy policy = new ReloadPolicy(0);
        assertEquals(ReloadPolicy.REASON_LOST, policy.check(1 * S, 0, true));
    }

    @Test void bothSignalsGiveOneReloadWithBothReasons() {
        ReloadPolicy policy = new ReloadPolicy(0);
        String reason = policy.check(1 * S, 7, true);
        assertTrue(reason.contains(ReloadPolicy.REASON_SIGNAL) && reason.contains(ReloadPolicy.REASON_LOST), reason);
        assertNull(policy.check(1 * S + 1, 7, false));
    }

    @Test void debounceAllowsAtMostOneReloadPerThreeSeconds() {
        ReloadPolicy policy = new ReloadPolicy(0);
        long t = 100 * S;
        assertNotNull(policy.check(t, 0, true));
        assertFalse(policy.canReload(t + 2_999_999_999L));
        assertNull(policy.check(t + S, 0, true));
        assertNull(policy.check(t + 2_999_999_999L, 0, true));
        assertTrue(policy.canReload(t + 3 * S));
        assertNotNull(policy.check(t + 3 * S, 0, true));
    }

    @Test void signalDuringDebounceIsDeferredNotDropped() {
        ReloadPolicy policy = new ReloadPolicy(0);
        long t = 50 * S;
        assertEquals(ReloadPolicy.REASON_SIGNAL, policy.check(t, 1_000, false));
        // Alex switches back 1 s later: held until the window opens.
        assertNull(policy.check(t + S, 2_000, false));
        assertTrue(policy.signalPending());
        assertNull(policy.check(t + 2 * S, 2_000, false));
        assertEquals(ReloadPolicy.REASON_SIGNAL, policy.check(t + 3 * S, 2_000, false));
        assertFalse(policy.signalPending());
        assertNull(policy.check(t + 10 * S, 2_000, false));
    }

    @Test void firstReloadIsNotDebouncedEvenAtNanoTimeZeroOrNegative() {
        assertNotNull(new ReloadPolicy(0).check(0, 0, true));
        assertNotNull(new ReloadPolicy(0).check(-5 * S, 0, true));
    }

    @Test void signalPathComesFromProgramDataOnly() {
        assertNull(SignalFile.fromProgramData(null));
        assertNull(SignalFile.fromProgramData(""));
        File file = SignalFile.fromProgramData("C:\\ProgramData").file();
        assertEquals(new File(new File("C:\\ProgramData", "AirSwitch"), "output-changed"), file);
    }

    @Test void signalFileMtimeTracksTheRealFile(@TempDir Path dir) throws Exception {
        SignalFile signal = SignalFile.fromProgramData(dir.toString());
        assertEquals(0L, signal.mtime(), "missing file reads as 0");
        Path path = signal.file().toPath();
        Files.createDirectories(path.getParent());
        Files.writeString(path, "");
        Files.setLastModifiedTime(path, java.nio.file.attribute.FileTime.fromMillis(1_700_000_000_000L));
        ReloadPolicy policy = new ReloadPolicy(signal.mtime());
        assertNull(policy.check(1 * S, signal.mtime(), false));
        Files.setLastModifiedTime(path, java.nio.file.attribute.FileTime.fromMillis(1_700_000_005_000L));
        assertEquals(ReloadPolicy.REASON_SIGNAL, policy.check(2 * S, signal.mtime(), false));
    }
}
