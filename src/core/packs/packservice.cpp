#include "packservice.h"

#include <QCoreApplication>
#include <QCryptographicHash>
#include <QElapsedTimer>
#include <QDir>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QProcess>
#include <QSet>
#include <QThreadPool>

#include <memory>

#include "core/versions/gameversions.h"
#include "packbook.h"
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
        } else if (what == QLatin1String("add")) {
            choose();
        } else if (what == QLatin1String("remove")) {
            PackBook::remove(book.choice, name);
            tell();
        } else if (what == QLatin1String("move")) {
            PackBook::move(book.choice, name, order["up"].toInt());
            tell();
        } else if (what == QLatin1String("look")) {
            look(order["path"].toString());
        }
    }

private:
    void open(const QJsonObject& order) {
        // Only games newer than 1.8.9 say which they are.
        PackVersion::setCurrent(order["version"].toString(QString::fromLatin1(GameVersions::kClassic)));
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
        since.start();
        scanner.start(dir, FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/cache/packs.bin")), PackBook::kIconPixels, this,
                      [this](const QVector<FoundPack>& packs) {
                          PackCatalog& target = book.scanned ? next : book.catalog;
                          for (const FoundPack& pack : packs)
                              target.add(pack);
                          if (!book.scanned && since.elapsed() >= PackBook::kTogetherMs)
                              tell();
                          lookAgain();
                      },
                      [this]() {
                          if (book.scanned)
                              book.catalog = next;
                          next.clear();
                          book.scanned = true;
                          tell();
                          lookAgain();
                      });
    }

    void use(const QString& key) {
        if (adding)
            return;
        problem.clear();
        for (const PackRow& row : book.rows(QString())) {
            if (row.kind != PackRow::Kind::Pack || row.active || !row.usable || row.key() != key)
                continue;
            if (!row.installedName.isEmpty()) {
                book.use(row.pack.info, row.installedName, book.choice);
                break;
            }
            adding = true;
            QThreadPool::globalInstance()->start([this, info = row.pack.info, dir = book.gameDir]() {
                QString error;
                const QString name = PackSelection::install(info, dir, &error);
                QMetaObject::invokeMethod(this, [this, info, dir, name, error]() {
                    adding = false;
                    problem = error;
                    if (!name.isEmpty() && dir == book.gameDir) {
                        book.addInstalled(info, name);
                        book.use(info, name, book.choice);
                    }
                    tell();
                }, Qt::QueuedConnection);
            });
            break;
        }
        tell();
    }

    // This program has no window, so another one asks. It adds the files too: on the Mac what is chosen there may be read only by who asked.
    void choose() {
        if (chooser || book.gameDir.isEmpty())
            return;
        chooser = new QProcess(this);
        chooser->setStandardErrorFile(QProcess::nullDevice());
        const auto over = [this, dir = book.gameDir]() {
            if (!chooser)
                return;
            problem.clear();
            while (chooser->canReadLine()) {
                const QJsonObject said = QJsonDocument::fromJson(chooser->readLine()).object();
                const QString name = said["name"].toString();
                PackInfo pack;
                pack.path = PackPlaces::gameFolder(dir) + QLatin1Char('/') + name;
                if (name.isEmpty()) {
                    problem = said["error"].toString();
                } else if (dir == book.gameDir && PackReader::stat(pack)) {
                    PackReader::read(pack, PackBook::kIconPixels);
                    book.addInstalled(pack, name);
                    if (pack.listed)
                        book.use(pack, name, book.choice);
                }
            }
            chooser->deleteLater();
            chooser = nullptr;
            tell();
        };
        connect(chooser, &QProcess::finished, this, over);
        connect(chooser, &QProcess::errorOccurred, this, [over](QProcess::ProcessError error) {
            if (error == QProcess::FailedToStart)
                over();
        });
        chooser->start(QCoreApplication::applicationFilePath(), {QStringLiteral("--choose-packs"), book.gameDir});
    }

    void lookAgain() {
        if (!waiting.isEmpty())
            look(QString(waiting));
    }

    void look(const QString& path) {
        for (const PackRow& row : book.rows(QString())) {
            if (row.kind != PackRow::Kind::Pack || row.pack.info.path != path)
                continue;
            // The scan has not come to it yet. It is asked again once it has.
            waiting = row.pack.info.identity.isEmpty() && !book.scanned ? path : QString();
            if (!waiting.isEmpty())
                return;
            QThreadPool::globalInstance()->start([info = row.pack.info, classic = PackVersion::classic()]() {
                const PackLook look = PackReader::look(info, classic);
                const auto list = [](const QVector<QByteArray>& pictures) {
                    QJsonArray result;
                    for (const QByteArray& png : pictures)
                        result << QString::fromLatin1(png.toBase64());
                    return result;
                };
                const QJsonObject answer{{"is", "look"}, {"path", info.path}, {"png", QString::fromLatin1(look.icon.toBase64())}, {"items", list(look.items)}, {"blocks", list(look.blocks)},
                                         {"wide", QString::fromLatin1(look.wide.toBase64())}};
                // Answers are written on one thread, or two of them could mix.
                const auto later = [](const QJsonObject& message) { QMetaObject::invokeMethod(QCoreApplication::instance(), [message]() { send(message); }, Qt::QueuedConnection); };
                later(answer);
                if (const qint64 bytes = PackReader::size(info))
                    later({{"is", "size"}, {"path", info.path}, {"text", size(bytes)}});
            });
            return;
        }
    }

    static QString size(qint64 bytes) {
        const double mega = bytes / 1048576.0;
        return mega < 1 ? QStringLiteral("%1 KB").arg(qMax<qint64>(1, bytes / 1024)) : QStringLiteral("%1 MB").arg(mega, 0, 'f', mega < 10 ? 1 : 0);
    }

    // ---- Answers ----

    void tell() {
        QJsonArray rows;
        for (const PackRow& row : book.rows(search))
            rows << json(row);
        send({{"is", "rows"}, {"rows", rows}, {"busy", adding}, {"looking", !book.scanned}, {"hint", book.searchHint()},
              {"packs", QJsonArray::fromStringList(book.choice.packs)},
              {"incompatible", QJsonArray::fromStringList(book.choice.incompatible)},
              {"status", adding ? QStringLiteral("Adding the pack...")
                         : !problem.isEmpty() ? problem
                         : !book.scanned ? QStringLiteral("Looking for packs...") : QString()}});
    }

    QJsonObject json(const PackRow& row) {
        if (row.kind != PackRow::Kind::Pack)
            return {{"kind", row.kind == PackRow::Kind::Header ? "header" : "hint"}, {"text", row.text}};
        QJsonArray name;
        for (const PackSpan& span : PackText::spans(row.text))
            name << QJsonObject{{"text", span.text}, {"color", span.color}};
        QJsonObject result{{"kind", "pack"}, {"name", name}, {"version", row.version}, {"what", row.what}, {"note", row.note},
                           {"description", row.description.left(200)}, {"warn", row.warn},
                           {"usable", row.usable}, {"active", row.active}, {"first", row.first}, {"last", row.last},
                           {"key", row.key()}, {"installed", row.installedName}, {"path", row.pack.info.path}, {"warning", row.warning},
                           // Stays the same when the pack is put into the game's folder.
                           {"id", row.pack.info.identity.isEmpty() ? row.pack.info.path : QString::fromLatin1(row.pack.info.identity.toHex())}};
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
    QString search, problem;
    QString waiting;            // the pack to look at as soon as the scan finds it
    bool adding = false;
    QProcess* chooser = nullptr;    // the file window is open
    QElapsedTimer since;        // the packs are looked for
};
}

int PackService::run(int argc, char* argv[]) {
    // A pack being added is finished before the end; half of one never gets its real name.
    return LineService::run(argc, argv, []() {
        const auto service = std::make_shared<Service>();
        return [service](const QJsonObject& order) { service->obey(order); };
    });
}
