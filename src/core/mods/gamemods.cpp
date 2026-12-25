#include "gamemods.h"

#include <QCryptographicHash>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>
#include <QSaveFile>

#include <algorithm>

#include "util/jarentry.h"

using GameVersions::SpeedMod;
using GameVersions::Version;

namespace {
const QString kOff = QStringLiteral(".disabled");
const QString kOffList = QStringLiteral("atw-off.txt"), kOurs = QStringLiteral("atw-speed.json");

QString in(const QString& folder, const QString& name) { return folder + QLatin1Char('/') + name; }

bool has(const QStringList& names, const QString& name) { return names.contains(name, Qt::CaseInsensitive); }

bool save(const QString& path, const QByteArray& text) {
    QSaveFile file(path);
    return QDir().mkpath(QFileInfo(path).path()) && file.open(QIODevice::WriteOnly) && file.write(text) == text.size() && file.commit();
}

QStringList readOff(const QString& folder) {
    QStringList names;
    QFile file(in(folder, kOffList));
    if (file.open(QIODevice::ReadOnly))
        for (const QString& line : QString::fromUtf8(file.readAll()).split(QLatin1Char('\n')))
            if (!line.trimmed().isEmpty())
                names << line.trimmed();
    return names;
}

bool writeOff(const QString& folder, const QStringList& names) {
    return save(in(folder, kOffList), names.isEmpty() ? QByteArray() : (names.join(QLatin1Char('\n')) + QLatin1Char('\n')).toUtf8());
}

// {"sodium": {"file": "sodium.jar", "sha512": "..."}}: the speed mods we put in.
QJsonObject readOurs(const QString& folder) {
    QFile file(in(folder, kOurs));
    return file.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(file.readAll()).object() : QJsonObject();
}

bool writeOurs(const QString& folder, const QJsonObject& ours) {
    return ours == readOurs(folder) || save(in(folder, kOurs), QJsonDocument(ours).toJson());
}

QJsonObject record(const SpeedMod& mod) {
    return {{"file", mod.file}, {"sha512", QString::fromLatin1(mod.sha512)}};
}

QString recorded(const QJsonObject& ours, const QString& id) { return ours[id].toObject()["file"].toString(); }

QByteArray sha512(const QString& path) {
    QFile file(path);
    QCryptographicHash hash(QCryptographicHash::Sha512);
    return file.open(QIODevice::ReadOnly) && hash.addData(&file) ? hash.result().toHex() : QByteArray();
}

struct Jar {
    QString file;       // without ".disabled"
    QString path;
    bool on;
};

QVector<Jar> jars(const QString& folder) {
    QVector<Jar> found;
    for (const QFileInfo& info : QDir(folder).entryInfoList({QStringLiteral("*.jar"), QStringLiteral("*.jar") + kOff}, QDir::Files, QDir::Name)) {
        QString name = info.fileName();
        const bool on = !name.endsWith(kOff, Qt::CaseInsensitive);
        if (!on)
            name.chop(kOff.size());
        found.append({name, info.absoluteFilePath(), on});
    }
    return found;
}

bool isAtw(const Version& version, const QString& file) {
    return has(version.mods, file) || file.startsWith(QLatin1String("ATW-"), Qt::CaseInsensitive) || file.startsWith(QLatin1String("fabric-api-"), Qt::CaseInsensitive);
}

struct About { QString id, name; QStringList beside; };     // beside: ids it can run beside although the list says no

About about(const QString& path) {
    const QByteArray text = JarEntry::read(path, "fabric.mod.json");
    const QJsonObject json = QJsonDocument::fromJson(text).object();
    if (!json.isEmpty())
        return {json["id"].toString(), json["name"].toString(), json["custom"].toObject()["atw:beside"].toVariant().toStringList()};
    // Some mods write line breaks into their description, which Fabric allows and Qt does not.
    static const QRegularExpression id(QStringLiteral("\"id\"\\s*:\\s*\"([a-z][a-z0-9_-]+)\"")), name(QStringLiteral("\"name\"\\s*:\\s*\"([^\"\\\\\n]+)\""));
    const QString words = QString::fromUtf8(text);
    return {id.match(words).captured(1), name.match(words).captured(1), {}};
}

// Still the file we put there. A player may have replaced it by their own of the same name.
bool isOurs(const QJsonObject& ours, const QString& id, const Jar& jar) {
    const QJsonObject mine = ours[id].toObject();
    return jar.file.compare(mine["file"].toString(), Qt::CaseInsensitive) == 0 && sha512(jar.path) == mine["sha512"].toString().toLatin1();
}

// True when nothing of ours is left. The game may still hold it open.
bool takeOut(const QJsonObject& ours, const QString& id, const QString& folder) {
    bool gone = true;
    for (const Jar& jar : jars(folder))
        if (isOurs(ours, id, jar))
            gone = QFile::remove(jar.path) && gone;
    return gone;
}

QString freeName(const QString& path) {
    QString name = path;
    for (int i = 2; QFile::exists(name); ++i)
        name = path + QLatin1Char('.') + QString::number(i);
    return name;
}

void switchFiles(const Version& version, const QString& folder, const QStringList& off, QStringList& notes) {
    const QVector<Jar> all = jars(folder);
    for (const Jar& jar : all) {
        // Without ATW's own there is no page to switch them on again.
        const bool wanted = isAtw(version, jar.file) || !has(off, jar.file);
        if (wanted == jar.on)
            continue;
        const QString to = in(folder, jar.file) + (wanted ? QString() : kOff);
        if (QFile::exists(to)) {
            if (wanted)
                continue;   // the one that is on counts
            QFile::rename(to, freeName(to + QStringLiteral(".old")));
        }
        const bool done = QFile::rename(jar.path, to);
        notes << (!done ? QStringLiteral("%1 could not be switched. Is the game already running?") : wanted ? QStringLiteral("%1 is on again.") : QStringLiteral("%1 is off.")).arg(jar.file);
    }
}
}

