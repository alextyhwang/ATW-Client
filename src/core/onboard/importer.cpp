#include "importer.h"

#include <QCryptographicHash>
#include <QDateTime>
#include <QDir>
#include <QDirIterator>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QSaveFile>
#include <QStorageInfo>

#include <algorithm>
#include <functional>

#include "config/config.h"
#include "core/onboard/gameoptions.h"
#include "core/onboard/nbt.h"
#include "core/packs/packselection.h"
#include "core/versions/gameversions.h"
#include "util/fs.h"

namespace {
using namespace Import;

constexpr qint64 kLargest = 32 * 1024 * 1024;       // of a settings file

QByteArray read(const QString& path) {
    QFile file(path);
    return file.size() <= kLargest && file.open(QIODevice::ReadOnly) ? file.readAll() : QByteArray();
}

// Lunar's copy of the options in a folder, when it is the newer one. After playing without Lunar it is an old one.
QByteArray lunarOptions(const QString& folder) {
    const QFileInfo own(folder + QStringLiteral("/options.txt")), copy(folder + QStringLiteral("/optionsLC.txt"));
    return copy.exists() && copy.lastModified().secsTo(own.lastModified()) < 120 ? read(copy.filePath()) : QByteArray();
}

// What Lunar keeps beside its profiles that is the player's. Its files with sign-ins are in the same folder, so everything is named.
const char* const kLunarFiles[] = {"waypoints.json", "pinned_manager.json", "favorite_colors.json", "statistics.json"};
const char* const kProfileFiles[] = {"mods.json", "general.json", "controls.json", "performance.json", "staff_mods.json", "sound_settings.txt", "profanity_filter.txt"};
// Only current builds have these: one file for each mod, beside mods.json with all of them.
const char* const kNewerFiles[] = {"cosmetics.json", "cosmetic-controls.json"};
const char* const kNewerFolders[] = {"mods", "killsounds"};
// The settings format of 1.8.9's build. Lunar brings an older one up to date by itself, and never goes back.
constexpr int kClassicFormat = 7;

QByteArray sum(const QString& path) {
    QFile file(path);
    QCryptographicHash hash(QCryptographicHash::Sha1);
    return file.open(QIODevice::ReadOnly) && hash.addData(&file) ? hash.result().toHex() : QByteArray();
}

// Writes files of this package, and keeps what they were.
class Writer {
public:
    explicit Writer(const QString& replaced) : kept(replaced + '/' + QDateTime::currentDateTime().toString(QStringLiteral("yyyy-MM-dd HH-mm-ss"))) {}

    bool ok = true;

    void write(const QString& path, const QByteArray& bytes) {
        if (!keep(path, bytes))
            return;
        QSaveFile file(path);
        ok &= QDir().mkpath(QFileInfo(path).path()) && file.open(QIODevice::WriteOnly) && file.write(bytes) == bytes.size() && file.commit();
    }

    void remove(const QString& path) {
        if (keep(path, {}))
            ok &= !QFile::exists(path) || QFile::remove(path);
    }

private:
    // False when nothing would change.
    bool keep(const QString& path, const QByteArray& next) {
        if (!QFile::exists(path))
            return true;
        if (read(path) == next)
            return false;
        const QString place = kept + '/' + QDir(FS::getPackageRoot()).relativeFilePath(path).replace(QLatin1String("../"), QString()).remove(QLatin1Char(':'));
        ok &= QDir().mkpath(QFileInfo(place).path()) && (QFile::exists(place) || QFile::copy(path, place));
        return ok;
    }

