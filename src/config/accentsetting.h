//
// The accent shared by the launcher and the game: config/theme.json holds
// its preset name, whether interface sounds play, whether a start goes on into Hypixel and whether 1.8.9 draws with Metal. It is separate from
// settings.json because Config::save() rewrites that whole file from memory and
// would undo a choice made in-game.
//

#ifndef ATW_CONFIG_ACCENTSETTING_H
#define ATW_CONFIG_ACCENTSETTING_H

#include <QString>
#include <QStringList>

namespace AccentSetting {
    // Preset names in display order. "blue" is the default.
    const QStringList& names();
    QString filePath();
    // The saved preset, or an empty string when none (or an unknown one) is saved.
    QString saved();
    // The saved preset, or the default.
    QString current();
    // Atomic replace that keeps other keys. False if the file cannot be written.
    bool save(const QString& name);
    // Interface sounds in the launcher and the game; on unless turned off.
    bool sounds();
    bool saveSounds(bool on);
    // Space on the loading screen of 1.8.9, as it was left last; off until somebody pressed it.
    bool joinsHypixel();
    bool saveJoinsHypixel(bool on);
    // 1.8.9 on a Mac draws with our own Metal (src/mac/atwgl) from the next start on; off until somebody turns it on.
    bool metal();
    bool saveMetal(bool on);
}

#endif // ATW_CONFIG_ACCENTSETTING_H
