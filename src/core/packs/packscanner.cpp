#include "packscanner.h"

#include <QCoreApplication>
#include <QDataStream>
#include <QDateTime>
#include <QDir>
#include <QDirIterator>
#include <QElapsedTimer>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <QMutex>
#include <QPointer>
#include <QSaveFile>
#include <QSet>
#include <QStandardPaths>
#include <QThread>
#include <QThreadPool>

#include <algorithm>
#include <atomic>

#ifdef Q_OS_WIN
#include <windows.h>
#include <shlobj.h>
#else
#include <pwd.h>
#include <unistd.h>
#endif

namespace {
#ifdef Q_OS_WIN
QString userFolder(int csidl, const QString& otherwise) {
    wchar_t path[MAX_PATH];
    if (SHGetFolderPathW(nullptr, csidl, nullptr, SHGFP_TYPE_CURRENT, path) != S_OK)
        return otherwise;
    return QDir::fromNativeSeparators(QString::fromWCharArray(path));
}
#endif

QString userHome() {
#ifdef Q_OS_WIN
    return userFolder(CSIDL_PROFILE, QDir::homePath());
#else
    const passwd* user = getpwuid(getuid());
    return user && user->pw_dir && *user->pw_dir ? QFile::decodeName(user->pw_dir) : QDir::homePath();
#endif
}

constexpr quint32 kCacheMagic = 0x41545750;   // "ATWP"
constexpr quint32 kCacheVersion = 2;     // also counted up when packkind.cpp judges differently
constexpr int kMaxCandidates = 20000;
constexpr int kBatchMs = 25;

QString pathKey(const QString& path) {
#ifdef Q_OS_LINUX
    return path;
#else
    return path.toLower();
#endif
}

// Files a cloud drive keeps online only would be downloaded by reading them.
bool onlineOnly(const QString& path) {
#ifdef Q_OS_WIN
    const DWORD attributes = GetFileAttributesW(reinterpret_cast<const wchar_t*>(QDir::toNativeSeparators(path).utf16()));
    constexpr DWORD recallOnAccess = 0x00400000, recallOnOpen = 0x00040000;
    return attributes == INVALID_FILE_ATTRIBUTES
        || (attributes & (FILE_ATTRIBUTE_OFFLINE | recallOnAccess | recallOnOpen));
#else
    Q_UNUSED(path);
    return false;
#endif
}

QStringList subfolders(const QString& folder) {
    QStringList result;
    QDirIterator it(folder, QDir::Dirs | QDir::NoDotAndDotDot);
    while (it.hasNext() && result.size() < 2000)
        result << it.next();
    return result;
}

QDataStream& operator<<(QDataStream& out, const PackFile& file) {
    return out << file.name << file.flags << file.method << file.packed << file.full << file.crc << file.offset;
}

QDataStream& operator>>(QDataStream& in, PackFile& file) {
    return in >> file.name >> file.flags >> file.method >> file.packed >> file.full >> file.crc >> file.offset;
}

QDataStream& operator<<(QDataStream& out, const PackKind& kind) {
    out << kind.words << kind.overlay << quint16(kind.pictures.size());
    for (const PackPicture& picture : kind.pictures)
        out << quint8(picture.part) << picture.classic << picture.file;
    return out;
}

QDataStream& operator>>(QDataStream& in, PackKind& kind) {
    quint16 count = 0;
    in >> kind.words >> kind.overlay >> count;
    for (int i = 0; i < count && in.status() == QDataStream::Ok; ++i) {
        PackPicture picture;
        quint8 part = 0;
        in >> part >> picture.classic >> picture.file;
        picture.part = PackPicture::Part(part);
        kind.pictures << picture;
    }
    return in;
}

QHash<QString, PackInfo> loadCache(const QString& path, int iconPixels) {
    QHash<QString, PackInfo> cache;
    QFile file(path);
    if (!file.open(QIODevice::ReadOnly) || file.size() > 256 * 1024 * 1024)
        return cache;
    QDataStream in(&file);
    in.setVersion(QDataStream::Qt_5_15);
    quint32 magic = 0, version = 0;
    qint32 pixels = 0, count = 0;
    in >> magic >> version >> pixels >> count;
    if (magic != kCacheMagic || version != kCacheVersion || pixels != iconPixels || count < 0 || count > kMaxCandidates)
        return cache;
    for (int i = 0; i < count && in.status() == QDataStream::Ok; ++i) {
        PackInfo pack;
        quint8 state = 0;
        in >> pack.path >> pack.folder >> pack.size >> pack.modified >> state >> pack.format >> pack.minFormat
           >> pack.maxFormat >> pack.listed >> pack.description >> pack.icon >> pack.identity >> pack.iconFile >> pack.kind;
        if (in.status() != QDataStream::Ok || state > quint8(PackInfo::State::Ready))
            break;
        pack.state = PackInfo::State(state);
        cache.insert(pathKey(pack.path), pack);
    }
    return cache;
}

void saveCache(const QString& path, int iconPixels, const QVector<PackInfo>& packs) {
    if (!QDir().mkpath(QFileInfo(path).absolutePath()))
        return;
    QSaveFile file(path);
    if (!file.open(QIODevice::WriteOnly))
        return;
    QDataStream out(&file);
    out.setVersion(QDataStream::Qt_5_15);
    out << kCacheMagic << kCacheVersion << qint32(iconPixels) << qint32(packs.size());
    for (const PackInfo& pack : packs)
        out << pack.path << pack.folder << pack.size << pack.modified << quint8(pack.state) << pack.format
            << pack.minFormat << pack.maxFormat << pack.listed << pack.description << pack.icon << pack.identity << pack.iconFile << pack.kind;
    file.commit();
}

class Places {
public:
    explicit Places(const PackPlaces::Home& at) : at(at) {}
    QVector<PackPlace> list;