QString Atw::Core::GameMods::description(const QString& folder, const QString& file) {
    for (const Jar& jar : jars(folder)) {
        if (jar.file != file)
            continue;
        QByteArray text = JarEntry::read(jar.path, "fabric.mod.json");
        // Some mods write line breaks into it, which Fabric allows and Qt does not.
        for (char& c : text)
            if (uchar(c) < 0x20)
                c = ' ';
        return QJsonDocument::fromJson(text).object()["description"].toString().simplified();
    }
    return {};
}

QVector<Atw::Core::GameMods::Entry> Atw::Core::GameMods::list(const Version& version, const QString& folder) {
    const QStringList off = readOff(folder);
    const QJsonObject ours = readOurs(folder);
    QVector<Entry> speed, others;
    QStringList ids, mine;
    for (const QString& id : ours.keys())
        mine << recorded(ours, id);
    const QVector<Jar> all = jars(folder);
    for (const Jar& jar : all) {
        if (isAtw(version, jar.file) || has(mine, jar.file)
                || std::any_of(others.begin(), others.end(), [&jar](const Entry& e) { return e.file.compare(jar.file, Qt::CaseInsensitive) == 0; }))
            continue;
        const About words = about(jar.path);
        ids << words.id;
        others.append({jar.file, words.name.isEmpty() ? QFileInfo(jar.file).completeBaseName() : words.name, !has(off, jar.file), false, true, words.id});
    }
    for (const SpeedMod& mod : version.speed) {
        if (ids.contains(mod.id))
            continue;   // the player brought their own
        const QString file = ours.contains(mod.id) ? recorded(ours, mod.id) : mod.file;
        speed.append({file, mod.name, !has(off, file), true, std::any_of(all.begin(), all.end(), [&file](const Jar& jar) { return jar.file.compare(file, Qt::CaseInsensitive) == 0; }), mod.id});
    }
    std::sort(others.begin(), others.end(), [](const Entry& a, const Entry& b) { return a.name.compare(b.name, Qt::CaseInsensitive) < 0; });
    return speed + others;
}

