//
// "ATW Client.exe" beside javaw.exe: Java's own unchanged launcher, whose copy has our icon and name for the taskbar and
// the volume mixer. scripts/brand_windows_java.py makes the one of 1.8.9 while the package is built.
//

#ifndef ATW_UTIL_JAVAHOST_H
#define ATW_UTIL_JAVAHOST_H

#include <QString>

namespace JavaHost {
// The program in Java's bin folder that a game is started with: our copy where there is one. Only Windows needs it.
QString program(const QString& bin);
// bin is Java's folder with the programs. Returns what went wrong, or an empty string.
QString make(const QString& bin, const QString& icon);
}

#endif // ATW_UTIL_JAVAHOST_H