    void add(const QString& label, const QString& folder, bool nested = true, bool ours = false) {
        const QFileInfo info(folder);
        if (folder.isEmpty() || (!ours && PackPlaces::guarded(folder, at)) || !info.isDir())
            return;
        const QString key = pathKey(info.canonicalFilePath());
        if (seen.contains(key))
            return;
        seen.insert(key);
        list.append({label, QDir::cleanPath(folder), nested});
    }

    // <root>/<instance>/[inner/]resourcepacks
    void addInstances(const QString& label, const QString& root) {
        if (root.isEmpty() || PackPlaces::guarded(root, at) || !QFileInfo(root).isDir())
            return;
        for (const QString& instance : subfolders(root))
            for (const char* inner : {"", "/.minecraft", "/minecraft", "/instance"})
                add(label, instance + QLatin1String(inner) + QStringLiteral("/resourcepacks"));
    }

private:
    const PackPlaces::Home& at;
    QSet<QString> seen;
};
}

QString PackPlaces::gameFolder(const QString& gameDir) {
    return QDir::cleanPath(gameDir + QStringLiteral("/resourcepacks"));
}

PackPlaces::Home PackPlaces::home() {
    Home at;
#ifdef ATW_TESTING
    const QString made = qEnvironmentVariable("ATW_TEST_HOME");
#else
    const QString made;
#endif
    at.test = !made.isEmpty();
    at.home = at.test ? QDir::fromNativeSeparators(made) : userHome();
#if defined(Q_OS_WIN)
    at.roaming = at.home + QStringLiteral("/AppData/Roaming");
    at.local = at.home + QStringLiteral("/AppData/Local");
    if (!at.test) {
        at.roaming = userFolder(CSIDL_APPDATA, at.roaming);
        at.local = userFolder(CSIDL_LOCAL_APPDATA, at.local);
    }
    at.minecraft = at.roaming + QStringLiteral("/.minecraft");
#elif defined(Q_OS_MACOS)
    at.roaming = at.local = at.home + QStringLiteral("/Library/Application Support");
    at.minecraft = at.roaming + QStringLiteral("/minecraft");
#else
    at.roaming = at.local = at.home + QStringLiteral("/.local/share");
    at.minecraft = at.home + QStringLiteral("/.minecraft");
#endif
    at.downloads = at.test ? at.home + QStringLiteral("/Downloads") : QStandardPaths::writableLocation(QStandardPaths::DownloadLocation);
    at.documents = at.test ? at.home + QStringLiteral("/Documents") : QStandardPaths::writableLocation(QStandardPaths::DocumentsLocation);
    return at;
}