bool Atw::Core::GameMods::setEnabled(const Version& version, const QString& folder, const QString& file, bool on) {
    // Read again: the game may have changed the list since.
    QStringList off = readOff(folder);
    if (has(off, file) != on)
        return true;
    if (on) {
        for (int i = int(off.size()) - 1; i >= 0; --i)
            if (off[i].compare(file, Qt::CaseInsensitive) == 0)
                off.removeAt(i);
    } else {
        off << file;
        // Remember whose name this is, so that it stays off when the package picks a newer file.
        QJsonObject ours = readOurs(folder);
        for (const SpeedMod& mod : version.speed)
            if (mod.file == file && !ours.contains(mod.id) && !QFile::exists(in(folder, file))) {
                ours[mod.id] = record(mod);
                if (!writeOurs(folder, ours))
                    return false;
            }
    }
    off.sort();
    return writeOff(folder, off);
}

Atw::Core::GameMods::Plan Atw::Core::GameMods::prepare(const Version& version, const QString& folder) {
    Plan plan;
    if (!QDir().mkpath(folder))
        return plan;    // the start itself says so
    QStringList off = readOff(folder);
    QJsonObject ours = readOurs(folder);
    for (const QString& id : ours.keys()) {
        const bool picked = std::any_of(version.speed.begin(), version.speed.end(), [&id](const SpeedMod& mod) { return mod.id == id; });
        if (picked || !takeOut(ours, id, folder))
            continue;
        plan.notes << QStringLiteral("%1 is no longer used.").arg(recorded(ours, id));
        if (off.removeAll(recorded(ours, id)))
            writeOff(folder, off);
        ours.remove(id);
    }
    switchFiles(version, folder, off, plan.notes);

    const QVector<Jar> all = jars(folder);
    QStringList without;    // ids that will not be there
    for (const SpeedMod& mod : version.speed) {
        const QString known = recorded(ours, mod.id);
        if (has(off, known.isEmpty() ? mod.file : known)) {
            without << mod.id;
            continue;
        }
        bool mine = false, theirs = false, damaged = false;
        for (const Jar& jar : all) {
            if (isAtw(version, jar.file))
                continue;
            if (isOurs(ours, mod.id, jar))
                mine = true;
            else if (const QString id = about(jar.path).id; id == mod.id)
                theirs = true;
            else if (id.isEmpty() && jar.file.compare(known, Qt::CaseInsensitive) == 0)
                damaged = true;
        }
        if (theirs) {
            if (mine && !takeOut(ours, mod.id, folder))
                continue;
            ours.remove(mod.id);
            plan.notes << QStringLiteral("Using the %1 you added.").arg(mod.name);
            continue;
        }
        if (mine && ours[mod.id].toObject()["sha512"].toString().toLatin1() == mod.sha512)
            continue;
        if (!mine && !damaged)
            ours.remove(mod.id);
        if (std::any_of(mod.needs.begin(), mod.needs.end(), [&without](const QString& id) { return without.contains(id); })) {
            without << mod.id;
            continue;
        }
        plan.missing << mod;
    }
    writeOurs(folder, ours);
    return plan;
}

bool Atw::Core::GameMods::install(const SpeedMod& mod, const QByteArray& jar, const QString& folder, QString* error) {
    auto fail = [error](const QString& words) {
        if (error)
            *error = words;
        return false;
    };
    if (jar.size() != mod.size || QCryptographicHash::hash(jar, QCryptographicHash::Sha512).toHex() != mod.sha512)
        return fail(QStringLiteral("%1 arrived damaged.").arg(mod.file));
    QJsonObject ours = readOurs(folder);
    const QString path = in(folder, mod.file);
    if (QFile::exists(path) && recorded(ours, mod.id).compare(mod.file, Qt::CaseInsensitive) != 0)
        return fail(QStringLiteral("Another file is already called %1.").arg(mod.file));
    QSaveFile file(path);
    if (!file.open(QIODevice::WriteOnly) || file.write(jar) != jar.size())
        return fail(QStringLiteral("%1 could not be written: %2").arg(mod.file, file.errorString()));
    // Two copies of a mod stop the game, so the older one goes first.
    if (!takeOut(ours, mod.id, folder))
        return fail(QStringLiteral("The older %1 is in use.").arg(mod.name));
    if (!file.commit())
        return fail(QStringLiteral("%1 could not be written: %2").arg(mod.file, file.errorString()));
    ours[mod.id] = record(mod);
    return writeOurs(folder, ours) || fail(QStringLiteral("The list of speed mods could not be written."));
}