    QString kept;
};

// The game a version gets its options from: the last one that was played, or one of the same big version from the same months.
const FoundGames::Game& gameFor(const FoundGames::Found& found, const QString& version) {
    const FoundGames::Game& last = found.games.first();
    const QString group = version.section('.', 0, 1);
    for (const FoundGames::Game& game : found.games)
        if (game.kind != FoundGames::Kind::Other && game.version.section('.', 0, 1) == group && game.played.daysTo(last.played) < 90)
            return game;
    return last;
}

int formatOf(const QString& settings) {
    return read(settings + QStringLiteral("/version")).trimmed().toInt();
}

// Everything of a profile, in the format of the build that is going to read it.
void takeProfile(const QString& from, const QString& to, bool classic, bool convert, const QJsonValue& borderless, Writer& writer) {
    for (const char* name : kProfileFiles) {
        const QString file = '/' + QLatin1String(name);
        QByteArray bytes = read(from + file);
        if (bytes.isEmpty())
            continue;
        if (!qstrcmp(name, "performance.json")) {
            // The launcher decides about this one: it hides the hotbar in some versions (modernlaunch.cpp).
            QJsonObject values = QJsonDocument::fromJson(bytes).object();
            if (values.contains(QStringLiteral("hudCaching"))) {
                values.remove(QStringLiteral("hudCaching"));
                bytes = QJsonDocument(values).toJson(QJsonDocument::Compact);
            }
        }
        if (convert && file.endsWith(QLatin1String(".json")))
            bytes = forClassicLunar(bytes, read(to + file));
        if (!qstrcmp(name, "general.json") && classic) {
            // ATW opens 1.8.9 over the whole screen without changing its mode; without this, "fullscreen" in the options would.
            QJsonObject values = QJsonDocument::fromJson(bytes).object();
            values[QStringLiteral("borderlessFullscreen")] = borderless;
            bytes = QJsonDocument(values).toJson(QJsonDocument::Compact);
        }
        writer.write(to + file, bytes);
    }
    if (classic)
        return;
    for (const char* name : kNewerFiles) {
        const QByteArray bytes = read(from + '/' + QLatin1String(name));
        if (!bytes.isEmpty())
            writer.write(to + '/' + QLatin1String(name), bytes);
    }
    for (const char* name : kNewerFolders) {
        const QString source = from + '/' + QLatin1String(name), target = to + '/' + QLatin1String(name);
        QStringList files;
        for (const QFileInfo& file : QDir(source).entryInfoList(QDir::Files | QDir::Hidden | QDir::NoSymLinks))
            files << file.fileName();
        // Lunar takes these for newer than mods.json, so none of another profile may stay.
        for (const QFileInfo& file : QDir(target).entryInfoList(QDir::Files | QDir::Hidden))
            if (!files.contains(file.fileName()))
                writer.remove(file.filePath());
        for (const QString& file : files)
            writer.write(target + '/' + file, read(source + '/' + file));
    }
}

void takeLunar(const FoundGames::Found& found, const QString& target, bool classic, Writer& writer, Result& result) {
    const QString from = found.lunarSettings;
    const QJsonArray theirs = QJsonDocument::fromJson(read(from + QStringLiteral("/profile_manager.json"))).array();
    const QString managerPath = target + QStringLiteral("/profile_manager.json");
    const bool convert = classic && formatOf(from) > kClassicFormat;
    const QJsonValue borderless = QJsonDocument::fromJson(read(target + QStringLiteral("/Default/general.json"))).object()[QStringLiteral("borderlessFullscreen")].toBool(true);
    QJsonArray all;
    QStringList names;
    for (const QString& profile : found.lunarProfiles) {
        QJsonObject entry{{"name", profile}, {"displayName", profile}, {"default", profile == QLatin1String("Default")}, {"active", false}, {"iconName", "crossed-swords"}, {"server", ""}};
        for (const QJsonValue& value : theirs)
            if (value.toObject()[QStringLiteral("name")].toString() == profile)
                entry = value.toObject();
        all << entry;
        names << profile;
    }
    // ATW's own layout stays as a profile beside theirs, and profiles made here stay as well.
    const QString own = QStringLiteral("ATW");
    if (names.contains(QStringLiteral("Default")) && !names.contains(own) && !QFileInfo::exists(target + '/' + own)
            && QFileInfo::exists(target + QStringLiteral("/Default/mods.json"))) {
        takeProfile(target + QStringLiteral("/Default"), target + '/' + own, classic, false, borderless, writer);
        all << QJsonObject{{"name", own}, {"displayName", own}, {"default", false}, {"active", false}, {"iconName", "crossed-swords"}, {"server", ""}};
        names << own;
    }
    for (const QJsonValue& value : QJsonDocument::fromJson(read(managerPath)).array()) {
        QJsonObject entry = value.toObject();
        const QString name = entry[QStringLiteral("name")].toString();
        if (names.contains(name) || !QFileInfo::exists(target + '/' + name + QStringLiteral("/mods.json")))
            continue;
        entry[QStringLiteral("active")] = false;
        entry[QStringLiteral("default")] = false;
        all << entry;
        names << name;
    }
    if (!std::any_of(all.begin(), all.end(), [](const QJsonValue& value) { return value.toObject()[QStringLiteral("active")].toBool(); }) && !all.isEmpty()) {
        QJsonObject first = all.first().toObject();
        first[QStringLiteral("active")] = true;
        all[0] = first;
    }

    for (const QString& profile : found.lunarProfiles)
        takeProfile(from + '/' + profile, target + '/' + profile, classic, convert, borderless, writer);
    for (const char* name : kLunarFiles) {
        const QByteArray bytes = read(from + '/' + QLatin1String(name));
        if (!bytes.isEmpty() && !convert)
            writer.write(target + '/' + QLatin1String(name), bytes);
    }
    writer.write(managerPath, QJsonDocument(all).toJson(QJsonDocument::Compact));
    // The format the files have now, so that Lunar brings the right ones up to date.
    if (!classic && formatOf(from) > 0) {
        writer.write(target + QStringLiteral("/version"), read(from + QStringLiteral("/version")));
        const QByteArray hash = read(from + QStringLiteral("/migrator-hash"));
        if (hash.isEmpty())
            writer.remove(target + QStringLiteral("/migrator-hash"));
        else
            writer.write(target + QStringLiteral("/migrator-hash"), hash);
    }
    result.profiles = int(found.lunarProfiles.size());
}

// The same value as the older build writes it: it has sliders in quotes.
QJsonValue older(const QJsonValue& value, const QJsonValue& there, bool option) {
    if (value.isObject()) {
        QJsonObject result;
        const QJsonObject from = value.toObject(), known = there.toObject();
        for (auto each = from.begin(); each != from.end(); ++each) {
            const bool inside = option || each.key() == QLatin1String("options");
            // Colors are numbers in both.
            result[each.key()] = each.key() == QLatin1String("value") ? each.value() : older(each.value(), known[each.key()], inside);
        }
        return result;
    }
    if (value.isDouble() && (there.isString() || (option && there.isUndefined())))
        return QString::number(value.toDouble(), 'g', 6);
    return value;
}

QStringList watched(const Places& places) {
    QStringList files;
    for (const Target& target : places.targets)
        files << target.folder + QStringLiteral("/options.txt") << target.folder + QStringLiteral("/servers.dat");
    for (const QString& settings : {places.classicLunar, places.newerLunar}) {
        if (settings.isEmpty())
            continue;
        files << settings + QStringLiteral("/profile_manager.json");
        QDirIterator it(settings, QDir::Dirs | QDir::NoDotAndDotDot);
        while (it.hasNext())
            files << it.next() + QStringLiteral("/mods.json");
    }
    return files;
}

QString statePath() {
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/cache/import.json"));
}
}

