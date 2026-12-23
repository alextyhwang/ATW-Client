//
// After the game: says what stopped it, if it was a crash, and how to go on. Finding the cause is
// crashreport.*, the window gui/widgets/crashdialog.*, what may leave the PC reportcleaner.*.
//

#ifndef ATW_LAUNCH_CRASHHELP_H
#define ATW_LAUNCH_CRASHHELP_H

#include "crashreport.h"
#include "gui/widgets/crashdialog.h"

class Config;

class CrashHelp {
public:
    // Reads what the game left behind. Quick when the player ended it.
    CrashHelp(const Config& config, const CrashReport::Ended& ended);

    bool crashed() const { return wrong; }
    // Shows the window and waits for the answer. Mods are switched off already when it returns.
    CrashDialog::Answer ask();

    const CrashReport::Cause& why() const { return cause; }
    // The text of "Copy report".
    QString report() const;

    // Windows is closing or the player signs out.
    static bool shuttingDown();

private:
    CrashDialog::Words words() const;
    bool switchOff() const;

    const Config& config;
    const CrashReport::Ended ended;
    CrashReport::Evidence evidence;
    CrashReport::Cause cause;
    ModJars jars;
    QString mods;       // the version's mods folder
    bool wrong = false;
};

#endif // ATW_LAUNCH_CRASHHELP_H
