#if defined(_WIN32) && !defined(_WIN32_WINNT)
#define _WIN32_WINNT 0x0A00   // before any header picks an older one
#endif

#include "packselection.h"

#include <QCoreApplication>
#include <QDir>
#include <QDirIterator>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QRegularExpression>
#include <QSaveFile>

#include "packbook.h"
#include "packscanner.h"
#include "packversion.h"
#include "util/processes.h"

#ifdef Q_OS_WIN
#include <windows.h>
#include <tlhelp32.h>
#else
#include <unistd.h>
#endif
#ifdef Q_OS_MACOS
#include <libproc.h>
#endif

namespace {
const QByteArray kPacks = "resourcePacks";
const QByteArray kIncompatible = "incompatibleResourcePacks";
constexpr qint64 kMaxOptions = 16 * 1024 * 1024;
qint64 helper = 0;

QString optionsPath(const QString& gameDir) { return gameDir + QStringLiteral("/options.txt"); }
QString lunarOptionsPath(const QString& gameDir) { return gameDir + QStringLiteral("/optionsLC.txt"); }

bool readAll(const QString& path, QByteArray& bytes) {
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly) || file.size() > kMaxOptions)
        return false;
    bytes = file.readAll();
    return bytes.size() == file.size();
}

bool replaceFile(const QString& path, const QByteArray& bytes) {
    QSaveFile file(path);
    return file.open(QIODevice::WriteOnly) && file.write(bytes) == bytes.size() && file.commit();
}

// Java 17 reads and writes these files in the system's code page.
QString decode(const QByteArray& bytes) {
    const QString utf8 = QString::fromUtf8(bytes);
    return utf8.contains(QChar::ReplacementCharacter) ? QString::fromLocal8Bit(bytes) : utf8;
}

// JSON text in plain ASCII, so the code page does not matter.
QByteArray jsonString(const QString& text) {
    QByteArray result = "\"";
    for (const QChar c : text) {
        if (c == QLatin1Char('"') || c == QLatin1Char('\\'))
            result += '\\', result += char(c.unicode());
        else if (c.unicode() < 0x20 || c.unicode() > 0x7E)
            result += "\\u" + QByteArray::number(c.unicode(), 16).rightJustified(4, '0');
        else
            result += char(c.unicode());
    }
    return result + '"';
}

// Newer games list their own packs too and write ours as "file/name".
const QString kFile = QStringLiteral("file/");

QStringList fileNames(const QStringList& entries) {
    if (PackVersion::classic())
        return entries;
    QStringList names;
    for (const QString& entry : entries)
        if (entry.startsWith(kFile))
            names << entry.mid(kFile.size());
    return names;
}

QByteArray jsonList(const QStringList& names) {
    QByteArray result = "[";
    for (const QString& name : names)
        result += (result.size() > 1 ? "," : "") + jsonString(name);
    return result + ']';
}

QStringList parseList(const QByteArray& json) {
    QStringList names;
    for (const QJsonValue& name : QJsonDocument::fromJson(decode(json).toUtf8()).array())
        if (name.isString())
            names << name.toString();
    return names;
}

// The value of a "name:value" line.
struct Span {
    int start = -1;
    int length = 0;
};

Span findLine(const QByteArray& options, const QByteArray& name) {
    const QByteArray key = name + ':';
    for (int at = 0; at >= 0 && at < options.size();) {
        int end = options.indexOf('\n', at);
        if (end < 0)
            end = options.size();
        if (options.mid(at, key.size()) == key) {
            int stop = end;
            if (stop > at && options[stop - 1] == '\r')
                --stop;
            return {int(at + key.size()), int(stop - at - key.size())};
        }
        at = end + 1;
    }
    return {};
}

void setLine(QByteArray& options, const QByteArray& name, const QByteArray& value) {
    const Span span = findLine(options, name);
    if (span.start >= 0) {
        options.replace(span.start, span.length, value);
        return;
    }
    const QByteArray newline = options.contains("\r\n") ? "\r\n" : "\n";
    if (!options.isEmpty() && !options.endsWith('\n'))
        options += newline;
    options += name + ':' + value + newline;
}

// The value of a top-level key in a flat JSON object, quotes included.
Span findValue(const QByteArray& json, const QByteArray& name) {
    int depth = 0;
    bool key = false;
    for (int i = 0; i < json.size(); ++i) {
        const char c = json[i];
        if (c == '"') {
            const int start = i;
            for (++i; i < json.size() && json[i] != '"'; ++i)
                if (json[i] == '\\')
                    ++i;
            if (key && depth == 1 && json.mid(start + 1, i - start - 1) == name) {
                int value = json.indexOf(':', i) + 1;
                while (value > 0 && value < json.size() && isspace(uchar(json[value])))
                    ++value;
                if (value <= 0 || value >= json.size() || json[value] != '"')
                    return {};
                int end = value + 1;
                for (; end < json.size() && json[end] != '"'; ++end)
                    if (json[end] == '\\')
                        ++end;
                return end < json.size() ? Span{value, end - value + 1} : Span{};
            }
            key = false;
        } else if (c == '{' || c == '[') {
            ++depth;
            key = c == '{';
        } else if (c == '}' || c == ']') {
            --depth;
        } else if (c == ',') {
            key = true;
        }
    }
    return {};
}