bool PackPlaces::guarded(const QString& path, const Home& at) {
#ifdef Q_OS_MACOS
    const bool mac = true;
#elif defined(ATW_TESTING)
    const bool mac = qEnvironmentVariableIsSet("ATW_TEST_GUARDED");
#else
    const bool mac = false;
#endif
    if (!mac || path.isEmpty())
        return false;
    const auto inside = [&at](const QString& where) {
        for (const QString& folder : {at.downloads, at.documents, at.home + QStringLiteral("/Downloads"), at.home + QStringLiteral("/Documents"), at.home + QStringLiteral("/Desktop"),
                                      at.home + QStringLiteral("/Library/Mobile Documents"), at.home + QStringLiteral("/Library/CloudStorage"),
                                      at.home + QStringLiteral("/Library/Containers"), at.home + QStringLiteral("/Library/Group Containers"), QStringLiteral("/Volumes")})
            if (where.compare(folder, Qt::CaseInsensitive) == 0 || where.startsWith(folder + QLatin1Char('/'), Qt::CaseInsensitive))
                return true;
        return false;
    };
    // Following a link opens nothing, so it asks nothing either.
    return inside(QDir::cleanPath(path)) || inside(QFileInfo(path).canonicalFilePath());
}

QVector<PackPlace> PackPlaces::all(const QString& gameDir) {
    const Home at = PackPlaces::home();
    const QString home = at.home, roaming = at.roaming, local = at.local, minecraft = at.minecraft;
    Places places(at);
    if (!gameDir.isEmpty())
        places.add(QStringLiteral("ATW Client"), gameFolder(gameDir), true, true);

    // Badlion, Feather, LabyMod and OptiFine use .minecraft itself; some clients keep a
    // folder or an isolated version inside it.
    places.add(QStringLiteral("Minecraft"), minecraft + QStringLiteral("/resourcepacks"));
    places.addInstances(QStringLiteral("Minecraft"), minecraft);
    places.addInstances(QStringLiteral("Minecraft"), minecraft + QStringLiteral("/versions"));
    QFile profiles(minecraft + QStringLiteral("/launcher_profiles.json"));
    if (profiles.open(QIODevice::ReadOnly) && profiles.size() < 8 * 1024 * 1024) {
        const QJsonObject all = QJsonDocument::fromJson(profiles.readAll()).object().value(QStringLiteral("profiles")).toObject();
        for (const QJsonValue& profile : all) {
            const QString folder = profile.toObject().value(QStringLiteral("gameDir")).toString();
            if (!folder.isEmpty())
                places.add(QStringLiteral("Minecraft"), QDir::fromNativeSeparators(folder) + QStringLiteral("/resourcepacks"));
        }
    }

    const QString lunar = home + QStringLiteral("/.lunarclient");
    places.addInstances(QStringLiteral("Lunar"), lunar + QStringLiteral("/profiles"));
    places.addInstances(QStringLiteral("Lunar"), lunar + QStringLiteral("/profiles/lunar"));
    places.addInstances(QStringLiteral("Lunar"), lunar + QStringLiteral("/offline"));

    // Prism and its relatives: instances may be moved with InstanceDir.
    const struct { const char* label; const char* folder; const char* settings; } multi[] = {
        {"Prism", "PrismLauncher", "prismlauncher.cfg"},
        {"PolyMC", "PolyMC", "polymc.cfg"},
        {"MultiMC", "MultiMC", "multimc.cfg"},
    };
    const QString downloads = at.downloads;
    for (const auto& launcher : multi) {
        const QString name = QLatin1String(launcher.folder);
        for (const QString& root : {roaming + '/' + name, local + '/' + name, local + "/Programs/" + name,
                                    home + '/' + name, home + "/Desktop/" + name, downloads + '/' + name,
                                    home + "/scoop/persist/" + name.toLower(),
#ifdef Q_OS_WIN
                                    at.test ? QString() : "C:/" + name,
#endif
                                    roaming + "/multimc"}) {
            if (guarded(root, at))
                continue;
            QString instances = QStringLiteral("instances");
            QFile settings(root + '/' + QLatin1String(launcher.settings));
            if (settings.open(QIODevice::ReadOnly)) {
                const QList<QByteArray> lines = settings.read(256 * 1024).split('\n');
                for (const QByteArray& line : lines)
                    if (line.startsWith("InstanceDir="))
                        instances = QString::fromUtf8(line.mid(12).trimmed()).replace(QLatin1String("\\\\"), QLatin1String("/"));
            }
            places.addInstances(QLatin1String(launcher.label), QDir(root).absoluteFilePath(instances));
        }
    }

    places.addInstances(QStringLiteral("Modrinth"), roaming + QStringLiteral("/ModrinthApp/profiles"));
    places.addInstances(QStringLiteral("Modrinth"), roaming + QStringLiteral("/com.modrinth.theseus/profiles"));
    const QString documents = at.documents;
    for (const QString& root : {home + "/curseforge/minecraft/Instances", documents + "/curseforge/minecraft/Instances",
                                home + "/Twitch/Minecraft/Instances", documents + "/Curse/Minecraft/Instances"})
        places.addInstances(QStringLiteral("CurseForge"), root);
    for (const QString& root : {roaming + "/.feather", home + "/.feather"}) {
        places.add(QStringLiteral("Feather"), root + QStringLiteral("/resourcepacks"));
        places.addInstances(QStringLiteral("Feather"), root);
    }
    places.add(QStringLiteral("Badlion"), roaming + QStringLiteral("/Badlion Client/resourcepacks"));
    places.addInstances(QStringLiteral("ATLauncher"), roaming + QStringLiteral("/ATLauncher/instances"));
    places.addInstances(QStringLiteral("GDLauncher"), roaming + QStringLiteral("/gdlauncher_next/instances"));
    places.addInstances(QStringLiteral("GDLauncher"), roaming + QStringLiteral("/gdlauncher_carbon/data/instances"));
    places.addInstances(QStringLiteral("FTB"), local + QStringLiteral("/.ftba/instances"));
    places.addInstances(QStringLiteral("FTB"), home + QStringLiteral("/.ftba/instances"));
    places.addInstances(QStringLiteral("Technic"), roaming + QStringLiteral("/.technic/modpacks"));
    places.add(QStringLiteral("TLauncher"), roaming + QStringLiteral("/.tlauncher/legacy/Minecraft/game/resourcepacks"));

    places.add(QStringLiteral("Downloads"), downloads, false);
    return places.list;
}