QString Import::Places::versionOf(int dataVersion) const {
    QString best;
    int bestData = 0;
    for (const Target& target : targets) {
        const int data = FoundGames::knownVersion(target.version) ? FoundGames::dataVersionOf(target.version) : 1 << 30;
        // 1.8.9 opens worlds up to its own time; newer ones bring a world up to date, and an old one never opens a newer.
        if (data >= dataVersion && (best.isEmpty() || data < bestData)) {
            best = target.version;
            bestData = data;
        }
    }
    return best;
}

Import::Places Import::places(const Config& config) {
    Places places;
    for (const GameVersions::Version& version : GameVersions::all())
        places.targets.append({version.id, GameVersions::gameDirectory(config, version), version.packFormat});
    places.classicLunar = FS::combinePaths(FS::getLunarDirectory(), QStringLiteral("settings/game"));
    if (GameVersions::all().size() > 1)
        places.newerLunar = FS::combinePaths(GameVersions::lunarDirectory(), QStringLiteral("settings/game"));
    places.replaced = FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/replaced"));
    return places;
}

bool Import::changed(const Places& places) {
    const QJsonObject before = QJsonDocument::fromJson(read(statePath())).object();
    const QDir root(FS::getPackageRoot());
    for (const QString& file : watched(places)) {
        const QByteArray now = sum(file);
        if (!now.isEmpty() && before[root.relativeFilePath(file)].toString().toLatin1() != now)
            return true;
    }
    return false;
}

