//
// How the game ended and what probably stopped it. Reads what the game, Fabric and Java leave behind:
// Fabric's own message about the mods, the newest file in crash-reports, Java's hs_err_pid file, the marker
// of a shader look that was loading, and the end of the log. No window here (crashhelp.h).
//

#ifndef ATW_LAUNCH_CRASHREPORT_H
#define ATW_LAUNCH_CRASHREPORT_H

#include <QDateTime>
#include <QString>
#include <QStringList>

#include "modjars.h"

namespace CrashReport {

// In the version's game folder (1.8.9: beside its options) while a shader look is new to the game: the pack's file,
// then the name to show. The Shaders page writes it, the next start removes it.
constexpr const char* kShaderMarker = "atw-shader-loading";

struct Ended {
    quint32 code = 0;           // as Windows has it
    qint64 pid = 0;
    bool quit = false;          // the player asked for it in the game
    bool shutdown = false;      // Windows is closing
    QDateTime started, ended;
};

struct Places {
    QString game;               // options, crash-reports
    QString working;            // the folder Java runs in, where its own crash file goes
    QString errors, output;     // main.log and renderer.log
};

struct Evidence {
    QString fabric;             // Fabric's message about the mods
    QString report;             // Minecraft's crash report
    QString fatal;              // Java's file, up to its list of memory
    QString output, errors;     // the ends of the two logs
    bool shaderMarked = false;
    QString shader;

    QString log() const { return errors + QLatin1Char('\n') + output; }
};

Evidence collect(const Ended& ended, const Places& places);

// Whether the player should hear about it. Quit, the window's X, Alt+F4, a shutdown and the Task Manager are no crash.
bool crashed(const Ended& ended, const Evidence& evidence);

enum class Kind {
    Unknown,
    Mod,            // a mod failed
    NeedsMod,       // it needs another one, or another version of one
    OtherVersion,   // it is made for another Minecraft or Java
    Conflict,       // two do not work together
    Shader,
    Memory,         // of the game
    PcMemory,
    Graphics,
    Capture,        // a program that records the screen
    Damaged,        // a file
    Arguments,      // Java arguments of the player's own
    Ours            // ATW itself
};

struct Cause {
    Kind kind = Kind::Unknown;
    QString sentence;           // what probably happened
    QString advice;             // one line of what to do
    int mod = -1;               // its place in the ModJars, for name and picture
    QStringList off;            // jars that "Start without it" switches off
    bool onlyOurs = false;      // offer a start with ATW's mods only
    QString found;              // the line that said so, for the report
};

Cause find(const Evidence& evidence, const ModJars& jars, const QString& version, int memoryMb);

// The text of "Copy report", not cleaned yet (reportcleaner.h).
QString write(const Ended& ended, const Evidence& evidence, const Cause& cause, const ModJars& jars, const QString& version);

} // namespace CrashReport

#endif // ATW_LAUNCH_CRASHREPORT_H
