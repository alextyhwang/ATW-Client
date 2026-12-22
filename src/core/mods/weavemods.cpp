#include "weavemods.h"

#include "util/fs.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <QtEndian>

#include <algorithm>
#include <zlib.h>

namespace {
enum class Need { Optional, Included, Required };

struct AtwMod {
    const char* id;
    const char* name;
    Need need;
};

// Included mods always load too, but some packages leave them out on purpose:
// Audio Follow is for Windows.
constexpr AtwMod kAtwMods[] = {
    {"atw-overlay", "Overlay", Need::Optional},
    {"atw-levelhead", "Level Head", Need::Optional},
    {"atw-safe-walk", "Safe Walk", Need::Optional},
    {"atw-rebrand", "Rebrand", Need::Required},
    {"atw-render-boost", "Render Boost", Need::Required},
    {"rawinput", "Raw Input", Need::Required},
    {"nohitdelay", "No Hit Delay", Need::Required},
    {"atw-audio-follow", "Audio Follow", Need::Included},
};

const QString kOn = QStringLiteral(".jar");
const QString kOff = QStringLiteral(".jar.disabled");

QString baseName(const QString& path) {
    QString name = QFileInfo(path).fileName();
    for (const QString& suffix : {kOff, kOn}) {
        if (name.endsWith(suffix, Qt::CaseInsensitive)) {
            name.chop(suffix.size());
            break;
        }
    }
    return name;
}

// A free name in the mods folder, so no jar is ever overwritten.
QString freePath(const QString& base, const QString& suffix) {
    QString path = FS::combinePaths(FS::getWeaveModsDirectory(), base + suffix);
    for (int i = 2; QFile::exists(path); ++i)
        path = FS::combinePaths(FS::getWeaveModsDirectory(), QStringLiteral("%1-%2").arg(base).arg(i) + suffix);
    return path;
}

quint32 number(const QByteArray& bytes, qsizetype at, int size) {
    const auto* data = reinterpret_cast<const uchar*>(bytes.constData() + at);
    return size == 2 ? qFromLittleEndian<quint16>(data) : qFromLittleEndian<quint32>(data);
}

// weave.mod.json out of a jar: reads the jar's index and that one entry.
QByteArray readManifest(const QString& path) {
    constexpr qint64 maxIndex = 16 * 1024 * 1024;
    constexpr quint32 maxManifest = 1024 * 1024;
    const QByteArray wanted("weave.mod.json");
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly))
        return {};
    auto read = [&file](qint64 at, qint64 size) {
        return file.seek(at) ? file.read(size) : QByteArray();
    };

    const qint64 tailAt = qMax<qint64>(0, file.size() - 22 - 65535);
    const QByteArray tail = read(tailAt, file.size() - tailAt);
    const qsizetype end = tail.lastIndexOf(QByteArray("PK\5\6", 4));
    if (end < 0 || end + 22 > tail.size())
        return {};
    const qint64 indexSize = number(tail, end + 12, 4), indexAt = number(tail, end + 16, 4);
    if (indexSize > maxIndex || indexAt + indexSize > tailAt + end)
        return {};
    const QByteArray index = read(indexAt, indexSize);
    if (index.size() != indexSize)
        return {};

    for (qsizetype at = 0; at + 46 <= index.size() && number(index, at, 4) == 0x02014b50;) {
        const int nameSize = number(index, at + 28, 2);
        if (index.mid(at + 46, nameSize) != wanted) {
            at += 46 + nameSize + number(index, at + 30, 2) + number(index, at + 32, 2);
            continue;
        }
        const quint32 method = number(index, at + 10, 2), crc = number(index, at + 16, 4);
        const quint32 packed = number(index, at + 20, 4), size = number(index, at + 24, 4);
        const qint64 local = number(index, at + 42, 4);
        const QByteArray header = read(local, 30);
        if (packed > maxManifest || size > maxManifest || header.size() != 30 || number(header, 0, 4) != 0x04034b50)
            return {};
        QByteArray data = read(local + 30 + number(header, 26, 2) + number(header, 28, 2), packed);
        if (data.size() != qsizetype(packed))
            return {};
        if (method == 8) {
            QByteArray text(size + 1, Qt::Uninitialized);
            z_stream stream{};
            stream.next_in = reinterpret_cast<Bytef*>(data.data());
            stream.avail_in = packed;
            stream.next_out = reinterpret_cast<Bytef*>(text.data());
            stream.avail_out = size + 1;
            if (inflateInit2(&stream, -MAX_WBITS) != Z_OK)
                return {};
            const bool whole = inflate(&stream, Z_FINISH) == Z_STREAM_END && stream.total_out == size;
            inflateEnd(&stream);
            if (!whole)
                return {};
            text.resize(size);
            data = text;
        } else if (method != 0) {
            return {};
        }
        return crc32(0, reinterpret_cast<const Bytef*>(data.constData()), uInt(data.size())) == crc ? data : QByteArray();
    }
    return {};
}

Mod readMod(const QString& path) {
    const QJsonObject manifest = QJsonDocument::fromJson(readManifest(path)).object();
    const QString id = manifest[QStringLiteral("modId")].toString();
    const QString name = manifest[QStringLiteral("name")].toString();
    return {path, id, id.isEmpty() || name.isEmpty() ? baseName(path) : name, path.endsWith(kOn, Qt::CaseInsensitive)};
}

