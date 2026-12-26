#include "foundgames.h"

#include <QDir>
#include <QDirIterator>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>
#include <QSet>

#include <algorithm>

#include "core/onboard/nbt.h"
#include "core/packs/packscanner.h"

namespace {
using namespace FoundGames;

// Every release of a version this client offers, and the ends of the ones between. From the games' own options.txt.
const struct { int data; const char* version; } kVersions[] = {
    {0, "1.8.9"},      {169, "1.9"},      {184, "1.9.4"},    {510, "1.10"},     {512, "1.10.2"},   {819, "1.11"},     {922, "1.11.2"},
    {1139, "1.12"},    {1343, "1.12.2"},  {1519, "1.13"},    {1631, "1.13.2"},  {1952, "1.14"},    {1976, "1.14.4"},  {2225, "1.15"},
    {2230, "1.15.2"},  {2566, "1.16"},    {2580, "1.16.3"},  {2586, "1.16.5"},  {2724, "1.17"},    {2730, "1.17.1"},  {2860, "1.18"},
    {2865, "1.18.1"},  {2975, "1.18.2"},  {3105, "1.19"},    {3117, "1.19.1"},  {3120, "1.19.2"},  {3218, "1.19.3"},  {3337, "1.19.4"},
    {3463, "1.20"},    {3465, "1.20.1"},  {3578, "1.20.2"},  {3698, "1.20.3"},  {3700, "1.20.4"},  {3837, "1.20.5"},  {3839, "1.20.6"},
    {3953, "1.21"},    {3955, "1.21.1"},  {4080, "1.21.2"},  {4082, "1.21.3"},  {4189, "1.21.4"},  {4325, "1.21.5"},  {4435, "1.21.6"},
    {4438, "1.21.7"},  {4440, "1.21.8"},  {4554, "1.21.9"},  {4556, "1.21.10"}, {4671, "1.21.11"}, {4786, "26.1"},    {4788, "26.1.1"},
    {4790, "26.1.2"},  {4903, "26.2"},    {5023, "26.3"},    {5136, "26.4"},    {5141, "26.4.1"},
};

constexpr int kMostFolders = 400;
constexpr int kMostWorlds = 500;

QByteArray read(const QString& path, qint64 most) {
    QFile file(path);
    return file.size() <= most && file.open(QIODevice::ReadOnly) ? file.readAll() : QByteArray();
}

QStringList folders(const QString& root) {
    QStringList result;
    QDirIterator it(root, QDir::Dirs | QDir::NoDotAndDotDot | QDir::Hidden);
    while (it.hasNext() && result.size() < kMostFolders)
        result << it.next();
    return result;
}

qint64 sizeOf(const QString& folder) {
    qint64 bytes = 0;
    QDirIterator it(folder, QDir::Files | QDir::Hidden | QDir::NoSymLinks, QDirIterator::Subdirectories);
    while (it.hasNext()) {
        it.next();
        bytes += it.fileInfo().size();
    }
    return bytes;
}

class Search {
public:
    Found found;

