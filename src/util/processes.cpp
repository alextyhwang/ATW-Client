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

#ifdef Q_OS_MACOS
#include <QByteArray>
#include <QFile>
#include <QFileInfo>
#include <QStringList>
#include <QVector>

#include <libproc.h>
#include <unistd.h>

namespace {
QVector<pid_t> all() {
    QVector<pid_t> pids(proc_listpids(PROC_UID_ONLY, getuid(), nullptr, 0) / int(sizeof(pid_t)) + 64);
    pids.resize(qMax(0, proc_listpids(PROC_UID_ONLY, getuid(), pids.data(), int(pids.size() * sizeof(pid_t)))) / int(sizeof(pid_t)));
    return pids;
}

QByteArray program(pid_t pid) {
    char path[PROC_PIDPATHINFO_MAXSIZE];
    const int length = proc_pidpath(pid, path, sizeof(path));
    return length > 0 ? QByteArray(path, length) : QByteArray();
}
}

bool Processes::runs(const QString& folder, const QStringList& names, qint64 but) {
    const QString root = QFileInfo(folder).canonicalFilePath() + QLatin1Char('/');
    for (const pid_t pid : all()) {
        const QString path = QFile::decodeName(program(pid));
        if (pid != but && path.startsWith(root) && names.contains(path.section(QLatin1Char('/'), -1)))
            return true;
    }
    return false;
}

bool Processes::uses(const QString& path) {
    const QByteArray wanted = QFile::encodeName(QFileInfo(path).canonicalFilePath());     // the disk's way of writing accents
    if (wanted.isEmpty())
        return false;
    const auto hit = [&wanted](const char* open) {
        return qstrncmp(open, wanted.constData(), size_t(wanted.size())) == 0 && (open[wanted.size()] == '\0' || open[wanted.size()] == '/');
    };
    for (const pid_t pid : all()) {
        if (pid == getpid())
            continue;
        if (hit(program(pid).constData()))
            return true;
        QVector<proc_fdinfo> open(proc_pidinfo(pid, PROC_PIDLISTFDS, 0, nullptr, 0) / int(sizeof(proc_fdinfo)) + 32);
        open.resize(qMax(0, proc_pidinfo(pid, PROC_PIDLISTFDS, 0, open.data(), int(open.size() * sizeof(proc_fdinfo)))) / int(sizeof(proc_fdinfo)));
        for (const proc_fdinfo& each : open) {
            vnode_fdinfowithpath file{};
            if (each.proc_fdtype == PROX_FDTYPE_VNODE && proc_pidfdinfo(pid, each.proc_fd, PROC_PIDFDVNODEPATHINFO, &file, sizeof(file)) == int(sizeof(file)) && hit(file.pvip.vip_path))
                return true;
        }
        // What it has loaded, one stretch of its memory after the other.
        proc_regionwithpathinfo part{};
        for (quint64 at = 0; proc_pidinfo(pid, PROC_PIDREGIONPATHINFO, at, &part, sizeof(part)) == int(sizeof(part)); at = part.prp_prinfo.pri_address + part.prp_prinfo.pri_size)
            if (hit(part.prp_vip.vip_path))
                return true;
    }
    return false;
}
#endif