void setValue(QByteArray& json, const QByteArray& name, const QByteArray& value) {
    const Span span = findValue(json, name);
    if (span.start >= 0) {
        json.replace(span.start, span.length, value);
        return;
    }
    const int open = json.indexOf('{');
    int next = open + 1;
    while (next < json.size() && isspace(uchar(json[next])))
        ++next;
    if (open >= 0 && next < json.size() && !json.contains('"' + name + '"'))
        json.insert(open + 1, '"' + name + "\":" + value + (json[next] == '}' ? "" : ","));
}

bool insideFolder(const QString& path, const QString& folder) {
    return path.startsWith(folder + QLatin1Char('/'), Qt::CaseInsensitive);
}

bool link(const QString& from, const QString& to) {
#ifdef Q_OS_WIN
    auto native = [](const QString& path) { return QStringLiteral("\\\\?\\") + QDir::toNativeSeparators(path); };
    return CreateHardLinkW(reinterpret_cast<const wchar_t*>(native(to).utf16()),
                           reinterpret_cast<const wchar_t*>(native(from).utf16()), nullptr);
#else
    return ::link(QFile::encodeName(from).constData(), QFile::encodeName(to).constData()) == 0;
#endif
}

bool linkOrCopy(const QString& from, const QString& to) {
    return link(from, to) || QFile::copy(from, to);
}

// The game writes its options in the system's code page and would lose a pack whose name
// does not fit in it, so such characters are left out of the installed name.
QString safeName(QString name, bool folder) {
    if (!folder && name.endsWith(QLatin1String(".zip"), Qt::CaseInsensitive))
        name.chop(4);
    QString safe;
    for (const QChar c : name)
        if (c.unicode() >= 0x20 && QString::fromLocal8Bit(QString(c).toLocal8Bit()) == QString(c))
            safe += c;
    while (safe.endsWith(QLatin1Char('.')) || safe.endsWith(QLatin1Char(' ')))
        safe.chop(1);
    return PackText::plain(safe).trimmed().isEmpty() ? QStringLiteral("Pack") : safe;
}
}

PackSelection::Choice PackSelection::read(const QString& gameDir) {
    Choice choice;
    QByteArray options;
    if (!readAll(optionsPath(gameDir), options))
        return choice;
    const Span packs = findLine(options, kPacks), incompatible = findLine(options, kIncompatible);
    choice.made = packs.start >= 0;
    if (choice.made)
        choice.packs = fileNames(parseList(options.mid(packs.start, packs.length)));
    if (incompatible.start >= 0)
        choice.incompatible = fileNames(parseList(options.mid(incompatible.start, incompatible.length)));
    return choice;
}

bool PackSelection::write(const QString& gameDir, const Choice& choice, QString* error) {
    auto fail = [error](const QString& message) {
        if (error)
            *error = message;
        return false;
    };
    QByteArray options, lunar;
    if (QFile::exists(optionsPath(gameDir)) && !readAll(optionsPath(gameDir), options))
        return fail(QStringLiteral("Couldn't read the game's options."));
    // The game's own packs keep their place below ours.
    auto entries = [&options](const QByteArray& name, const QStringList& files) {
        if (PackVersion::classic())
            return jsonList(files);
        const Span span = findLine(options, name);
        QStringList all;
        for (const QString& entry : parseList(options.mid(qMax(0, span.start), span.length)))
            if (!entry.startsWith(kFile))
                all << entry;
        for (const QString& file : files)
            all << kFile + file;
        return jsonList(all);
    };
    const QByteArray packs = entries(kPacks, choice.packs), incompatible = entries(kIncompatible, choice.incompatible);
    if (!QDir().mkpath(gameDir))
        return fail(QStringLiteral("Couldn't write to the game folder."));
    setLine(options, kPacks, packs);
    setLine(options, kIncompatible, incompatible);
    if (!replaceFile(optionsPath(gameDir), options))
        return fail(QStringLiteral("Couldn't save the packs. Check that the ATW folder is writable."));
    // 1.8.9 ignores this copy, so a failure here does not undo the choice.
    if (readAll(lunarOptionsPath(gameDir), lunar)) {
        const QByteArray before = lunar;
        setValue(lunar, kPacks, jsonString(QString::fromLatin1(packs)));
        setValue(lunar, kIncompatible, jsonString(QString::fromLatin1(incompatible)));
        if (lunar != before)
            replaceFile(lunarOptionsPath(gameDir), lunar);
    }
    return true;
}

void PackSelection::setHelper(qint64 pid) {
    helper = pid;
}