    void run() {
        // The game itself. Its profiles may have folders of their own, and say which version was played last.
        QString played;
        QDateTime when;
        QStringList own;
        const QJsonObject profiles = QJsonDocument::fromJson(read(at.minecraft + QStringLiteral("/launcher_profiles.json"), 8 << 20)).object()[QStringLiteral("profiles")].toObject();
        for (const QJsonValue& value : profiles) {
            const QJsonObject profile = value.toObject();
            const QString folder = profile[QStringLiteral("gameDir")].toString();
            if (!folder.isEmpty())
                own << QDir::fromNativeSeparators(folder);
            const QDateTime last = QDateTime::fromString(profile[QStringLiteral("lastUsed")].toString(), Qt::ISODate);
            const QString version = plain(profile[QStringLiteral("lastVersionId")].toString());
            if (!version.isEmpty() && last.isValid() && (!when.isValid() || last > when)) {
                when = last;
                played = version;
            }
        }
        add(Kind::Minecraft, QStringLiteral("Minecraft"), at.minecraft);
        for (const QString& folder : own)
            add(Kind::Minecraft, QStringLiteral("Minecraft"), folder);

        // Lunar has had three places for its game folders, and one the player may choose.
        const QString lunar = at.home + QStringLiteral("/.lunarclient");
        const QString chosen = QJsonDocument::fromJson(read(lunar + QStringLiteral("/settings/launcher.json"), 4 << 20)).object()
            [QStringLiteral("settings")].toObject()[QStringLiteral("gameDirectory")].toString();
        for (const QString& root : {lunar + QStringLiteral("/profiles"), lunar + QStringLiteral("/profiles/lunar"), lunar + QStringLiteral("/profiles/vanilla")})
            for (const QString& folder : folders(root))
                add(Kind::Lunar, QStringLiteral("Lunar"), folder, plain(QFileInfo(folder).fileName()));
        add(Kind::Lunar, QStringLiteral("Lunar"), at.minecraft + QStringLiteral("/lunarclient"));
        if (!chosen.isEmpty())
            add(Kind::Lunar, QStringLiteral("Lunar"), QDir::fromNativeSeparators(chosen));
        lunarProfiles(lunar + QStringLiteral("/settings/game"));

        // Badlion plays in .minecraft, so its options are already there.
        const bool badlion = QDir(at.roaming + QStringLiteral("/Badlion Client")).exists() || QDir(at.local + QStringLiteral("/Badlion Client")).exists()
            || QDir(at.local + QStringLiteral("/Programs/Badlion Client")).exists() || QDir(at.home + QStringLiteral("/.badlion")).exists()
            || !QDir(at.minecraft).entryList({QStringLiteral("BLClient*")}, QDir::Dirs).isEmpty();
        for (const QString& folder : {at.roaming + QStringLiteral("/Badlion Client"), at.home + QStringLiteral("/.badlion")})
            add(Kind::Badlion, QStringLiteral("Badlion"), folder);

        // Other launchers keep one folder for each instance, next to the packs the Packs tab already knows.
        for (const PackPlace& place : PackPlaces::all(QString())) {
            const QString folder = QFileInfo(place.folder).path();
            if (place.label != QLatin1String("Minecraft") && place.label != QLatin1String("Lunar") && place.label != QLatin1String("Badlion")
                    && place.label != QLatin1String("Downloads"))
                add(Kind::Other, place.label, folder);
            countPacks(place);
        }

        std::stable_sort(found.games.begin(), found.games.end(), [](const Game& a, const Game& b) {
            // Modpacks and the like come after the games people play every day.
            if ((a.kind == Kind::Other) != (b.kind == Kind::Other))
                return b.kind == Kind::Other;
            return a.played > b.played;
        });
        std::stable_sort(found.worlds.begin(), found.worlds.end(), [](const World& a, const World& b) { return a.played > b.played; });
        found.servers = int(addresses.size());
        found.packs = int(packs.size());
        for (const Kind kind : {Kind::Minecraft, Kind::Lunar, Kind::Badlion, Kind::Other})
            if (std::any_of(found.games.begin(), found.games.end(), [kind](const Game& game) { return game.kind == kind; })
                    || (kind == Kind::Lunar && !found.lunarProfiles.isEmpty()) || (kind == Kind::Badlion && badlion))
                found.kinds << kind;
        if (!found.games.isEmpty())
            found.lastVersion = found.games.first().version;
        // Minecraft's launcher knows better than its options file, which other launchers write as well.
        if (!played.isEmpty() && (found.games.isEmpty() || found.games.first().kind == Kind::Minecraft))
            found.lastVersion = played;
    }

private:
    // "1.21.4" out of "fabric-loader-0.16.9-1.21.4"; nothing out of "latest-release".
    static QString plain(const QString& name) {
        static const QRegularExpression number(QStringLiteral("(?:^|[^0-9.])((?:1|2[0-9])\\.\\d{1,2}(?:\\.\\d{1,2})?)$"));
        const QRegularExpressionMatch match = number.match(name);
        return match.hasMatch() ? match.captured(1) : QString();
    }

