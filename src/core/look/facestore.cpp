#include "facestore.h"

#include <QDir>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QRegularExpression>
#include <QUrl>

#include "core/look/lookclient.h"
#include "util/fs.h"

namespace {
constexpr int kTimeoutMs = 10000;
constexpr qint64 kMost = 256 * 1024;

QString cachePath(const QString& uuid) {
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/cache/faces"), uuid + QStringLiteral(".png"));
}

// The front of the head with the hat layer over it.
QImage cut(const QImage& skin) {
    if (skin.width() != 64 || skin.height() < 32)
        return {};
    QImage face(8, 8, QImage::Format_RGB32);
    for (int y = 0; y < 8; ++y) {
        for (int x = 0; x < 8; ++x) {
            const QRgb under = skin.pixel(8 + x, 8 + y), over = skin.pixel(40 + x, 8 + y);
            const int a = qAlpha(over);
            auto mix = [a](int top, int below) { return (top * a + below * (255 - a)) / 255; };
            face.setPixel(x, y, qRgb(mix(qRed(over), qRed(under)), mix(qGreen(over), qGreen(under)), mix(qBlue(over), qBlue(under))));
        }
    }
    return face;
}
}

FaceStore::FaceStore(QObject* parent) : QObject(parent) {}

QImage FaceStore::face(const QString& uuid) {
    static const QRegularExpression id(QStringLiteral("^[0-9a-f]{32}$"));
    if (!id.match(uuid).hasMatch())
        return {};
    if (!asked.contains(uuid)) {
        asked.insert(uuid);
        const QImage kept(cachePath(uuid));
        if (kept.size() == QSize(8, 8))
            faces.insert(uuid, kept);
        ask(uuid);
    }
    return faces.value(uuid);
}

void FaceStore::learn(const QString& uuid, const QImage& skin) {
    const QImage face = cut(skin);
    if (face.isNull() || faces.value(uuid) == face)
        return;
    faces.insert(uuid, face);
    asked.insert(uuid);
    QDir().mkpath(QFileInfo(cachePath(uuid)).path());
    face.save(cachePath(uuid), "PNG");
    emit changed();
}

QNetworkReply* FaceStore::get(const QString& address) {
    if (!network)
        network = new QNetworkAccessManager(this);
    QNetworkRequest request{QUrl(address)};
    request.setTransferTimeout(kTimeoutMs);
    request.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::ManualRedirectPolicy);
    QNetworkReply* reply = network->get(request);
    connect(reply, &QNetworkReply::finished, reply, &QObject::deleteLater);
    connect(reply, &QNetworkReply::downloadProgress, reply, [reply](qint64 received, qint64) {
        if (received > kMost)
            reply->abort();
    });
    return reply;
}

void FaceStore::ask(const QString& uuid) {
    QString server = QStringLiteral("https://sessionserver.mojang.com");
#ifdef ATW_TESTING
    if (qEnvironmentVariable("ATW_FACES_TEST").startsWith(QLatin1String("http://127.0.0.1:")))
        server = qEnvironmentVariable("ATW_FACES_TEST");
    else
#endif
    if (LookClient::isTest())
        return;
    coming.insert(uuid);
    QNetworkReply* reply = get(server + QStringLiteral("/session/minecraft/profile/") + uuid);
    connect(reply, &QNetworkReply::finished, this, [this, reply, uuid]() {
        if (reply->error() != QNetworkReply::NoError)
            return ended(uuid);
        QString skin;
        const QJsonArray properties = QJsonDocument::fromJson(reply->readAll()).object()["properties"].toArray();
        for (const QJsonValue& property : properties) {
            if (property["name"].toString() != QLatin1String("textures"))
                continue;
            const QJsonObject textures = QJsonDocument::fromJson(QByteArray::fromBase64(property["value"].toString().toLatin1())).object();
            skin = textures["textures"].toObject()["SKIN"].toObject()["url"].toString();
        }
        fetchSkin(uuid, skin);
    });
}

void FaceStore::fetchSkin(const QString& uuid, const QString& address) {
    const QUrl url(address);
    if (url.host() != QLatin1String("textures.minecraft.net"))
        return ended(uuid);
    QNetworkReply* reply = get(QStringLiteral("https://textures.minecraft.net") + url.path());
    connect(reply, &QNetworkReply::finished, this, [this, reply, uuid]() {
        if (reply->error() == QNetworkReply::NoError)
            learn(uuid, QImage::fromData(reply->readAll(), "PNG").convertToFormat(QImage::Format_ARGB32));
        ended(uuid);
    });
}

void FaceStore::ended(const QString& uuid) {
    if (coming.remove(uuid))
        emit changed();
}
