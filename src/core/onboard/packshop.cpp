#include "packshop.h"

#include "buildconfig.h"

#include <QCoreApplication>
#include <QCryptographicHash>
#include <QDateTime>
#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QRegularExpression>
#include <QSaveFile>
#include <QThreadPool>
#include <QTimer>
#include <QUrl>
#include <QUrlQuery>

#include <algorithm>
#include <memory>

#include "core/versions/gameversions.h"

namespace {
constexpr int kMost = 12;                   // packs in a list
constexpr int kFreshSeconds = 24 * 3600;
constexpr int kPatienceMs = 12000;
constexpr qint64 kLargest = 400ll * 1024 * 1024;

// Popular, but they only do something together with mods this client does not have.
const QStringList& needsMods() {
    static const QStringList list{QStringLiteral("50dA9Sha"), QStringLiteral("YAVTU8mK"), QStringLiteral("TAIMVZCL"), QStringLiteral("vPaHlT2U"),
                                  QStringLiteral("LWGq2eg6"), QStringLiteral("CKEXt2kF"),
                                  QStringLiteral("slufHzC2"), QStringLiteral("lctgpCsu"), QStringLiteral("23O9JVMV"), QStringLiteral("VRS2YQn9"), QStringLiteral("aqKnWmBf")};
    return list;
}

QString facets(const QVector<QStringList>& all) {
    QJsonArray outer;
    for (const QStringList& any : all)
        outer.append(QJsonArray::fromStringList(any));
    return QString::fromUtf8(QJsonDocument(outer).toJson(QJsonDocument::Compact));
}

QString searchPath(const QString& version) {
    QVector<QStringList> filter{{QStringLiteral("project_type:resourcepack")}, {QStringLiteral("versions:") + version}};
    if (version == QLatin1String(GameVersions::kClassic)) {
        QStringList picks;
        for (const QString& id : PackShop::classicPicks())
            picks << QStringLiteral("project_id:") + id;
        filter << picks;
    } else {
        // Translations, sounds and packs for changed shaders are no looks to choose from.
        for (const char* not_ : {"locale", "audio", "core-shaders"})
            filter << QStringList{QStringLiteral("categories!=") + QLatin1String(not_)};
    }
    QUrlQuery query;
    query.addQueryItem(QStringLiteral("limit"), QStringLiteral("30"));
    query.addQueryItem(QStringLiteral("index"), QStringLiteral("downloads"));
    query.addQueryItem(QStringLiteral("facets"), QString::fromLatin1(QUrl::toPercentEncoding(facets(filter))));
    return QStringLiteral("/v2/search?") + query.toString(QUrl::FullyEncoded);
}

QString filePath(const QString& project, const QString& version) {
    return QStringLiteral("/v2/project/%1/version?game_versions=%2").arg(project, QString::fromLatin1(QUrl::toPercentEncoding(QStringLiteral("[\"%1\"]").arg(version))));
}

QNetworkRequest request(const QUrl& url) {
    QNetworkRequest result(url);
    result.setRawHeader("User-Agent", QByteArray("ATW-Client/") + BuildConfig::VERSION.toUtf8());
    // Modrinth's file server answers itself; a way elsewhere is not followed.
    result.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::SameOriginRedirectPolicy);
    result.setAttribute(QNetworkRequest::CookieSaveControlAttribute, QNetworkRequest::Manual);
    result.setAttribute(QNetworkRequest::CookieLoadControlAttribute, QNetworkRequest::Manual);
    return result;
}

// Not on the window's thread: a disk that is busy with a download takes its time to say that it is written.
void keep(const QString& path, const QByteArray& bytes) {
    QThreadPool::globalInstance()->start([path, bytes]() {
        QSaveFile file(path);
        if (QDir().mkpath(QFileInfo(path).path()) && file.open(QIODevice::WriteOnly)) {
            file.write(bytes);
            file.commit();
        }
    });
}

// A made-up Modrinth on this computer, for tests.
QString testServer() {
#ifdef ATW_TESTING
    const QString server = qEnvironmentVariable("ATW_PACKS_TEST");
#else
    const QString server;
#endif
    return server.startsWith(QLatin1String("http://127.0.0.1:")) ? server : QString();
}
}

const QStringList& PackShop::classicPicks() {
    static const QStringList list{
        QStringLiteral("pbipt9Sm"),     // looshy
        QStringLiteral("NPzwNDRa"),     // defrosted
        QStringLiteral("w0TnApzs"),     // Faithful 32x
        QStringLiteral("RRxvWKNC"),     // Low On Fire
        QStringLiteral("rox3U8B6"),     // Bare Bones
        QStringLiteral("U3iw4v7n"),     // Simple Bedwars
        QStringLiteral("BpaObV8j"),     // PvP Swords
        QStringLiteral("6SLU7tS5"),     // Default Dark Mode
        QStringLiteral("ZrW0og1b"),     // F8thful
        QStringLiteral("uFGhGxal"),     // PvP Crosshair
        QStringLiteral("zJqtIRfZ"),     // Small Held Items
    };
    return list;
}

