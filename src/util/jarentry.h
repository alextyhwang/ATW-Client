//
// One small file out of a jar, such as the description of a mod. Reads the jar's index and
// that entry only, with a limit on both, and checks its checksum.
//

#ifndef ATW_UTIL_JARENTRY_H
#define ATW_UTIL_JARENTRY_H

#include <QByteArray>
#include <QString>

namespace JarEntry {
// Empty when the file is no jar, is damaged or has no such entry.
QByteArray read(const QString& jar, const QByteArray& name);
}

#endif // ATW_UTIL_JARENTRY_H
