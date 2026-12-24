// A made-up Modrinth on this computer, on a thread of its own: eight packs for each version, named after it, each answer as late as wanted.
#pragma once

#include <QBuffer>
#include <QCryptographicHash>
#include <QHash>
#include <QImage>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QMutex>
#include <QPointer>
#include <QRegularExpression>
#include <QSemaphore>
#include <QTcpServer>
#include <QTcpSocket>
#include <QThread>
#include <QTimer>
#include <QUrl>
#include <QUrlQuery>

class MadeUpShop : public QThread {
public:
    MadeUpShop() {
        start();
        ready.acquire();
    }
    ~MadeUpShop() override {
        quit();
        wait();
    }

    QString address;
    // The search for this version answers after so many milliseconds; -1 never.
    void delay(const QString& version, int ms) { QMutexLocker lock(&mutex); late[version] = ms; }
    void forget() { QMutexLocker lock(&mutex); late.clear(); searched.clear(); }
    // The versions whose list was asked for, in order.
    QStringList asked() { QMutexLocker lock(&mutex); return searched; }

    static QString title(const QString& version, int number) { return QStringLiteral("Look %1 of %2").arg(number).arg(version); }

protected:
    void run() override {
        QTcpServer server;
        server.listen(QHostAddress::LocalHost);
        address = QStringLiteral("http://127.0.0.1:%1").arg(server.serverPort());
        QObject::connect(&server, &QTcpServer::newConnection, &server, [&]() {
            QTcpSocket* socket = server.nextPendingConnection();
            QObject::connect(socket, &QTcpSocket::disconnected, socket, &QObject::deleteLater);
            QObject::connect(socket, &QTcpSocket::readyRead, socket, [this, socket]() {
                const QByteArray request = socket->property("request").toByteArray() + socket->readAll();
                socket->setProperty("request", request);
                if (!request.contains("\r\n\r\n") || socket->property("answered").toBool())
                    return;
                socket->setProperty("answered", true);
                int wait = 0;
                const QByteArray body = answer(QUrl(QString::fromLatin1(request.split(' ').value(1))), wait);
                if (wait < 0)
                    return;
                QTimer::singleShot(wait, socket, [socket, body]() {
                    socket->write("HTTP/1.1 200 OK\r\nConnection: close\r\nContent-Length: " + QByteArray::number(body.size()) + "\r\n\r\n" + body);
                    socket->disconnectFromHost();
                });
            });
        });
        ready.release();
        exec();
    }

private:
    static QString project(const QString& version, int number) { return QStringLiteral("p%1x%2").arg(QString(version).replace('.', 'd')).arg(number); }

    QByteArray answer(const QUrl& url, int& wait) {
        const QString path = url.path(), query = QUrl::fromPercentEncoding(url.query(QUrl::FullyEncoded).toLatin1());
        if (path == QLatin1String("/v2/search")) {
            const QString version = QRegularExpression(QStringLiteral("versions:([0-9.]+)")).match(query).captured(1);
            {
                QMutexLocker lock(&mutex);
                searched << version;
                wait = late.value(version);
            }
            QJsonArray hits;
            for (int i = 1; i <= 8; ++i)
                hits.append(QJsonObject{{"project_id", project(version, i)}, {"title", title(version, i)}, {"author", "somebody"}, {"icon_url", address + "/" + project(version, i) + ".png"}});
            return QJsonDocument(QJsonObject{{"hits", hits}}).toJson();
        }
        if (path.endsWith(QLatin1String("/version"))) {
            const QString id = path.section('/', 3, 3), version = QRegularExpression(QStringLiteral("([0-9][0-9.]+)")).match(query).captured(1);
            const QByteArray bytes = pack(id);
            const QJsonObject file{{"primary", true}, {"filename", id + ".zip"}, {"url", address + "/" + id + ".zip"}, {"size", bytes.size()},
                                   {"hashes", QJsonObject{{"sha512", QString::fromLatin1(QCryptographicHash::hash(bytes, QCryptographicHash::Sha512).toHex())}}}};
            return QJsonDocument(QJsonArray{QJsonObject{{"version_type", "release"}, {"game_versions", QJsonArray{version}}, {"files", QJsonArray{file}}}}).toJson();
        }
        if (path.endsWith(QLatin1String(".png"))) {
            QImage image(128, 128, QImage::Format_RGB32);
            const uint seed = qHash(path);
            for (int y = 0; y < 128; ++y)
                for (int x = 0; x < 128; ++x)
                    image.setPixel(x, y, QColor::fromHsv(int(seed % 360), 120, 90 + int((x / 16 * 7 + y / 16 * 5 + seed) % 5) * 25).rgb());
            QBuffer buffer;
            buffer.open(QIODevice::WriteOnly);
            image.save(&buffer, "PNG");
            return buffer.data();
        }
        if (path.endsWith(QLatin1String(".zip")))
            return pack(path.mid(1).chopped(4));
        return "[]";
    }

    static QByteArray pack(const QString& id) { return QByteArray(20000, 'x') + id.toLatin1(); }

    QSemaphore ready;
    QMutex mutex;
    QHash<QString, int> late;
    QStringList searched;
};
