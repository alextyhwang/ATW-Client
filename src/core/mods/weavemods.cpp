#include "weavemods.h"

#include "util/fs.h"
#include "util/jarentry.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <QSaveFile>

#include <algorithm>

namespace {
enum class Need { Optional, Included, Required, InGame };

struct AtwMod {
    const char* id;
    const char* name;
    Need need;
};

// Included mods always load too, but some packages leave them out on purpose:
// Audio Follow is for Windows. A mod whose jar is off is not in the game's list either, so Safe Walk, which starts off each time, always loads.
constexpr AtwMod kAtwMods[] = {
    {"atw-overlay", "Overlay", Need::Optional},
    {"atw-levelhead", "Level Head", Need::Optional},
    {"atw-safe-walk", "Safe Walk", Need::InGame},
    {"atw-rebrand", "Rebrand", Need::Required},
    {"atw-render-boost", "Render Boost", Need::Required},
    {"rawinput", "Raw Input", Need::Required},
    {"nohitdelay", "No Hit Delay", Need::Required},
    {"atw-feel", "Low Ping Feel", Need::Required},
    {"atw-audio-follow", "Audio Follow", Need::Included},
};

// Several mods in one jar. The game keeps their switches in a file of its own, and so does the launcher.
struct OverlayPart {
    const char* id;
    const char* key;
};
constexpr const char* kOverlay = "atw-overlay";
constexpr const char* kLevelHead = "atw-levelhead";
constexpr OverlayPart kOverlayParts[] = {
    {"minimap", "minimap"}, {"atw-outlines", "outlines"}, {"atw-aim", "optimalZone"}, {"atw-paths", "projectiles"}, {"atw-alerts", "alerts"},
};

const OverlayPart* overlayPart(const QString& id) {
    const auto part = std::find_if(std::begin(kOverlayParts), std::end(kOverlayParts), [&id](const OverlayPart& each) { return id == QLatin1String(each.id); });
    return part == std::end(kOverlayParts) ? nullptr : part;
}

QString overlayFile() {
    return QDir::cleanPath(FS::combinePaths(FS::getWeaveModsDirectory(), QStringLiteral("../atw-overlay.json")));
}

// What the game would read, also from the time when all of it was one mod (OverlayConfig in weave-mods/optimal-zone).
QJsonObject overlaySwitches() {
    QFile file(overlayFile());
    QJsonObject saved = file.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(file.readAll()).object() : QJsonObject();
    if (!saved.contains(QStringLiteral("outlines")) && !saved[QStringLiteral("chams")].toBool(true) && !saved[QStringLiteral("invisible")].toBool(true)) {
        saved[QStringLiteral("outlines")] = false;
        saved[QStringLiteral("chams")] = saved[QStringLiteral("invisible")] = true;
    }
    if (!saved.take(QStringLiteral("enabled")).toBool(true))
        for (const OverlayPart& part : kOverlayParts)
            saved[QLatin1String(part.key)] = false;
    return saved;
}

// Level Head's own settings, with its switch among them. Empty when somebody else's hands made them unreadable.
QString levelHeadFile() {
    return QDir::cleanPath(FS::combinePaths(FS::getWeaveModsDirectory(), QStringLiteral("../atw-levelhead.json")));
}

bool levelHeadOn() {
    QFile file(levelHeadFile());
    return !file.open(QIODevice::ReadOnly) || QJsonDocument::fromJson(file.readAll()).object()[QStringLiteral("enabled")].toBool(true);
}

bool writeJson(const QString& path, const QJsonObject& saved) {
    QSaveFile file(path);
    const QByteArray text = QJsonDocument(saved).toJson(QJsonDocument::Compact);
    return file.open(QIODevice::WriteOnly) && file.write(text) == text.size() && file.commit();
}

bool switchLevelHead(bool on) {
    QFile file(levelHeadFile());
    const QJsonDocument saved = file.open(QIODevice::ReadOnly) ? QJsonDocument::fromJson(file.readAll()) : QJsonDocument(QJsonObject());
    file.close();
    // It holds the player's own key: what cannot be read is not written over.
    if (!saved.isObject())
        return false;
    QJsonObject all = saved.object();
    all[QStringLiteral("enabled")] = on;
    return writeJson(levelHeadFile(), all);
}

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
    if (const OverlayPart* part = overlayPart(id)) {
        const State jar = state(mods, QLatin1String(kOverlay));
        return jar != State::On ? jar : overlaySwitches()[QLatin1String(part->key)].toBool(true) ? State::On : State::Off;
    }
    const QList<Mod> copies = copiesOf(mods, id);
    return copies.isEmpty() ? State::Missing : countEnabled(copies) && (id != QLatin1String(kLevelHead) || levelHeadOn()) ? State::On : State::Off;
}

