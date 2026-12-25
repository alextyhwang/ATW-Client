#include "versionfiles.h"

#include <QCryptographicHash>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>
#include <QSaveFile>

#include <algorithm>

namespace {
using namespace VersionFiles;

const QString kObjects = QStringLiteral("data/lunar/shared/assets/objects/");
const QString kClassicObjects = QStringLiteral("data/home/AppData/Roaming/.minecraft/lunarclient/assets/objects/");
const QString kKnown = QStringLiteral("/have.txt");

// Below the package and nowhere else.
bool plain(const QString& path) {
    static const QRegularExpression bad(QStringLiteral("[\\\\:*?\"<>|\\x00-\\x1f]"));
    const QStringList parts = path.split(QLatin1Char('/'));
    return !path.contains(bad) && std::none_of(parts.begin(), parts.end(), [](const QString& part) {
        return part.isEmpty() || part == QLatin1String(".") || part == QLatin1String("..");
    });
}

bool isHash(const QByteArray& text) {
    return (text.size() == 40 || text.size() == 64 || text.size() == 128)
        && std::all_of(text.begin(), text.end(), [](char c) { return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'); });
}

QVector<int> numbers(const QJsonValue& value, int limit, bool& good) {
    QVector<int> result;
    for (const QJsonValue& each : value.toArray()) {
        const int number = each.toInt(-1);
        good = good && number >= 0 && number < limit;
        result << number;
    }
    return result;
}

void listFiles(const QString& folder, QHash<QByteArray, qint64>& found) {
    for (const QFileInfo& file : QDir(folder).entryInfoList(QDir::Files, QDir::Unsorted))
        found.insert(file.fileName().toLatin1(), file.size());
}

QHash<QByteArray, qint64> listObjects(const QString& folder) {
    QHash<QByteArray, qint64> found;
    for (const QString& two : QDir(folder).entryList(QDir::Dirs | QDir::NoDotAndDotDot))
        listFiles(folder + two, found);
    return found;
}

QCryptographicHash::Algorithm kind(const QByteArray& hash) {
    return hash.size() == 40 ? QCryptographicHash::Sha1 : hash.size() == 64 ? QCryptographicHash::Sha256 : QCryptographicHash::Sha512;
}
}

QByteArray VersionFiles::hashOf(const QByteArray& data, const QByteArray& like) {
    return QCryptographicHash::hash(data, kind(like)).toHex();
}

QByteArray VersionFiles::hashOf(const QString& path, const QByteArray& like) {
    QFile file(path);
    QCryptographicHash hash(kind(like));
    return file.open(QIODevice::ReadOnly) && hash.addData(&file) ? hash.result().toHex() : QByteArray();
}

bool VersionFiles::sameHash(const QString& path, const QByteArray& hash) {
    return hashOf(path, hash) == hash;
}

QString VersionFiles::List::address(const QString& usual, const QByteArray& hash) const {
    return mirror.isEmpty() ? usual : mirror + QString::fromLatin1(hash);
}

QString VersionFiles::List::address(const File& file) const {
    return address(file.from.isEmpty() && !server.isEmpty() ? server + QString::fromLatin1(file.hash) : file.from, file.hash);
}

QString VersionFiles::List::address(const Object& object) const {
    return address(QStringLiteral("https://resources.download.minecraft.net/%1/%2").arg(QString::fromLatin1(object.hash.left(2)), QString::fromLatin1(object.hash)), object.hash);
}

QString VersionFiles::marks(const QString& root) {
    const QString file = root + QStringLiteral("/versions/marks.txt");
    return QFile::exists(file) ? file : QString();
}

VersionFiles::List VersionFiles::List::load(const QString& root) {
    QFile file(root + QStringLiteral("/versions/files.json"));
    if (!file.open(QIODevice::ReadOnly))
        return {};
    const QJsonObject from = QJsonDocument::fromJson(file.readAll()).object();
    List list;
    bool good = from["format"].toInt() == 1;
    list.server = from["server"].toString();
    list.mirror = from["mirror"].toString();
    for (const QJsonValue& value : from["files"].toArray()) {
        const QJsonArray row = value.toArray();
        File each{row[0].toString(), row[1].toString().toLatin1(), qint64(row[2].toDouble()), row[3].toString(), row.size() > 4 ? row[4].toString() : QString()};
        for (const QJsonValue& piece : row.size() > 5 ? row[5].toArray() : QJsonArray()) {
            each.pieces << qMakePair(piece.toArray()[0].toString().toLatin1(), qint64(piece.toArray()[1].toDouble()));
            good = good && isHash(each.pieces.last().first) && each.pieces.last().second > 0;
        }
        good = good && (each.to.isEmpty() || plain(each.to)) && isHash(each.hash) && each.size >= 0 && (each.same.isEmpty() || plain(each.same));
        list.files << each;
    }
    for (const QJsonValue& value : from["folders"].toArray()) {
        const QJsonObject row = value.toObject();
        Folder each{row["to"].toString(), numbers(row["unpack"], int(list.files.size()), good), row["strip"].toInt(), {}, row["page"].toBool(), row["java"].toBool(), row["key"].toString().toLatin1()};
        for (const QJsonValue& inside : row["with"].toArray()) {
            const QJsonArray pair = inside.toArray();
            const int number = pair[1].toInt(-1);
            good = good && plain(pair[0].toString()) && number >= 0 && number < list.files.size();
            each.with << qMakePair(pair[0].toString(), number);
        }
        good = good && plain(each.to) && each.to.contains(QLatin1Char('/')) && !each.unpack.isEmpty() && !each.key.isEmpty();
        list.folders << each;
    }
    for (const QJsonValue& value : from["jars"].toArray()) {
        const QJsonObject row = value.toObject();
        Jar each{row["to"].toString(), row["file"].toInt(-1), row["brand"].toBool(), row["patch"].toBool(), row["made"].toString().toLatin1(), qint64(row["size"].toDouble())};
        good = good && plain(each.to) && each.file >= 0 && each.file < list.files.size() && isHash(each.made);
        list.jars << each;
    }
    for (const QJsonValue& value : from["objects"].toArray()) {
        const QList<QByteArray> row = value.toString().toLatin1().split(' ');
        good = good && row.size() == 3 && row[0].size() == 40 && isHash(row[0]);
        if (!good)
            break;
        list.objects.append({row[0], row[1].toLongLong(), row[2].toUInt(nullptr, 16)});
    }
    for (const QJsonValue& value : from["keep"].toArray())
        list.keep.insert(value.toString());
    for (const QJsonValue& value : from["versions"].toArray()) {
        const QJsonObject row = value.toObject();
        Needs needs{numbers(row["files"], int(list.files.size()), good), numbers(row["folders"], int(list.folders.size()), good), numbers(row["jars"], int(list.jars.size()), good),
                    row["objects"].toInt(), row["pack"].toInt(-1)};
        good = good && needs.objects >= 0 && needs.objects < 32 && needs.pack < list.files.size();
        for (const int number : needs.files)
            good = good && !list.files.value(number).to.isEmpty();
        list.versions.insert(row["id"].toString(), needs);
    }
    return good ? list : List();
}

VersionFiles::Disk::Disk(const QString& root, const List& list, const QStringList& shelves, const QStringList& games) : root(root), list(list), shelves(shelves), games(games) {
    QFile file(store() + kKnown);
    if (file.open(QIODevice::ReadOnly))
        for (const QByteArray& line : file.readAll().split('\n'))
            if (const int cut = int(line.indexOf(' ')); cut > 0)
                known.insert(QString::fromUtf8(line.mid(cut + 1)), line.left(cut));
}

QString VersionFiles::Disk::object(const QByteArray& hash) {
    return kObjects + QString::fromLatin1(hash.left(2)) + QLatin1Char('/') + QString::fromLatin1(hash);
}

QString VersionFiles::Disk::classicObject(const QByteArray& hash) {
    return kClassicObjects + QString::fromLatin1(hash.left(2)) + QLatin1Char('/') + QString::fromLatin1(hash);
}

QString VersionFiles::Disk::part(const QByteArray& hash) const {
    return store() + QStringLiteral("/parts/") + QString::fromLatin1(hash);
}

QString VersionFiles::Disk::shelf(const QByteArray& hash, qint64 size) const {
    for (const QString& folder : shelves)
        if (const QFileInfo file(folder + QLatin1Char('/') + QString::fromLatin1(hash)); file.isFile() && file.size() == size)
            return file.filePath();
    return {};
}

qint64 VersionFiles::Disk::toFetch(const QByteArray& hash, qint64 size) const {
    return shelved.value(hash, -1) == size ? 0 : qMax<qint64>(0, size - parts.value(hash));
}

qint64 VersionFiles::Disk::toFetch(const File& file) const {
    if (file.pieces.isEmpty() || shelved.value(file.hash, -1) == file.size)
        return toFetch(file.hash, file.size);
    qint64 bytes = 0;
    for (const auto& piece : file.pieces)
        bytes += toFetch(piece.first, piece.second);
    return bytes;
}

QStringList VersionFiles::Disk::launchers() {
    if (qEnvironmentVariableIsSet("ATW_NEARBY"))
        return qEnvironmentVariable("ATW_NEARBY").split(QDir::listSeparator(), Qt::SkipEmptyParts);
    const QString home = QDir::homePath();
#if defined(Q_OS_WIN)
    const QString roaming = QDir::fromNativeSeparators(qEnvironmentVariable("APPDATA", home + QStringLiteral("/AppData/Roaming")));
    QStringList places{roaming + QStringLiteral("/.minecraft")};
#elif defined(Q_OS_MACOS)
    const QString roaming = home + QStringLiteral("/Library/Application Support");
    QStringList places{roaming + QStringLiteral("/minecraft")};
#else
    const QString roaming = home + QStringLiteral("/.local/share");
    QStringList places{home + QStringLiteral("/.minecraft"), home + QStringLiteral("/.var/app/com.mojang.Minecraft/.minecraft")};
#endif
    for (const char* name : {"/PrismLauncher", "/PolyMC", "/ModrinthApp/meta", "/com.modrinth.theseus/meta"})
        places << roaming + QLatin1String(name);
    places << home + QStringLiteral("/curseforge/minecraft/Install");
    places.erase(std::remove_if(places.begin(), places.end(), [](const QString& place) { return !QFileInfo(place).isDir(); }), places.end());
    return places;
}

QString VersionFiles::Disk::nearby(const File& file) const {
    static const QRegularExpression official(QStringLiteral("^https://(libraries|resources\\.download)\\.minecraft\\.net/|^https://(piston-data|piston-meta|launcher|launchermeta)\\.mojang\\.com/"));
    static const QRegularExpression game(QStringLiteral("(?:/versions/|^runtime/weave/vanilla-)([0-9.]+)(?:/[0-9.]+)?\\.jar$"));
    if (games.isEmpty() || !official.match(file.from).hasMatch())
        return {};
    QStringList inside;
    if (const int at = int(file.to.lastIndexOf(QLatin1String("/libraries/"))); at >= 0)
        inside << file.to.mid(at);
    else if (const auto match = game.match(file.to); match.hasMatch())
        inside << QStringLiteral("/versions/%1/%1.jar").arg(match.captured(1)) << QStringLiteral("/libraries/com/mojang/minecraft/%1/minecraft-%1-client.jar").arg(match.captured(1));
    else if (const int objects = int(file.to.lastIndexOf(QLatin1String("/assets/objects/"))); objects >= 0)
        inside << file.to.mid(objects);
    for (const QString& folder : games)
        for (const QString& place : inside)
            if (const QFileInfo found(folder + place); found.isFile() && found.size() == file.size)
                return found.filePath();
    return {};
}

QString VersionFiles::Disk::nearby(const Object& object) const {
    for (int i = 0; i < theirs.size(); ++i)
        if (theirs[i].value(object.hash, -1) == object.size)
            return games[i] + QStringLiteral("/assets/objects/") + QString::fromLatin1(object.hash.left(2)) + QLatin1Char('/') + QString::fromLatin1(object.hash);
    return {};
}

void VersionFiles::Disk::remember(const QString& to, const QByteArray& hash) {
    if (known.value(to) == hash)
        return;
    known.insert(to, hash);
    QFile file(store() + kKnown);
    if (QDir().mkpath(store()) && file.open(QIODevice::Append))
        file.write(hash + ' ' + to.toUtf8() + '\n');
}

void VersionFiles::Disk::forget(const QStringList& gone) {
    for (const QString& path : gone)
        known.remove(path);
    QSaveFile file(store() + kKnown);
    if (!file.open(QIODevice::WriteOnly))
        return;
    for (auto each = known.cbegin(); each != known.cend(); ++each)
        file.write(each.value() + ' ' + each.key().toUtf8() + '\n');
    file.commit();
}

// A file nobody noted down, because it came with the package or the launcher was closed too early, is read once.
bool VersionFiles::Disk::has(const QString& to, const QByteArray& hash, qint64 size) {
    const QFileInfo file(path(to));
    if (!file.isFile() || file.size() != size)
        return false;
    if (known.value(to) == hash)
        return true;
    if (!sameHash(file.filePath(), hash))
        return false;
    if (QFileInfo::exists(store()))     // only asking must not make the folder
        remember(to, hash);
    else
        known.insert(to, hash);
    return true;
}

bool VersionFiles::Disk::has(int file) {
    const auto found = seen.constFind(file);
    if (found != seen.constEnd())
        return *found;
    const File& each = list.files[file];
    return *seen.insert(file, has(each.to, each.hash, each.size));
}

bool VersionFiles::Disk::has(const Folder& folder) const {
    return known.value(folder.to) == folder.key && QFileInfo(path(folder.to)).isDir();
}

void VersionFiles::Disk::look() {
    seen.clear();
    parts.clear();
    listFiles(store() + QStringLiteral("/parts"), parts);
    shelved.clear();
    for (const QString& folder : shelves)
        listFiles(folder, shelved);
    here = listObjects(path(kObjects));
    if (classic.isEmpty())
        classic = listObjects(path(kClassicObjects));
    if (theirs.isEmpty())
        for (const QString& folder : games)
            theirs << listObjects(folder + QStringLiteral("/assets/objects/"));
}

VersionFiles::Plan VersionFiles::Disk::plan(const QString& version) {
    Plan plan;
    const auto found = list.versions.constFind(version);
    if (found == list.versions.constEnd())
        return plan;
    auto fetch = [&](QVector<int>& where, int number) {
        const File& file = list.files[number];
        if (plan.inputs.contains(number) || plan.files.contains(number))
            return;
        where << number;
        plan.bytes += toFetch(file);
        plan.room += file.pieces.isEmpty() ? file.size : file.size * 2;
    };
    for (const int number : found->files) {
        const File& file = list.files[number];
        if (has(number))
            continue;
        if ((!file.same.isEmpty() && QFileInfo(path(file.same)).size() == file.size) || !nearby(file).isEmpty())
            plan.copies << number;
        else
            fetch(plan.files, number);
    }
    // The player may have a pack here, or have taken ours away after playing. Only a new folder gets it, or an old copy of it goes.
    if (found->pack >= 0) {
        const File& file = list.files[found->pack];
        const bool there = QFileInfo::exists(path(file.to)), played = QFileInfo::exists(path(QStringLiteral("data/games/%1/options.txt").arg(version)));
        if ((there || !played) && !has(file.to, file.hash, file.size))
            fetch(plan.files, found->pack);
    }
    for (const int number : found->folders) {
        const Folder& folder = list.folders[number];
        if (has(folder))
            continue;
        plan.folders << number;
        for (const int archive : folder.unpack) {
            fetch(plan.inputs, archive);
            plan.room += list.files[archive].size * 3;
        }
        for (const auto& inside : folder.with)
            fetch(plan.inputs, inside.second);
    }
    // The calls we put into these jars belong together, so they are changed together.
    bool patch = false;
    for (const int number : found->jars)
        if (const Jar& jar = list.jars[number]; !has(jar.to, jar.made, jar.size)) {
            plan.jars << number;
            patch = patch || jar.patch;
        }
    for (const int number : found->jars)
        if (patch && list.jars[number].patch && !plan.jars.contains(number))
            plan.jars << number;
    for (const int number : plan.jars) {
        fetch(plan.inputs, list.jars[number].file);
        plan.room += list.jars[number].size * 2;
    }
    for (int i = 0; i < list.objects.size(); ++i) {
        const Object& object = list.objects[i];
        if (!(object.lists >> found->objects & 1) || here.value(object.hash, -1) == object.size)
            continue;
        if (classic.value(object.hash, -1) == object.size) {
            plan.links << i;
            continue;
        }
        if (!nearby(object).isEmpty()) {
            plan.others << i;
            plan.room += object.size;
            continue;
        }
        plan.objects << i;
        plan.bytes += toFetch(object.hash, object.size);
        plan.room += object.size;
    }
    return plan;
}

QStringList VersionFiles::Disk::remove(const QString& version, const QStringList& others) {
    const Needs needs = list.versions.value(version);
    QSet<int> files, folders, jars;
    quint32 lists = 0;
    for (const QString& other : others) {
        const Needs theirs = list.versions.value(other);
        files += QSet<int>(theirs.files.begin(), theirs.files.end());
        folders += QSet<int>(theirs.folders.begin(), theirs.folders.end());
        jars += QSet<int>(theirs.jars.begin(), theirs.jars.end());
        lists |= 1u << theirs.objects;
    }
    QStringList gone, stayed;
    QSet<QString> parents;
    auto take = [&](const QString& to) {
        const QString file = path(to);
        if (!QFileInfo::exists(file) || QFile::remove(file)) {
            gone << to;
            parents.insert(QFileInfo(file).path());
        } else {
            stayed << to;
        }
    };
    for (const int number : needs.files)
        if (!files.contains(number) && !list.keep.contains(list.files[number].to))
            take(list.files[number].to);
    for (const int number : needs.jars)
        if (!jars.contains(number))
            take(list.jars[number].to);
    for (const int number : needs.folders)
        if (!folders.contains(number)) {
            const QString& to = list.folders[number].to;
            (!QFileInfo::exists(path(to)) || QDir(path(to)).removeRecursively() ? gone : stayed) << to;
        }
    if (!version.isEmpty() && list.versions.contains(version))
        for (const Object& object : list.objects)
            if ((object.lists >> needs.objects & 1) && !(object.lists & lists)) {
                const QString file = path(Disk::object(object.hash));
                if (QFile::remove(file))
                    parents.insert(QFileInfo(file).path());
                else if (QFileInfo::exists(file))
                    stayed << Disk::object(object.hash);
            }
    // Empty folders go too, up to the ones that are always there.
    const QStringList stops{path(QStringLiteral("data/lunar")), path(QStringLiteral("data/games")), path(QStringLiteral("versions")),
                            path(QStringLiteral("data/home/AppData/Roaming/.minecraft"))};
    for (QString folder : parents)
        while (std::any_of(stops.begin(), stops.end(), [&folder](const QString& stop) { return folder.startsWith(stop + QLatin1Char('/')); }) && QDir().rmdir(folder))
            folder = QFileInfo(folder).path();
    forget(gone);
    look();
    return stayed;
}
