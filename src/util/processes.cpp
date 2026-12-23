#include "processes.h"

#ifdef Q_OS_LINUX
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QStringList>

#include <climits>
#include <unistd.h>

namespace {
QString target(const QByteArray& link) {
    char path[PATH_MAX];
    const ssize_t length = readlink(link.constData(), path, sizeof(path));
    return length > 0 ? QFile::decodeName(QByteArray(path, int(length))) : QString();
}

// Only this user's can be read, and only they can be in the package.
QStringList all() {
    QStringList numbers;
    for (const QString& name : QDir(QStringLiteral("/proc")).entryList(QDir::Dirs | QDir::NoDotAndDotDot, QDir::Unsorted))
        if (name[0].isDigit())
            numbers << name;
    return numbers;
}
}

bool Processes::runs(const QString& folder, const QStringList& names, qint64 but) {
    const QString root = QFileInfo(folder).canonicalFilePath() + QLatin1Char('/');
    for (const QString& number : all()) {
        const QString program = target("/proc/" + number.toLatin1() + "/exe");
        if (number.toLongLong() != but && program.startsWith(root) && names.contains(program.section(QLatin1Char('/'), -1)))
            return true;
    }
    return false;
}

bool Processes::uses(const QString& path) {
    const QString wanted = QFileInfo(path).canonicalFilePath();
    if (wanted.isEmpty())
        return false;
    const auto hit = [&wanted](const QString& open) { return open == wanted || open.startsWith(wanted + QLatin1Char('/')); };
    for (const QString& number : all()) {
        if (number.toLongLong() == getpid())
            continue;
        const QByteArray process = "/proc/" + number.toLatin1();
        if (hit(target(process + "/exe")))
            return true;
        for (const QString& each : QDir(QString::fromLatin1(process + "/fd")).entryList(QDir::Files | QDir::System, QDir::Unsorted))
            if (hit(target(process + "/fd/" + each.toLatin1())))
                return true;
        QFile maps(QString::fromLatin1(process + "/maps"));
        if (maps.open(QIODevice::ReadOnly) && maps.readAll().contains(' ' + QFile::encodeName(wanted)))
            return true;
    }
    return false;
}
#endif