bool PackSelection::gameRunning(const QString& packageRoot) {
    const QString root = QDir::cleanPath(packageRoot);
#if defined(Q_OS_WIN)
    const HANDLE snapshot = CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS, 0);
    if (snapshot == INVALID_HANDLE_VALUE)
        return false;
    bool running = false;
    PROCESSENTRY32W entry{};
    entry.dwSize = sizeof(entry);
    for (BOOL more = Process32FirstW(snapshot, &entry); more && !running; more = Process32NextW(snapshot, &entry)) {
        const QString name = QString::fromWCharArray(entry.szExeFile).toLower();
        if (name != QLatin1String("atw client.exe") && name != QLatin1String("atw-launch.exe")
                && name != QLatin1String("java.exe") && name != QLatin1String("javaw.exe"))
            continue;
        if (entry.th32ProcessID == DWORD(helper))
            continue;
        const HANDLE process = OpenProcess(PROCESS_QUERY_LIMITED_INFORMATION, FALSE, entry.th32ProcessID);
        if (!process)
            continue;
        wchar_t path[2048];
        DWORD length = 2048;
        if (QueryFullProcessImageNameW(process, 0, path, &length))
            running = insideFolder(QDir::fromNativeSeparators(QString::fromWCharArray(path, int(length))), root);
        CloseHandle(process);
    }
    CloseHandle(snapshot);
    return running;
#elif defined(Q_OS_MACOS)
    QVector<pid_t> pids(proc_listallpids(nullptr, 0) + 64);
    pids.resize(qMax(0, proc_listallpids(pids.data(), int(pids.size() * sizeof(pid_t)))));
    for (const pid_t pid : pids) {
        char path[PROC_PIDPATHINFO_MAXSIZE];
        if (pid == pid_t(helper) || proc_pidpath(pid, path, sizeof(path)) <= 0)
            continue;
        const QString program = QString::fromUtf8(path);
        if (insideFolder(program, root) && (program.endsWith(QLatin1String("/java")) || program.endsWith(QLatin1String("/atw-launch"))))
            return true;
    }
    return false;
#elif defined(Q_OS_LINUX)
    return Processes::runs(root, {QStringLiteral("java"), QStringLiteral("atw-launch")}, helper);
#else
    Q_UNUSED(root);
    return false;
#endif
}

QString PackSelection::install(const PackInfo& pack, const QString& gameDir, QString* error) {
    const QString folder = PackPlaces::gameFolder(gameDir);
    if (pack.path.left(pack.path.lastIndexOf(QLatin1Char('/'))).compare(folder, Qt::CaseInsensitive) == 0)
        return pack.fileName();   // already there
    auto fail = [error](const QString& message) {
        if (error)
            *error = message;
        return QString();
    };
    if (!QDir().mkpath(folder))
        return fail(QStringLiteral("Couldn't write to the resource pack folder."));

    const QString suffix = pack.folder ? QString() : QStringLiteral(".zip");
    const QString base = safeName(pack.fileName(), pack.folder);
    QString name = base + suffix;
    for (int number = 2; QFileInfo::exists(folder + '/' + name); ++number)
        name = QStringLiteral("%1 (%2)%3").arg(base).arg(number).arg(suffix);
    const QString target = folder + '/' + name;

    // Built under a name the game ignores, then renamed, so it never sees half a pack.
    const QString part = QStringLiteral("%1/.atw-%2.part").arg(folder).arg(QCoreApplication::applicationPid());
    if (!pack.folder) {
        QFile::remove(part);
        if (linkOrCopy(pack.path, part) && QFile::rename(part, target))
            return name;
        QFile::remove(part);
        return fail(QStringLiteral("Couldn't add the pack. The disk may be full."));
    }
    QDir(part).removeRecursively();
    bool ok = QDir().mkpath(part);
    QDirIterator it(pack.path, QDir::Files | QDir::Dirs | QDir::Hidden | QDir::NoDotAndDotDot | QDir::NoSymLinks,
                    QDirIterator::Subdirectories);
    while (ok && it.hasNext()) {
        const QString from = it.next();
        const QString to = part + from.mid(pack.path.size());
        ok = it.fileInfo().isDir() ? QDir().mkpath(to) : QDir().mkpath(QFileInfo(to).path()) && linkOrCopy(from, to);
    }
    if (ok && QDir().rename(part, target))
        return name;
    QDir(part).removeRecursively();
    return fail(QStringLiteral("Couldn't add the pack. The disk may be full."));
}

void PackSelection::applyDefault(const QString& gameDir) {
    if (read(gameDir).made)
        return;
    // Lunar's copy can outlive options.txt; a list there was a choice as well.
    QByteArray lunar;
    if (readAll(lunarOptionsPath(gameDir), lunar) && findValue(lunar, kPacks).start >= 0)
        return;
    const QDir folder(PackPlaces::gameFolder(gameDir));
    const QStringList names = folder.entryList(QDir::Files | QDir::Dirs | QDir::NoDotAndDotDot, QDir::Name);
    for (const QString& name : names) {
        if (!PackText::plain(PackText::displayName(name)).startsWith(QStringLiteral("ATW's Pack"), Qt::CaseInsensitive))
            continue;
        PackInfo pack;
        pack.path = folder.filePath(name);
        if (!PackReader::stat(pack))
            continue;
        PackReader::read(pack, 16);
        if (!pack.listed || !PackBook::compatible(pack))
            continue;
        Choice choice;
        choice.packs << name;
        write(gameDir, choice);
        return;
    }
}
