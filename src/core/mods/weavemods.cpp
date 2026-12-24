#include "weavemods.h"

#include "util/fs.h"
#include "util/jarentry.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>

#include <algorithm>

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

Mod readMod(const QString& path) {
    const QJsonObject manifest = QJsonDocument::fromJson(JarEntry::read(path, "weave.mod.json")).object();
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

bool Atw::Core::WeaveMods::optional(const QString& id) {
    return std::any_of(std::begin(kAtwMods), std::end(kAtwMods), [&id](const AtwMod& atw) { return id == QLatin1String(atw.id) && atw.need == Need::Optional; });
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
