#include "swap.h"

#include <QCoreApplication>
#include <QCryptographicHash>
#include <QDir>
#include <QElapsedTimer>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QLockFile>
#include <QSaveFile>
#include <QThread>

#include <algorithm>

#include "updater/updatefiles.h"
#include "util/processes.h"

#ifdef Q_OS_WIN
#include <windows.h>
#include <tlhelp32.h>
#else
#include <cstdio>
#include <sys/stat.h>
#include <unistd.h>
#endif

namespace {
const char* const kStates[] = {"", "swapping", "back", "fresh", "tried", "started"};
// A virus scanner looks at a new program for a second or two.
constexpr int kPatience = 8000, kLongPatience = 20000;

bool there(const QString& path) {
    const QFileInfo info(path);
    return info.exists() || info.isSymLink();
}

QJsonArray list(const QStringList& all) { return QJsonArray::fromStringList(all); }

// The programs last: until then the old one still starts, and finishes this. Qt's plug-ins come after its libraries, which take older ones.
int rank(const QString& name) {
    if (name.startsWith(QLatin1String("atw-config")) || name == QLatin1String("ATW Client.app"))
        return 4;
    if (name.startsWith(QLatin1String("atw-launch")))
        return 3;
    if (name.endsWith(QLatin1String(".dll")) || name.contains(QLatin1String(".so")))
        return name.contains(QLatin1Char('/')) && !name.startsWith(QLatin1String("lib/")) ? 2 : 1;
    return 0;
}

QStringList inOrder(QStringList names) {
    std::stable_sort(names.begin(), names.end(), [](const QString& a, const QString& b) { return rank(a) < rank(b); });
    return names;
}

// Tests stop the program, or make it wait, after so many changed names.
void counted() {
#ifdef ATW_TESTING
    static int left = qEnvironmentVariableIntValue("ATW_SWAP_STOPS");
    if (left > 0 && --left == 0)
        _exit(9);
#endif
}

void settled() {
#ifndef Q_OS_WIN
    ::sync();       // the changed names, before the word that says so
#endif
}
}

Swap::State Swap::state() const {
    QFile file(path(QStringLiteral("state")));
    if (!file.open(QIODevice::ReadOnly))
        return State::None;
    const QByteArray word = file.readAll().trimmed();
    for (int i = 1; i < 6; ++i)
        if (word == kStates[i])
            return State(i);
    return State::None;
}

bool Swap::set(State state) const {
    settled();
    if (state == State::None)
        return !there(path(QStringLiteral("state"))) || QFile::remove(path(QStringLiteral("state")));
    QSaveFile file(path(QStringLiteral("state")));
    return file.open(QIODevice::WriteOnly) && file.write(kStates[int(state)]) > 0 && file.commit();
}

Swap::Ready Swap::ready() const {
    QFile file(path(QStringLiteral("ready.json")));
    if (!file.open(QIODevice::ReadOnly))
        return {};
    const QJsonObject o = QJsonDocument::fromJson(file.readAll()).object();
    const auto strings = [&o](const char* key) {
        QStringList all;
        for (const QJsonValue& each : o[QLatin1String(key)].toArray())
            all << each.toString();
        return all;
    };
    Ready ready{qint64(o[QStringLiteral("from")].toDouble()), qint64(o[QStringLiteral("build")].toDouble()), o[QStringLiteral("old")].toString(),
                o[QStringLiteral("version")].toString(), strings("news"), strings("put"), strings("remove"), {}, o[QStringLiteral("big")].toBool(true), o[QStringLiteral("inner")].toString(), o[QStringLiteral("innerOld")].toString()};
    const QJsonObject sums = o[QStringLiteral("sums")].toObject();
    for (auto each = sums.begin(); each != sums.end(); ++each)
        ready.sums << qMakePair(each.key(), each.value().toString().toLatin1());
    for (const QStringList& names : {ready.put, ready.remove})
        for (const QString& name : names)
            if (!Update::allowed(name))
                return {};
    return ready;
}

