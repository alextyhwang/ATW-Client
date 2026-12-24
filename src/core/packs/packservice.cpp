#include "packservice.h"

#include <QBuffer>
#include <QCryptographicHash>
#include <QDir>
#include <QFile>
#include <QJsonArray>
#include <QJsonObject>
#include <QSet>
#include <QThreadPool>

#include <memory>

#include "core/versions/gameversions.h"
#include "packbook.h"
#include "packpicture.h"
#include "packversion.h"
#include "util/fs.h"
#include "util/lineservice.h"

namespace {
QStringList strings(const QJsonValue& value) {
    QStringList result;
    for (const QJsonValue& each : value.toArray())
        result << each.toString();
    return result;
}

class Service : public QObject {
public:
    void obey(const QJsonObject& order) {
        const QString what = order["do"].toString(), name = order["name"].toString();
        if (what == QLatin1String("open")) {
            open(order);
        } else if (what == QLatin1String("find")) {
            search = order["text"].toString();
            tell();
        } else if (what == QLatin1String("use")) {
            use(order["key"].toString());
        } else if (what == QLatin1String("remove")) {
            PackBook::remove(book.choice, name);
            tell();
        } else if (what == QLatin1String("look")) {
            wanted = order;
            if (!looking)
                look();
        } else if (what == QLatin1String("move")) {
            PackBook::move(book.choice, name, order["up"].toInt());
            tell();
        }
    }

private:
    void open(const QJsonObject& order) {
        // Only games newer than 1.8.9 say which they are.
        version = order["version"].toString(QString::fromLatin1(GameVersions::kClassic));
        PackVersion::setCurrent(version);
        const QString dir = QDir::cleanPath(QDir::fromNativeSeparators(order["game"].toString()));
        if (dir != book.gameDir) {
            book.catalog.clear();
            book.scanned = false;
            book.gameDir = dir;
        }
        book.choice.packs = strings(order["packs"]);
        book.choice.incompatible = strings(order["incompatible"]);
        problem.clear();
        next.clear();
        tell();
        scanner.start(dir, FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/cache/packs.bin")), PackBook::kIconPixels, this,
                      [this](const QVector<FoundPack>& packs) {
                          PackCatalog& target = book.scanned ? next : book.catalog;
                          for (const FoundPack& pack : packs)
                              target.add(pack);
                          if (!book.scanned)
                              tell();
                      },
                      [this]() {
                          if (book.scanned)
                              book.catalog = next;
                          next.clear();
                          book.scanned = true;
                          tell();
                      });
    }

    void use(const QString& key) {
        if (adding)
            return;
        problem.clear();
        for (const PackRow& row : book.rows(QString())) {
            if (row.kind != PackRow::Kind::Pack || row.active || !row.usable || row.key() != key)
                continue;
            const bool compatible = PackBook::compatible(row.pack.info);
            if (!row.installedName.isEmpty()) {
                PackBook::use(book.choice, row.installedName, compatible);
                break;
            }
            adding = true;
            QThreadPool::globalInstance()->start([this, info = row.pack.info, dir = book.gameDir, compatible]() {
                QString error;
                const QString name = PackSelection::install(info, dir, &error);
                QMetaObject::invokeMethod(this, [this, info, dir, name, error, compatible]() {
                    adding = false;
                    problem = error;
                    if (!name.isEmpty() && dir == book.gameDir) {
                        book.addInstalled(info, name);
                        PackBook::use(book.choice, name, compatible);
                    }
                    tell();
                }, Qt::QueuedConnection);
            });
            break;
        }
        tell();
    }

    // One picture at a time, in another thread. What the pointer passed in the meantime is left out.
    void look() {
        const QJsonObject order = wanted;
        wanted = {};
        const QString key = order["key"].toString();
        QStringList files;
        bool old = false;
        for (const PackRow& row : book.rows(QString())) {
            if (row.kind != PackRow::Kind::Pack || row.pack.info.path.isEmpty() || (key.isEmpty() ? !row.active : row.key() != key))
                continue;
            files << row.pack.info.path;        // the list has the strongest on top
            if (key.isEmpty())
                continue;
            old = row.pack.info.format > 0 && row.pack.info.format < 4;
            break;
        }
        const QSize size(qBound(1, order["width"].toInt(), 2048), qBound(1, order["height"].toInt(), 2048));
        looking = true;
        QThreadPool::globalInstance()->start([this, files, size, id = order["id"].toString(), games = PackPicture::games(version, old)]() {
            QByteArray jpg;
            const QImage image = PackPicture::make(files, games);
            if (!image.isNull()) {
                QBuffer buffer(&jpg);
                image.scaled(size, Qt::IgnoreAspectRatio, Qt::SmoothTransformation).convertToFormat(QImage::Format_RGB32).save(&buffer, "JPG", 92);
            }
            QMetaObject::invokeMethod(this, [this, id, jpg]() {
                looking = false;
                if (!jpg.isEmpty())
                    send({{"is", "look"}, {"id", id}, {"jpg", QString::fromLatin1(jpg.toBase64())}});
                if (!wanted.isEmpty())
                    look();
            }, Qt::QueuedConnection);
        });
    }

    // ---- Answers ----

    void tell() {
        QJsonArray rows;
        for (const PackRow& row : book.rows(search))
            rows << json(row);
        send({{"is", "rows"}, {"rows", rows}, {"busy", adding}, {"hint", book.searchHint()},
              {"packs", QJsonArray::fromStringList(book.choice.packs)},
              {"incompatible", QJsonArray::fromStringList(book.choice.incompatible)},
              {"status", adding ? QStringLiteral("Adding the pack...")
                         : !problem.isEmpty() ? problem
                         : !book.scanned ? QStringLiteral("Looking for packs...")
                                         : QStringLiteral("Used packs are linked here, never moved.")}});
    }

    QJsonObject json(const PackRow& row) {
        if (row.kind != PackRow::Kind::Pack)
            return {{"kind", row.kind == PackRow::Kind::Header ? "header" : "hint"}, {"text", row.text}};
        QJsonArray name;
        for (const PackSpan& span : PackText::spans(row.text))
            name << QJsonObject{{"text", span.text}, {"color", span.color}, {"bold", span.bold}};
        QJsonObject result{{"kind", "pack"}, {"name", name}, {"version", row.version}, {"note", row.note},
                           {"description", row.description.left(200)}, {"warning", row.warning}, {"warn", row.warn},
                           {"usable", row.usable}, {"active", row.active}, {"first", row.first}, {"last", row.last},
                           {"key", row.key()}, {"installed", row.installedName}};
        const QByteArray& icon = row.pack.info.icon;
        if (!icon.isEmpty()) {
            const QString id = QString::fromLatin1(QCryptographicHash::hash(icon, QCryptographicHash::Md5).toHex());
            if (!sent.contains(id)) {
                sent.insert(id);
                send({{"is", "icon"}, {"icon", id}, {"png", QString::fromLatin1(icon.toBase64())}});
            }
            result["icon"] = id;
        }
        return result;
    }

    static void send(const QJsonObject& message) { LineService::send(message); }

    PackBook book;
    PackCatalog next;           // a repeated scan, shown once it is complete
    PackScanner scanner;
    QSet<QString> sent;
    QString search, problem, version;
    QJsonObject wanted;         // the next picture
    bool adding = false, looking = false;
};
}

int PackService::run(int argc, char* argv[]) {
    // A pack being added is finished before the end; half of one never gets its real name.
    return LineService::run(argc, argv, []() {
        const auto service = std::make_shared<Service>();
        return [service](const QJsonObject& order) { service->obey(order); };
    });
}
