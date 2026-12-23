//
// Which programs of this user run right now. Linux keeps that in /proc.
//

#ifndef ATW_UTIL_PROCESSES_H
#define ATW_UTIL_PROCESSES_H

#include <QString>

#ifdef Q_OS_LINUX
namespace Processes {

// Whether a program below the folder runs that has one of these names, without counting this one.
bool runs(const QString& folder, const QStringList& names, qint64 but = 0);
// Whether some program has the file open, runs it, or has loaded it. For a folder: anything in it.
bool uses(const QString& path);

} // namespace Processes
#endif

#endif // ATW_UTIL_PROCESSES_H
