package com.atw.audiofollow;

import java.io.File;

/**
 * %ProgramData%\AirSwitch\output-changed, touched by AirSwitch whenever the
 * Windows default output changes. Read from the ProgramData environment variable
 * only: the ATW launcher redirects user.home, APPDATA and LOCALAPPDATA into the
 * portable folder, but not ProgramData.
 */
public final class SignalFile {
    public static final String DIRECTORY = "AirSwitch";
    public static final String NAME = "output-changed";

    private final File file;

    public SignalFile(File file) { this.file = file; }

    /** Null when ProgramData is unset (non-Windows); the signal check is then skipped. */
    public static SignalFile fromEnvironment() {
        return fromProgramData(System.getenv("ProgramData"));
    }

    static SignalFile fromProgramData(String programData) {
        if (programData == null || programData.isEmpty()) return null;
        return new SignalFile(new File(new File(programData, DIRECTORY), NAME));
    }

    public File file() { return file; }

    /** Last-modified time in ms, or 0 when the file is missing or unreadable. */
    public long mtime() {
        try {
            return file.lastModified();
        } catch (SecurityException e) {
            return 0L;
        }
    }
}