bool Swap::write(const Ready& ready) const {
    QJsonObject sums;
    for (const auto& each : ready.sums)
        sums[each.first] = QString::fromLatin1(each.second);
    const QJsonObject o{{QStringLiteral("from"), double(ready.from)}, {QStringLiteral("build"), double(ready.build)}, {QStringLiteral("old"), ready.old},
                        {QStringLiteral("version"), ready.version}, {QStringLiteral("news"), list(ready.news)}, {QStringLiteral("put"), list(inOrder(ready.put))},
                        {QStringLiteral("remove"), list(ready.remove)}, {QStringLiteral("sums"), sums}, {QStringLiteral("big"), ready.big},
                        {QStringLiteral("inner"), ready.inner}, {QStringLiteral("innerOld"), ready.innerOld}};
    settled();
    QSaveFile file(path(QStringLiteral("ready.json")));
    const QByteArray text = QJsonDocument(o).toJson();
    return file.open(QIODevice::WriteOnly) && file.write(text) == text.size() && file.commit();
}

bool Swap::whole(const Ready& ready, const std::function<void(double)>& tell) const {
    qint64 all = 0, done = 0;
    for (const auto& each : ready.sums)
        all += QFileInfo(path(QStringLiteral("new/") + each.first)).size();
    for (const QString& name : ready.put)
        if (!there(path(QStringLiteral("new/") + name)))
            return false;
    for (const auto& each : ready.sums) {
        QFile file(path(QStringLiteral("new/") + each.first));
        QCryptographicHash sum(QCryptographicHash::Sha256);
        if (!file.open(QIODevice::ReadOnly))
            return false;
        while (!file.atEnd()) {
            const QByteArray block = file.read(1 << 20);
            if (block.isEmpty())
                return false;
            sum.addData(block);
            done += block.size();
            if (tell)
                tell(double(done) / double(qMax<qint64>(1, all)));
        }
        if (sum.result().toHex() != each.second)
            return false;
    }
    return true;
}

// ---- One change of a name each, tried until a virus scanner lets go ----

namespace {
template<typename Try> bool patient(int patience, Try once) {
    QElapsedTimer waited;
    waited.start();
    while (!once()) {
        if (waited.elapsed() > patience)
            return false;
        QThread::msleep(60);
    }
    counted();
    return true;
}

#ifdef Q_OS_WIN
QString native(const QString& path) { return QStringLiteral("\\\\?\\") + QDir::toNativeSeparators(QDir::cleanPath(path)); }
#define WIDE(path) reinterpret_cast<LPCWSTR>(native(path).utf16())
#endif

bool rename(const QString& from, const QString& to, bool over) {
#ifdef Q_OS_WIN
    return MoveFileExW(WIDE(from), WIDE(to), MOVEFILE_WRITE_THROUGH | (over ? MOVEFILE_REPLACE_EXISTING : 0));
#else
    return (over || !there(to)) && ::rename(QFile::encodeName(from).constData(), QFile::encodeName(to).constData()) == 0;
#endif
}

// A second name for the same file. Windows lets a name of a program that runs be given to another file only when it has one more.
bool twin(const QString& from, const QString& to) {
#ifdef Q_OS_WIN
    return CreateHardLinkW(WIDE(to), WIDE(from), nullptr);
#else
    return ::link(QFile::encodeName(from).constData(), QFile::encodeName(to).constData()) == 0;
#endif
}

bool twins(const QString& a, const QString& b) {
#ifdef Q_OS_WIN
    BY_HANDLE_FILE_INFORMATION one{}, two{};
    const auto ask = [](const QString& path, BY_HANDLE_FILE_INFORMATION* info) {
        const HANDLE file = CreateFileW(WIDE(path), 0, FILE_SHARE_READ | FILE_SHARE_WRITE | FILE_SHARE_DELETE, nullptr, OPEN_EXISTING, 0, nullptr);
        const bool good = file != INVALID_HANDLE_VALUE && GetFileInformationByHandle(file, info);
        if (file != INVALID_HANDLE_VALUE)
            CloseHandle(file);
        return good;
    };
    return ask(a, &one) && ask(b, &two) && one.nFileIndexHigh == two.nFileIndexHigh && one.nFileIndexLow == two.nFileIndexLow && one.dwVolumeSerialNumber == two.dwVolumeSerialNumber;
#else
    struct stat one{}, two{};
    return ::stat(QFile::encodeName(a).constData(), &one) == 0 && ::stat(QFile::encodeName(b).constData(), &two) == 0 && one.st_ino == two.st_ino && one.st_dev == two.st_dev;
#endif
}

bool move(const QString& from, const QString& to, int patience) {
    QDir().mkpath(QFileInfo(to).path());
    return patient(patience, [&]() { return rename(from, to, false); });
}

// next takes the place of here, and here is then at away. For a file there is no moment without one; a folder needs two steps.
bool exchange(const QString& next, const QString& here, const QString& away, int patience) {
    QDir().mkpath(QFileInfo(away).path());
    if (QFileInfo(here).isFile() && !QFileInfo(here).isSymLink() && (there(away) || twin(here, away))) {
        counted();
        return patient(patience, [&]() { return rename(next, here, true); });
    }
    return move(here, away, patience) && move(next, here, patience);
}

// The names of two folders at once.
bool cross(const QString& a, const QString& b) {
#ifdef Q_OS_MACOS
    const bool good = renamex_np(QFile::encodeName(a).constData(), QFile::encodeName(b).constData(), RENAME_SWAP) == 0;
    if (good)
        counted();
    return good;
#else
    Q_UNUSED(a)
    Q_UNUSED(b)
    return false;
#endif
}

bool isFolder(const QString& path) { return QFileInfo(path).isDir() && !QFileInfo(path).isSymLink(); }
}