    void add(Kind kind, const QString& name, const QString& folder, const QString& version = {}) {
        if (PackPlaces::guarded(folder, at))
            return;
        const QFileInfo options(folder + QStringLiteral("/options.txt"));
        const QString key = QFileInfo(folder).canonicalFilePath().toLower();
        if (key.isEmpty() || seen.contains(key) || !options.isFile())
            return;
        seen.insert(key);
        Game game;
        game.kind = kind;
        game.name = name;
        game.folder = QDir::cleanPath(folder);
        // Lunar saves its own copy at every change and the other one not always.
        game.played = qMax(options.lastModified(), QFileInfo(folder + QStringLiteral("/optionsLC.txt")).lastModified());
        const QByteArray text = read(options.filePath(), 4 << 20);
        const int line = text.startsWith("version:") ? 0 : int(text.indexOf("\nversion:")) + 1;
        if (line > 0 || text.startsWith("version:"))
            game.dataVersion = text.mid(line + 8, 12).split('\n').first().trimmed().toInt();
        const QString exact = versionOf(game.dataVersion);
        game.version = exact.isEmpty() || (!version.isEmpty() && !exact.startsWith(version)) ? version : exact;
        if (game.version.isEmpty())
            game.version = exact;
        found.games << game;

        for (const Nbt::Server& server : Nbt::servers(read(folder + QStringLiteral("/servers.dat"), 32 << 20)))
            addresses.insert(server.address);
        for (const QString& world : folders(folder + QStringLiteral("/saves"))) {
            const QFileInfo level(world + QStringLiteral("/level.dat"));
            if ((QFileInfo(world).isSymLink() && PackPlaces::guarded(world, at)) || !level.isFile() || found.worlds.size() >= kMostWorlds)
                continue;
            const int data = Nbt::worldVersion(read(level.filePath(), 32 << 20));
            if (data >= 0)
                found.worlds << World{QDir::cleanPath(world), QFileInfo(world).fileName(), data, 0, level.lastModified()};
        }
    }

    void lunarProfiles(const QString& settings) {
        QStringList names;
        for (const QString& folder : folders(settings))
            if (QFileInfo::exists(folder + QStringLiteral("/mods.json")))
                names << QFileInfo(folder).fileName();
        if (names.isEmpty())
            return;
        for (const QJsonValue& value : QJsonDocument::fromJson(read(settings + QStringLiteral("/profile_manager.json"), 4 << 20)).array()) {
            const QJsonObject profile = value.toObject();
            const int at = int(names.indexOf(profile[QStringLiteral("name")].toString()));
            if (profile[QStringLiteral("active")].toBool() && at > 0)
                names.move(at, 0);
        }
        found.lunarSettings = settings;
        found.lunarProfiles = names;
    }

    void countPacks(const PackPlace& place) {
        if (place.label == QLatin1String("Downloads"))
            return;
        QDirIterator it(place.folder, QDir::Files | QDir::Dirs | QDir::NoDotAndDotDot);
        while (it.hasNext() && packs.size() < 5000) {
            const QString path = it.next();
            if (it.fileInfo().isDir() ? QFileInfo::exists(path + QStringLiteral("/pack.mcmeta")) : path.endsWith(QLatin1String(".zip"), Qt::CaseInsensitive))
                packs.insert(it.fileName().toLower());
        }
    }

    const PackPlaces::Home at = PackPlaces::home();
    QSet<QString> seen, addresses, packs;
};
}

FoundGames::Found FoundGames::search() {
    Search search;
    search.run();
    return search.found;
}

void FoundGames::measure(Found& found) {
    found.worldBytes = 0;
    for (World& world : found.worlds) {
        world.bytes = sizeOf(world.folder);
        found.worldBytes += world.bytes;
    }
}

QString FoundGames::versionOf(int dataVersion) {
    if (dataVersion > std::end(kVersions)[-1].data)
        return {};
    QString version = QStringLiteral("1.8.9");
    for (const auto& known : kVersions)
        if (known.data <= dataVersion)
            version = QLatin1String(known.version);
    return version;
}

int FoundGames::dataVersionOf(const QString& version) {
    for (const auto& known : kVersions)
        if (version == QLatin1String(known.version))
            return known.data;
    return 0;
}

bool FoundGames::knownVersion(const QString& version) {
    return std::any_of(std::begin(kVersions), std::end(kVersions), [&](const auto& known) { return version == QLatin1String(known.version); });
}