bool Atw::Core::WeaveMods::optional(const QString& id) {
    return overlayPart(id) || std::any_of(std::begin(kAtwMods), std::end(kAtwMods), [&id](const AtwMod& atw) { return id == QLatin1String(atw.id) && atw.need == Need::Optional; });
}

bool Atw::Core::WeaveMods::inGame(const QString& id) {
    return std::any_of(std::begin(kAtwMods), std::end(kAtwMods), [&id](const AtwMod& atw) { return id == QLatin1String(atw.id) && atw.need == Need::InGame; });
}

QStringList Atw::Core::WeaveMods::missing(const QList<Mod>& mods) {
    QStringList names;
    for (const AtwMod& atw : kAtwMods) {
        if (atw.need == Need::Required && copiesOf(mods, QLatin1String(atw.id)).isEmpty())
            names.append(QLatin1String(atw.name));
    }
    return names;
}

// The files of a mod: at most one copy is on.
static bool setCopies(const QString& id, bool enabled) {
    using namespace Atw::Core;
    QList<Mod> copies = copiesOf(WeaveMods::list(), id);
    if (copies.isEmpty())
        return false;
    // Of several copies the one in use stays, then the newest.
    std::stable_sort(copies.begin(), copies.end(), [](const Mod& a, const Mod& b) {
        return a.enabled != b.enabled ? a.enabled : QFileInfo(a.path).lastModified() > QFileInfo(b.path).lastModified();
    });
    bool done = true;
    for (int i = enabled ? 1 : 0; i < copies.size(); ++i)
        done = WeaveMods::setEnabled(copies[i], false) && done;
    return done && (!enabled || WeaveMods::setEnabled(copies.first(), true));
}

bool Atw::Core::WeaveMods::setEnabled(const QString& id, bool enabled) {
    if (const OverlayPart* part = overlayPart(id)) {
        QJsonObject saved = overlaySwitches();
        const State jar = state(list(), QLatin1String(kOverlay));
        if (jar != State::On) {
            if (!enabled)
                return true;
            // The whole jar was off, so the others stay off.
            for (const OverlayPart& other : kOverlayParts)
                saved[QLatin1String(other.key)] = false;
        }
        saved[QLatin1String(part->key)] = enabled;
        if (!writeJson(overlayFile(), saved))
            return false;
        return jar == State::On || setCopies(QLatin1String(kOverlay), true);
    }
    // Its jar stays on, so that the game lists it.
    if (id == QLatin1String(kLevelHead))
        return !copiesOf(list(), id).isEmpty() && (enabled == levelHeadOn() || switchLevelHead(enabled)) && setCopies(id, true);
    return setCopies(id, enabled);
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
            report(mod, setCopies(mod.id, true), QStringLiteral("%1 was there more than once. Only the newest copy is on now."));
        else if (on == 0 && mod.id == QLatin1String(kLevelHead) && (!levelHeadOn() || switchLevelHead(false)))
            report(mod, setCopies(mod.id, true), QStringLiteral("%1 is off, and in the game's list again."));
        else if (on == 0 && inGame(mod.id))
            report(mod, setCopies(mod.id, true), QStringLiteral("%1 is in the game's list again."));
        else if (on == 0 && needed)
            report(mod, setCopies(mod.id, true), QStringLiteral("%1 was off. The game needs it, so it is on again."));
    }
    for (const QString& name : missing(mods))
        changes.append(QStringLiteral("%1 is missing or damaged. Unpack ATW again to get it back.").arg(name));
    return changes;
}