QList<Mod> copiesOf(const QList<Mod>& mods, const QString& id) {
    QList<Mod> copies;
    std::copy_if(mods.begin(), mods.end(), std::back_inserter(copies), [&id](const Mod& mod) { return mod.id == id; });
    return copies;
}

int countEnabled(const QList<Mod>& mods) {
    return int(std::count_if(mods.begin(), mods.end(), [](const Mod& mod) { return mod.enabled; }));
}
}

QList<Mod> Atw::Core::WeaveMods::list() {
    QDir().mkpath(FS::getWeaveModsDirectory());
    QList<Mod> mods;
    const QDir folder(FS::getWeaveModsDirectory());
    for (const QFileInfo& file : folder.entryInfoList({QLatin1Char('*') + kOn, QLatin1Char('*') + kOff}, QDir::Files, QDir::Name))
        mods.append(readMod(file.absoluteFilePath()));
    return mods;
}

QList<Mod> Atw::Core::WeaveMods::added(const QList<Mod>& mods) {
    QList<Mod> result;
    std::copy_if(mods.begin(), mods.end(), std::back_inserter(result), [](const Mod& mod) {
        return std::none_of(std::begin(kAtwMods), std::end(kAtwMods), [&mod](const AtwMod& atw) { return mod.id == QLatin1String(atw.id); });
    });
    return result;
}

Atw::Core::WeaveMods::State Atw::Core::WeaveMods::state(const QList<Mod>& mods, const QString& id) {
    const QList<Mod> copies = copiesOf(mods, id);
    return copies.isEmpty() ? State::Missing : countEnabled(copies) ? State::On : State::Off;
}

QStringList Atw::Core::WeaveMods::missing(const QList<Mod>& mods) {
    QStringList names;
    for (const AtwMod& atw : kAtwMods) {
        if (atw.need == Need::Required && copiesOf(mods, QLatin1String(atw.id)).isEmpty())
            names.append(QLatin1String(atw.name));
    }
    return names;
}

bool Atw::Core::WeaveMods::setEnabled(const QString& id, bool enabled) {
    QList<Mod> copies = copiesOf(list(), id);
    if (copies.isEmpty())
        return false;
    // Of several copies the one in use stays, then the newest.
    std::stable_sort(copies.begin(), copies.end(), [](const Mod& a, const Mod& b) {
        return a.enabled != b.enabled ? a.enabled : QFileInfo(a.path).lastModified() > QFileInfo(b.path).lastModified();
    });
    bool done = true;
    for (int i = enabled ? 1 : 0; i < copies.size(); ++i)
        done = setEnabled(copies[i], false) && done;
    return done && (!enabled || setEnabled(copies.first(), true));
}

bool Atw::Core::WeaveMods::setEnabled(const Mod& mod, bool enabled) {
    return mod.enabled == enabled || QFile::rename(mod.path, freePath(baseName(mod.path), enabled ? kOn : kOff));
}

QString Atw::Core::WeaveMods::add(const QString& file) {
    const Mod mod = readMod(file);
    if (mod.id.isEmpty())
        return QStringLiteral("%1 isn't a Weave mod.").arg(QFileInfo(file).fileName());
    if (!copiesOf(list(), mod.id).isEmpty())
        return QStringLiteral("%1 is already in the mods folder.").arg(mod.name);
    if (!QFile::copy(file, freePath(baseName(file), kOn)))
        return QStringLiteral("Couldn't copy %1 to the mods folder.").arg(QFileInfo(file).fileName());
    return {};
}

bool Atw::Core::WeaveMods::remove(const Mod& mod) {
    return QFile::moveToTrash(mod.path);
}

QStringList Atw::Core::WeaveMods::prepareForLaunch() {
    QStringList changes;
    const QList<Mod> mods = list();
    auto report = [&changes](const Mod& mod, bool done, const QString& change) {
        changes.append(done ? change.arg(mod.name) : QStringLiteral("%1 could not be switched. Is the game already running?").arg(mod.name));
    };
    QStringList seen;
    for (const Mod& mod : mods) {
        if (mod.id.isEmpty()) {
            if (mod.enabled)
                report(mod, setEnabled(mod, false), QStringLiteral("%1 is damaged or not a Weave mod, so it is off now."));
            continue;
        }
        if (seen.contains(mod.id))
            continue;
        seen.append(mod.id);
        const int on = countEnabled(copiesOf(mods, mod.id));
        const bool needed = std::any_of(std::begin(kAtwMods), std::end(kAtwMods), [&mod](const AtwMod& atw) {
            return atw.need != Need::Optional && mod.id == QLatin1String(atw.id);
        });
        if (on > 1)
            report(mod, setEnabled(mod.id, true), QStringLiteral("%1 was there more than once. Only the newest copy is on now."));
        else if (on == 0 && needed)
            report(mod, setEnabled(mod.id, true), QStringLiteral("%1 was off. The game needs it, so it is on again."));
    }
    for (const QString& name : missing(mods))
        changes.append(QStringLiteral("%1 is missing or damaged. Unpack ATW again to get it back.").arg(name));
    return changes;
}