void Import::remember(const Places& places) {
    QJsonObject state;
    const QDir root(FS::getPackageRoot());
    for (const QString& file : watched(places)) {
        const QByteArray now = sum(file);
        if (!now.isEmpty())
            state[root.relativeFilePath(file)] = QString::fromLatin1(now);
    }
    QSaveFile file(statePath());
    if (QDir().mkpath(QFileInfo(statePath()).path()) && file.open(QIODevice::WriteOnly)) {
        file.write(QJsonDocument(state).toJson());
        file.commit();
    }
}

QByteArray Import::forClassicLunar(const QByteArray& newer, const QByteArray& there) {
    const QJsonObject from = QJsonDocument::fromJson(newer).object();
    if (from.isEmpty())
        return newer;
    QJsonObject result = older(from, QJsonDocument::fromJson(there).object(), false).toObject();
    result.remove(QStringLiteral("coreVersion"));
    result[QStringLiteral("version")] = kClassicFormat;
    return QJsonDocument(result).toJson(QJsonDocument::Compact);
}

Import::Result Import::take(const FoundGames::Found& found, const Choice& choice, const Places& places) {
    Result result;
    Writer writer(places.replaced);
    if (choice.lunar && !found.lunarProfiles.isEmpty()) {
        takeLunar(found, places.classicLunar, true, writer, result);
        if (!places.newerLunar.isEmpty())
            takeLunar(found, places.newerLunar, false, writer, result);
    }

    QVector<Nbt::Server> servers;
    auto addServers = [&servers](const QByteArray& file) {
        for (const Nbt::Server& server : Nbt::servers(file))
            if (std::none_of(servers.begin(), servers.end(), [&](const Nbt::Server& known) { return known.address == server.address; }))
                servers << server;
    };
    for (const FoundGames::Game& game : found.games)
        addServers(read(game.folder + QStringLiteral("/servers.dat")));
    const QVector<Nbt::Server> theirs = servers;
    result.servers = choice.servers ? int(theirs.size()) : 0;

    for (const Target& target : places.targets) {
        if (choice.servers && !theirs.isEmpty()) {
            servers = theirs;
            addServers(read(target.folder + QStringLiteral("/servers.dat")));      // what is here already stays, below
            writer.write(target.folder + QStringLiteral("/servers.dat"), Nbt::serverList(servers));
        }
        if (found.games.isEmpty() || (!choice.options && !choice.packs))
            continue;
        const FoundGames::Game& game = gameFor(found, target.version);
        const QString path = target.folder + QStringLiteral("/options.txt"), lunarPath = target.folder + QStringLiteral("/optionsLC.txt");
        const QByteArray from = read(game.folder + QStringLiteral("/options.txt")), before = read(path);
        QByteArray options = before;
        if (options.isEmpty() && target.version != QLatin1String(GameVersions::kClassic))
            options = "maxFps:260\nenableVsync:false\nonboardAccessibility:false\n";
        const QByteArray start = options;
        if (choice.options)
            options = GameOptions::convert(from, lunarOptions(game.folder), target.version, options);
        if (choice.packs) {
            QStringList used;
            for (const QString& name : GameOptions::packs(from)) {
                PackInfo pack;
                pack.path = game.folder + QStringLiteral("/resourcepacks/") + name;
                if (name.contains(QLatin1String("..")) || !PackReader::stat(pack))
                    continue;
                PackReader::read(pack, 16);
                if (!pack.listed || !pack.fits(target.packFormat))
                    continue;
                const QString installed = PackSelection::install(pack, target.folder);
                if (!installed.isEmpty())
                    used << installed;
            }
            // Without a pack of theirs the version keeps what it has, such as ATW's own.
            if (!used.isEmpty())
                options = GameOptions::withPacks(options, target.version, used);
            result.packs = qMax(result.packs, int(used.size()));
        }
        if (options == start && !before.isEmpty())
            continue;
        writer.write(path, options);
        // Lunar believes its own copy more. In 1.8.9 it has the same words; newer ones make a new one from options.txt.
        if (QFile::exists(lunarPath)) {
            if (target.version == QLatin1String(GameVersions::kClassic))
                writer.write(lunarPath, GameOptions::intoLunar(read(lunarPath), options));
            else
                writer.remove(lunarPath);
        }
    }
    if (!writer.ok)
        result.problems << QStringLiteral("Some things couldn't be copied. Check that the ATW folder is writable and the disk has room.");
    remember(places);
    return result;
}