bool Swap::isNew(const Ready& ready, const QString& name) const {
    bool any = false;
    for (const auto& each : ready.sums) {
        if (!each.first.startsWith(name + QLatin1Char('/')))
            continue;
        QFile file(root + QLatin1Char('/') + each.first);
        QCryptographicHash sum(QCryptographicHash::Sha256);
        if (!file.open(QIODevice::ReadOnly) || !sum.addData(&file) || sum.result().toHex() != each.second)
            return false;
        any = true;
    }
    return any;
}

bool Swap::forward(const Ready& ready, const std::function<void(double)>& tell) const {
    const bool resumed = state() == State::Swapping;
    if (!resumed) {
        // What an earlier one left behind would be taken for the files of this one.
        QDir(path(QStringLiteral("old"))).removeRecursively();
        if (there(path(QStringLiteral("old"))) || !set(State::Swapping))
            return false;
    }
    const int all = int(ready.put.size() + ready.remove.size());
    int done = 0;
    bool good = true;
    // Old files go first: no program needs them, and a jar of a mod must not lie beside its successor.
    for (const QString& name : ready.remove) {
        const QString here = root + QLatin1Char('/') + name, old = path(QStringLiteral("old/") + name);
        good = good && (!there(here) || there(old) || move(here, old, kPatience));
        if (tell)
            tell(double(++done) / all);
    }
    for (const QString& name : ready.put) {
        const QString here = root + QLatin1Char('/') + name, old = path(QStringLiteral("old/") + name), fresh = path(QStringLiteral("new/") + name);
        if (good && there(fresh) && isFolder(here) && (isNew(ready, name) || cross(fresh, here)))
            good = move(fresh, old, kPatience);     // that is the old one now
        else if (good && there(fresh))
            good = there(here) ? exchange(fresh, here, old, kPatience) : move(fresh, here, kPatience);
        if (tell)
            tell(double(++done) / all);
    }
    if (good && set(State::Fresh))
        return true;
    back(ready);
    return false;
}

bool Swap::back(const Ready& ready) const {
    if (!set(State::Back))
        return false;
    bool good = true;
    QStringList put = ready.put;
    std::reverse(put.begin(), put.end());
    for (const QString& name : put) {
        const QString here = root + QLatin1Char('/') + name, old = path(QStringLiteral("old/") + name), fresh = path(QStringLiteral("new/") + name);
        if (isFolder(here) && there(fresh) && !there(old)) {      // stopped after the exchange, or not begun
            if (isNew(ready, name))
                good = cross(fresh, here) && good;
        } else if (isFolder(here) && there(old) && !there(fresh) && (!isNew(ready, name) || cross(old, here))) {
            good = move(old, fresh, kLongPatience) && good;
        } else if (!there(fresh) && there(here))
            good = (there(old) ? exchange(old, here, fresh, kLongPatience) : move(here, fresh, kLongPatience)) && good;
        else if (there(old) && there(here))     // stopped between the two names
            good = (twins(old, here) ? QFile::remove(old) : patient(kLongPatience, [&]() { return rename(old, here, true); })) && good;
        else if (there(old))
            good = move(old, here, kLongPatience) && good;
    }
    for (const QString& name : ready.remove)
        if (there(path(QStringLiteral("old/") + name)))
            good = move(path(QStringLiteral("old/") + name), root + QLatin1Char('/') + name, kLongPatience) && good;
    // The new files are in new again, so it can be tried once more.
    return good && set(State::None);
}