bool PackShop::trusted(const QString& url) {
    return url.startsWith(QLatin1String("https://cdn.modrinth.com/")) || (!testServer().isEmpty() && url.startsWith(testServer() + '/'));
}

QVector<PackOffer> PackShop::readSearch(const QByteArray& json) {
    static const QRegularExpression id(QStringLiteral("^[0-9A-Za-z]{4,16}$"));
    QVector<PackOffer> list;
    for (const QJsonValue& value : QJsonDocument::fromJson(json).object()[QStringLiteral("hits")].toArray()) {
        const QJsonObject hit = value.toObject();
        PackOffer offer;
        offer.project = hit[QStringLiteral("project_id")].toString();
        offer.title = hit[QStringLiteral("title")].toString().simplified();
        offer.author = hit[QStringLiteral("author")].toString().simplified();
        offer.icon = hit[QStringLiteral("icon_url")].toString();
        if (!trusted(offer.icon))
            offer.icon.clear();
        if (id.match(offer.project).hasMatch() && !offer.title.isEmpty() && !needsMods().contains(offer.project))
            list << offer;
    }
    return list;
}

bool PackShop::readFile(const QByteArray& json, const QString& version, PackOffer& offer) {
    static const QRegularExpression name(QStringLiteral("^[^\\\\/:*?\"<>|\\x00-\\x1f]+\\.zip$"), QRegularExpression::CaseInsensitiveOption),
        hash(QStringLiteral("^[0-9a-f]{128}$"));
    // The newest comes first; a finished release is better than a newer test version.
    for (const bool release : {true, false})
        for (const QJsonValue& value : QJsonDocument::fromJson(json).array()) {
            const QJsonObject one = value.toObject();
            if ((release && one[QStringLiteral("version_type")].toString() != QLatin1String("release"))
                    || !one[QStringLiteral("game_versions")].toArray().contains(version))
                continue;
            const QJsonArray files = one[QStringLiteral("files")].toArray();
            QJsonObject file = files.first().toObject();
            for (const QJsonValue& each : files)
                if (each.toObject()[QStringLiteral("primary")].toBool())
                    file = each.toObject();
            const QString sum = file[QStringLiteral("hashes")].toObject()[QStringLiteral("sha512")].toString();
            PackOffer checked = offer;
            checked.file = file[QStringLiteral("filename")].toString();
            checked.url = file[QStringLiteral("url")].toString();
            checked.sha512 = sum.toLatin1();
            checked.size = qint64(file[QStringLiteral("size")].toDouble());
            if (name.match(checked.file).hasMatch() && !checked.file.startsWith(QLatin1Char('.')) && trusted(checked.url) && hash.match(sum).hasMatch()
                    && checked.size > 0 && checked.size <= kLargest) {
                offer = checked;
                return true;
            }
        }
    return false;
}

PackShop::PackShop(const QString& cacheFolder, QObject* parent)
    : QObject(parent), cache(cacheFolder), server(testServer().isEmpty() ? QStringLiteral("https://api.modrinth.com") : testServer()) {
    network.setParent(this);        // so that it goes along to another thread
    network.setTransferTimeout(kPatienceMs);
}

void PackShop::ask(const QString& path, std::function<void(const QByteArray&)> done) {
    const QString kept = cache + '/' + QString::fromLatin1(QCryptographicHash::hash(path.toUtf8(), QCryptographicHash::Sha1).toHex()) + QStringLiteral(".json");
    auto read = [kept]() {
        QFile file(kept);
        return file.open(QIODevice::ReadOnly) ? file.readAll() : QByteArray();
    };
    const QFileInfo info(kept);
    if (info.exists() && qAbs(info.lastModified().secsTo(QDateTime::currentDateTime())) < kFreshSeconds) {
        // Later, so that an answer never comes while the question is still being asked.
        QTimer::singleShot(0, this, [read, done]() { done(read()); });
        return;
    }
    QNetworkReply* reply = network.get(request(QUrl(server + path, QUrl::StrictMode)));
    connect(reply, &QNetworkReply::finished, this, [this, reply, read, kept, done]() {
        reply->deleteLater();
        const QByteArray answer = reply->error() == QNetworkReply::NoError ? reply->readAll() : QByteArray();
        if (QJsonDocument::fromJson(answer).isNull())
            return done(read());
        keep(kept, answer);
        done(answer);
    });
}

