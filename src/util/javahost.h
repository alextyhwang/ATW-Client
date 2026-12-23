//
// "ATW Client.exe" beside javaw.exe: Java's own unchanged launcher, whose copy has our icon and name for the taskbar and
// the volume mixer. scripts/brand_windows_java.py makes the one of 1.8.9 while the package is built.
// On the Mac it is a small "ATW Client.app" around Java's launcher, for the Dock, the menu bar and Game Mode.
//

#ifndef ATW_UTIL_JAVAHOST_H
#define ATW_UTIL_JAVAHOST_H

#include <QString>

namespace JavaHost {
// The program in Java's bin folder that a game is started with: our copy where there is one. Linux needs none.
QString program(const QString& bin);
// bin is Java's folder with the programs, icon an .ico or on the Mac an .icns. Returns what went wrong, or an empty string.
QString make(const QString& bin, const QString& icon);
}

#endif // ATW_UTIL_JAVAHOST_H