// ---- The thread, and the worlds ----

namespace {
struct WorldCopy {
    std::atomic_bool& stop;
    std::function<void(qint64)> copied;

    // Whole or not at all: under another name first, where the game does not look.
    bool copy(const FoundGames::World& world, const QString& gameDir) {
        const QString saves = gameDir + QStringLiteral("/saves"), part = gameDir + QStringLiteral("/.atw-world-part");
        QString target = saves + '/' + world.name;
        for (int number = 2; QFileInfo::exists(target); ++number) {
            if (sum(target + QStringLiteral("/level.dat")) == sum(world.folder + QStringLiteral("/level.dat")))
                return true;        // from an earlier time
            target = QStringLiteral("%1/%2 (%3)").arg(saves, world.name).arg(number);
        }
        QDir(part).removeRecursively();
        bool ok = QDir().mkpath(part) && QDir().mkpath(saves);
        QDirIterator it(world.folder, QDir::Files | QDir::Hidden | QDir::NoSymLinks, QDirIterator::Subdirectories);
        while (ok && !stop && it.hasNext()) {
            const QString from = it.next();
            if (it.fileName() == QLatin1String("session.lock"))
                continue;
            const QString to = part + from.mid(world.folder.size());
            ok = QDir().mkpath(QFileInfo(to).path()) && QFile::copy(from, to);
            copied(it.fileInfo().size());
        }
        if (ok && !stop && QDir().rename(part, target))
            return true;
        QDir(part).removeRecursively();
        return false;
    }
};
}

Importer::Importer(QObject* parent) : QObject(parent) {
    qRegisterMetaType<Import::Result>("Import::Result");
}

Importer::~Importer() {
    stop = true;
    if (thread) {
        thread->wait();
        delete thread;
    }
}

void Importer::start(const FoundGames::Found& found, const Import::Choice& choice, const Import::Places& places) {
    if (thread)
        return;
    busy = true;
    worldsLeft = choice.worlds && !found.worlds.isEmpty();
    thread = QThread::create([this, found, choice, places]() {
        Import::Result result = Import::take(found, choice, places);
        QMetaObject::invokeMethod(this, [this, result]() {
            busy = false;
            emit settled(result);
        });
        result.problems.clear();
        if (choice.worlds) {
            QThread::currentThread()->setPriority(QThread::LowPriority);
            FoundGames::Found all = found;
            if (all.worldBytes == 0)
                FoundGames::measure(all);
            const QStorageInfo disk(FS::getPackageRoot());
            if (disk.isValid() && disk.bytesAvailable() < all.worldBytes + (1ll << 30)) {
                result.problems << QStringLiteral("There isn't enough room on the disk for your worlds. They stay where they are.");
            } else {
                qint64 done = 0, told = 0;
                WorldCopy copy{stop, [&](qint64 bytes) {
                    done += bytes;
                    if (done - told < qMax<qint64>(1, all.worldBytes / 200))
                        return;
                    told = done;
                    QMetaObject::invokeMethod(this, [this, done, total = all.worldBytes]() { emit worldProgress(done, total); });
                }};
                for (const FoundGames::World& world : all.worlds) {
                    if (stop)
                        return;
                    const QString version = places.versionOf(world.dataVersion);
                    for (const Import::Target& target : places.targets)
                        if (target.version == version && copy.copy(world, target.folder))
                            ++result.worlds;
                }
                if (!stop && result.worlds < all.worlds.size())
                    result.problems << QStringLiteral("%1 of your worlds couldn't be copied.").arg(all.worlds.size() - result.worlds);
            }
        }
        QMetaObject::invokeMethod(this, [this, result]() {
            worldsLeft = false;
            thread->wait();
            thread->deleteLater();
            thread = nullptr;
            emit finished(result);
        });
    });
    thread->start();
}