struct PackScanner::Job : std::enable_shared_from_this<PackScanner::Job> {
    QThreadPool pool;
    std::atomic_bool cancelled{false};
    QPointer<QObject> receiver;
    std::function<void(const QVector<FoundPack>&)> found;
    std::function<void()> done;
    QString gameDir, cacheFile;
    int iconPixels = 0;

    QMutex mutex;               // guards what follows
    QVector<FoundPack> batch;
    QVector<PackInfo> remember;
    QElapsedTimer sinceBatch;
    bool changed = false;
    int cached = 0;
    std::atomic_int pending{1};  // the folder walk, plus each pack being read

    void deliver(QVector<FoundPack> packs) {
        if (packs.isEmpty() || cancelled)
            return;
        std::weak_ptr<Job> self = weak_from_this();
        // Posted to the application object: receiver is only touched on its own thread.
        QMetaObject::invokeMethod(QCoreApplication::instance(), [self, packs = std::move(packs)]() {
            const std::shared_ptr<Job> job = self.lock();
            if (job && !job->cancelled && job->receiver)
                job->found(packs);
        }, Qt::QueuedConnection);
    }

    void take(const FoundPack& pack) {
        QVector<FoundPack> ready;
        {
            QMutexLocker lock(&mutex);
            remember.append(pack.info);
            if (pack.info.state != PackInfo::State::NotAPack)
                batch.append(pack);
            if (sinceBatch.elapsed() < kBatchMs)
                return;
            sinceBatch.restart();
            ready.swap(batch);
        }
        deliver(ready);
    }

    void finishOne() {
        if (--pending > 0)
            return;
        deliver(batch);
        batch.clear();
        if (cancelled)
            return;
        if (changed || cached != remember.size())
            saveCache(cacheFile, iconPixels, remember);
        remember.clear();
        std::weak_ptr<Job> self = weak_from_this();
        QMetaObject::invokeMethod(QCoreApplication::instance(), [self]() {
            const std::shared_ptr<Job> job = self.lock();
            if (job && !job->cancelled && job->receiver)
                job->done();
        }, Qt::QueuedConnection);
    }