void PackShop::look(const QString& version) {
    if (looking.contains(version))
        return;
    looking[version] = {};
    ask(searchPath(version), [this, version](const QByteArray& json) {
        Looking& now = looking[version];
        now.list = readSearch(json);
        if (version == QLatin1String(GameVersions::kClassic))
            std::sort(now.list.begin(), now.list.end(), [](const PackOffer& a, const PackOffer& b) { return classicPicks().indexOf(a.project) < classicPicks().indexOf(b.project); });
        now.list = now.list.mid(0, kMost);
        now.open = int(now.list.size()) + 1;
        if (now.list.isEmpty())
            return answer(version);
        const QVector<PackOffer> all = now.list;
        // The list has small WebP pictures, which this program cannot read; the ones as they were made are mostly PNG.
        QStringList ids;
        for (const PackOffer& one : all)
            ids << '"' + one.project + '"';
        ask(QStringLiteral("/v2/projects?ids=") + QString::fromLatin1(QUrl::toPercentEncoding('[' + ids.join(',') + ']')), [this, version](const QByteArray& json) {
            Looking& now = looking[version];
            for (const QJsonValue& value : QJsonDocument::fromJson(json).array()) {
                const QString icon = value.toObject()[QStringLiteral("raw_icon_url")].toString();
                for (PackOffer& offer : now.list)
                    if (offer.project == value.toObject()[QStringLiteral("id")].toString() && trusted(icon))
                        offer.icon = icon;
            }
            if (--now.open == 0)
                answer(version);
        });
        for (const PackOffer& one : all)
            ask(filePath(one.project, version), [this, version, project = one.project](const QByteArray& files) {
                Looking& now = looking[version];
                for (PackOffer& offer : now.list)
                    if (offer.project == project)
                        readFile(files, version, offer);
                if (--now.open == 0)
                    answer(version);
            });
    });
}

void PackShop::answer(const QString& version) {
    QVector<PackOffer> list = looking.take(version).list;
    list.erase(std::remove_if(list.begin(), list.end(), [](const PackOffer& offer) { return offer.sha512.isEmpty(); }), list.end());
    emit offers(version, list);
}

void PackShop::askPicture(const PackOffer& offer) {
    if (offer.icon.isEmpty() || pictures.contains(offer.project))
        return;
    pictures.insert(offer.project);
    const QString kept = cache + '/' + offer.project + QStringLiteral(".img"), project = offer.project;
    QFile file(kept);
    if (file.open(QIODevice::ReadOnly)) {
        const QByteArray image = file.readAll();
        QTimer::singleShot(0, this, [this, project, image]() {
            pictures.remove(project);
            emit pictureCame(project, image);
        });
        return;
    }
    QNetworkReply* reply = network.get(request(QUrl(offer.icon)));
    connect(reply, &QNetworkReply::finished, this, [this, reply, project, kept]() {
        reply->deleteLater();
        pictures.remove(project);
        const QByteArray image = reply->error() == QNetworkReply::NoError ? reply->readAll() : QByteArray();
        if (image.isEmpty() || image.size() > 4 * 1024 * 1024)
            return void(emit pictureCame(project, {}));
        keep(kept, image);
        emit pictureCame(project, image);
    });
}

void PackShop::fetch(const QString& version, const PackOffer& offer, const QString& folder) {
    const QString key = version + '/' + offer.project;
    if (loading.contains(key))
        return;
    if (!trusted(offer.url) || !QDir().mkpath(folder))
        return emit fetched(version, offer.project, QString());
    loading.insert(key);
    struct Arriving {
        // A half one goes, also when the launcher closes.
        ~Arriving() {
            if (file.fileName().endsWith(QLatin1String(".part")))
                file.remove();
        }
        QFile file;
        QCryptographicHash sum{QCryptographicHash::Sha512};
        qint64 bytes = 0;
    };
    // Built under a name the game ignores, then renamed.
    auto now = std::make_shared<Arriving>();
    now->file.setFileName(QStringLiteral("%1/.atw-%2-%3.part").arg(folder, offer.project).arg(QCoreApplication::applicationPid()));
    QNetworkReply* reply = network.get(request(QUrl(offer.url)));
    const bool open = now->file.open(QIODevice::WriteOnly | QIODevice::Truncate);
    auto take = [reply, now, offer]() {
        const QByteArray part = reply->readAll();
        now->bytes += part.size();
        now->sum.addData(part);
        if (now->file.write(part) != part.size() || now->bytes > offer.size)
            reply->abort();
    };
    connect(reply, &QNetworkReply::readyRead, this, take);
    connect(reply, &QNetworkReply::finished, this, [this, reply, now, take, open, version, offer, folder, key]() {
        if (reply->error() == QNetworkReply::NoError)
            take();
        reply->deleteLater();
        now->file.close();
        QString name;
        if (open && reply->error() == QNetworkReply::NoError && now->bytes == offer.size && now->sum.result().toHex() == offer.sha512) {
            // The name may be taken: by the same pack, or by another one, which stays.
            for (int number = 1; number < 100 && name.isEmpty(); ++number) {
                const QString wanted = number == 1 ? offer.file : QStringLiteral("%1 (%2).zip").arg(offer.file.chopped(4)).arg(number);
                QFile there(folder + '/' + wanted);
                QCryptographicHash sum(QCryptographicHash::Sha512);
                if (!there.exists() ? now->file.rename(there.fileName())
                                    : there.size() == offer.size && there.open(QIODevice::ReadOnly) && sum.addData(&there) && sum.result().toHex() == offer.sha512)
                    name = wanted;
            }
        }
        loading.remove(key);
        emit fetched(version, offer.project, name);
    });
}