bool Swap::clean() const {
    bool good = true;
    for (const char* name : {"ready.json", "bad"})
        good = (!there(path(QLatin1String(name))) || QFile::remove(path(QLatin1String(name)))) && good;
    for (const char* name : {"old", "new", "parts"}) {
        const QString folder = path(QLatin1String(name));
        good = (!there(folder) || QDir(folder).removeRecursively()) && good;
    }
    return good && set(State::None);
}

bool Swap::busy(const QString& root) {
#ifdef Q_OS_WIN
    const HANDLE snapshot = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    if (snapshot == INVALID_HANDLE_VALUE)
        return false;
    const QString below = QDir::cleanPath(QFileInfo(root).canonicalFilePath()) + QLatin1Char('/');
    PROCESSENTRY32W entry{};
    entry.dwSize = sizeof(entry);
    bool found = false;
    for (BOOL more = Process32FirstW(snapshot, &entry); more && !found; more = Process32NextW(snapshot, &entry)) {
        if (entry.th32ProcessID == GetCurrentProcessId())
            continue;
        const HANDLE process = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, entry.th32ProcessID);
        wchar_t path[1024];
        DWORD length = 1024;
        // One that is only leaving still has its name for a moment.
        DWORD code = 0;
        if (process && GetExitCodeProcess(process, &code) && code == STILL_ACTIVE && QueryFullProcessImageNameW(process, 0, path, &length))
            found = QDir::fromNativeSeparators(QString::fromWCharArray(path, int(length))).startsWith(below, Qt::CaseInsensitive);
        if (process)
            CloseHandle(process);
    }
    CloseHandle(snapshot);
    return found;
#else
    return Processes::runs(root, {QStringLiteral("atw-launch"), QStringLiteral("java")}, QCoreApplication::applicationPid());
#endif
}

Swap::Start Swap::settle(const QString& root, bool window, bool updated) {
    if (!QFileInfo::exists(folder(root)))
        return Start::Go;
    const Swap swap(root);
    if (updated) {
        if (swap.state() == State::Fresh)
            swap.set(State::Tried);
        return Start::Go;       // the old one has the lock, and looks after this one
    }
    const State before = swap.state();
    // Files that are only being fetched are nobody's concern here, and a start must not wait for them.
    if (before == State::None || before == State::Started || (before != State::Swapping && before != State::Back && !window))
        return Start::Go;
    QLockFile lock(swap.path(QStringLiteral("lock")));
    lock.setStaleLockTime(0);
    if (!lock.tryLock(window ? 300 : 15000))
        return window ? Start::Leave : Start::Go;
    const Ready ready = swap.ready();
    switch (swap.state()) {
    case State::Swapping:
        if (!ready.valid())
            break;
        // The player said yes to it, and every file was checked before the first one moved.
        return swap.forward(ready) || swap.state() == State::None ? Start::Again : Start::Go;
    case State::Back:
        if (!ready.valid())
            break;
        return swap.back(ready) ? Start::Again : Start::Go;
    case State::Fresh:
        if (window)
            swap.set(State::Tried);
        return Start::Go;
    case State::Tried:
        if (!window || !ready.valid())
            return Start::Go;
        // It was started and its window never came. The old one worked.
        if (!swap.back(ready))
            return Start::Go;
        {
            QSaveFile bad(swap.path(QStringLiteral("bad")));
            if (bad.open(QIODevice::WriteOnly)) {
                bad.write(QByteArray::number(ready.build));
                bad.commit();
            }
        }
        return Start::Again;
    case State::None:
    case State::Started:
        return Start::Go;
    }
    swap.set(State::None);
    return Start::Go;
}