bool Atw::Core::GameMods::besideInstead(const QString& folder, const QString& id, const QString& other) {
    bool any = false;
    for (const Jar& jar : jars(folder)) {
        const About words = jar.on ? about(jar.path) : About();
        if (words.id != id)
            continue;
        if (!words.beside.contains(other))
            return false;
        any = true;
    }
    return any;
}

const SpeedMod* Atw::Core::GameMods::rendererOf(const Version& version, const QString& folder, bool ready) {
    const auto mod = std::find_if(version.speed.begin(), version.speed.end(), [](const SpeedMod& each) { return !each.without.isEmpty(); });
    const QStringList off = readOff(folder);
    const QJsonObject ours = readOurs(folder);
    if (mod == version.speed.end() || has(off, ours.contains(mod->id) ? recorded(ours, mod->id) : mod->file))
        return nullptr;
    bool there = false;
    for (const Jar& jar : jars(folder)) {
        if (isAtw(version, jar.file) || has(off, jar.file))
            continue;
        const QString id = about(jar.path).id;
        there = there || (jar.on && id == mod->id);
        if (mod->without.contains(id) && !isOurs(ours, id, jar) && !besideInstead(folder, mod->id, id))
            return nullptr;
    }
    return ready && !there ? nullptr : &*mod;
}

QStringList Atw::Core::GameMods::holdBack(const Version& version, const QString& folder, bool ownRenderer) {
    QStringList notes;
    if (std::all_of(version.speed.begin(), version.speed.end(), [](const SpeedMod& mod) { return mod.needs.isEmpty() && mod.without.isEmpty(); }))
        return notes;
    const QJsonObject ours = readOurs(folder);
    QStringList there;
    for (const Jar& jar : jars(folder))
        if (jar.on)
            there << about(jar.path).id;
    // True when nothing of this id is on any more. The player's own files are never touched.
    auto wait = [&](const QString& id) {
        for (const Jar& jar : jars(folder))
            if (jar.on && (isOurs(ours, id, jar) ? !QFile::rename(jar.path, jar.path + kOff) : about(jar.path).id == id))
                return false;
        there.removeAll(id);
        return true;
    };
    for (const SpeedMod& mod : version.speed) {
        if (!there.contains(mod.id))
            continue;
        for (const QString& other : mod.without) {
            if (!there.contains(other) || besideInstead(folder, mod.id, other))
                continue;
            const auto known = std::find_if(version.speed.begin(), version.speed.end(), [&other](const SpeedMod& each) { return each.id == other; });
            const QString name = known == version.speed.end() ? other : known->name;
            if (ownRenderer && wait(other)) {
                notes << QStringLiteral("%1 waits, because it cannot run beside %2.").arg(name, mod.name);
            } else if (wait(mod.id)) {
                notes << QStringLiteral("%1 waits, because it cannot run beside %2.").arg(mod.name, name);
                break;
            }
        }
    }
    for (bool again = true; again;) {
        again = false;
        for (const SpeedMod& mod : version.speed) {
            if (!there.contains(mod.id) || std::all_of(mod.needs.begin(), mod.needs.end(), [&there](const QString& id) { return there.contains(id); }))
                continue;
            for (const Jar& jar : jars(folder))
                if (jar.on && isOurs(ours, mod.id, jar) && QFile::rename(jar.path, jar.path + kOff)) {
                    notes << QStringLiteral("%1 waits, because it needs %2.").arg(mod.name, mod.needs.join(QStringLiteral(", ")));
                    again = true;
                }
            there.removeAll(mod.id);
        }
    }
    return notes;
}