    void walk() {
#ifdef ATW_TESTING
        QThread::msleep(qMax(0, qEnvironmentVariableIntValue("ATW_SLOW_PACKS")));
#endif
        const QHash<QString, PackInfo> cache = loadCache(cacheFile, iconPixels);
        cached = cache.size();
        QSet<QString> seen;
        int rank = 0;
        const PackPlaces::Home at = PackPlaces::home();
        auto consider = [&](const QString& path, const PackPlace& place) {
            const QString key = pathKey(path);
            if (seen.contains(key) || seen.size() >= kMaxCandidates || (QFileInfo(path).isSymLink() && PackPlaces::guarded(path, at)))
                return true;
            FoundPack pack;
            pack.info.path = path;
            pack.place = place.label;
            pack.rank = rank;
            if (!PackReader::stat(pack.info))
                return false;
            seen.insert(key);
            const auto known = cache.constFind(key);
            if (known != cache.constEnd() && known->size == pack.info.size && known->modified == pack.info.modified
                    && known->folder == pack.info.folder) {
                pack.info = *known;
                pack.info.path = path;
                take(pack);
                return true;
            }
            if (!pack.info.folder && onlineOnly(path))
                return true;
            changed = true;
            ++pending;
            pool.start([this, pack]() mutable {
                if (!cancelled) {
                    PackReader::read(pack.info, iconPixels);
                    take(pack);
                }
                finishOne();
            });
            return true;
        };
        for (const PackPlace& place : PackPlaces::all(gameDir)) {
            QStringList groups;
            QDirIterator it(place.folder, QDir::Files | QDir::Dirs | QDir::NoDotAndDotDot | QDir::Hidden);
            while (it.hasNext() && !cancelled) {
                const QString path = it.next();
                const QFileInfo info = it.fileInfo();
                if (info.isDir()) {
                    if (!consider(path, place) && place.nested && !info.fileName().startsWith(QLatin1Char('.')))
                        groups << path;
                } else if (path.endsWith(QLatin1String(".zip"), Qt::CaseInsensitive)) {
                    consider(path, place);
                }
            }
            for (const QString& group : groups) {
                QDirIterator inner(group, QDir::Files | QDir::Dirs | QDir::NoDotAndDotDot);
                while (inner.hasNext() && !cancelled) {
                    const QString path = inner.next();
                    if (inner.fileInfo().isDir() || path.endsWith(QLatin1String(".zip"), Qt::CaseInsensitive))
                        consider(path, place);
                }
            }
            ++rank;
        }
        finishOne();
    }
};

PackScanner::PackScanner() = default;

PackScanner::~PackScanner() {
    stop();
}

void PackScanner::stop() {
    if (!job)
        return;
    job->cancelled = true;
    job->pool.clear();
    job->pool.waitForDone();
    job.reset();
}

void PackScanner::start(const QString& gameDir, const QString& cacheFile, int iconPixels, QObject* receiver,
                        std::function<void(const QVector<FoundPack>&)> found, std::function<void()> done) {
    stop();
    job = std::make_shared<Job>();
    job->gameDir = gameDir;
    job->cacheFile = cacheFile;
    job->iconPixels = iconPixels;
    job->receiver = receiver;
    job->found = std::move(found);
    job->done = std::move(done);
    job->sinceBatch.start();
    // One thread lists folders while the others read; more would only fight over the disk.
    job->pool.setMaxThreadCount(qBound(2, QThread::idealThreadCount() / 2, 4));
    Job* running = job.get();
    job->pool.start([running]() { running->walk(); });
}

void PackCatalog::add(const FoundPack& pack) {
    const auto known = byIdentity.constFind(pack.info.identity);
    if (pack.info.identity.isEmpty() || known == byIdentity.constEnd()) {
        if (!pack.info.identity.isEmpty())
            byIdentity.insert(pack.info.identity, list.size());
        list.append({pack, {}});
        return;
    }
    Entry& entry = list[*known];
    if (pack.rank < entry.pack.rank) {
        entry.otherPaths.prepend(entry.pack.info.path);
        entry.pack = pack;
    } else {
        entry.otherPaths.append(pack.info.path);
    }
}

void PackCatalog::clear() {
    list.clear();
    byIdentity.clear();
}

bool PackCatalog::sameAs(const PackCatalog& other) const {
    return std::equal(list.begin(), list.end(), other.list.begin(), other.list.end(), [](const Entry& a, const Entry& b) {
        return a.pack.info.path == b.pack.info.path && a.pack.info.size == b.pack.info.size
            && a.pack.info.modified == b.pack.info.modified && a.otherPaths == b.otherPaths;
    });
}
