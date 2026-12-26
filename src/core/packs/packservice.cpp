#include "packservice.h"

#include <QCoreApplication>
#include <QCryptographicHash>
#include <QDir>
#include <QFile>
#include <QHash>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QSet>
#include <QThreadPool>

#include <cstdio>
#include <thread>

#ifdef Q_OS_WIN
#include <fcntl.h>
#include <io.h>
#endif

#include "packbook.h"
#include "util/fs.h"

namespace {
QStringList strings(const QJsonValue& value) {
    QStringList result;
    for (const QJsonValue& each : value.toArray())
        result << each.toString();
    return result;
}

class Service : public QObject {
public:
    void obey(const QByteArray& line) {
        const QJsonObject order = QJsonDocument::fromJson(line).object();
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
        } else if (what == QLatin1String("move")) {
            PackBook::move(book.choice, name, order["up"].toInt());
            tell();
        }
    }

private:
    void open(const QJsonObject& order) {
        const QString dir = QDir::cleanPath(QDir::fromNativeSeparators(order["game"].toString()));
        if (dir != book.gameDir) {
            book.catalog.clear();
            book.invalidateRows();
            iconIds.clear();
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
                          if (!packs.isEmpty())
                              book.invalidateRows();
                          if (!book.scanned)
                              tell();
                      },
                      [this]() {
                          if (book.scanned) {
                              book.catalog = next;
                              iconIds.clear();
                          }
                          next.clear();
                          book.invalidateRows();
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
                           {"description", row.description.left(200)}, {"tip", row.tip.left(600)}, {"warn", row.warn},
                           {"usable", row.usable}, {"active", row.active}, {"first", row.first}, {"last", row.last},
                           {"key", row.key()}, {"installed", row.installedName}};
        const QByteArray& icon = row.pack.info.icon;
        if (!icon.isEmpty()) {
            QString id = iconIds.value(icon);
            if (id.isEmpty()) {
                id = QString::fromLatin1(QCryptographicHash::hash(icon, QCryptographicHash::Md5).toHex());
                iconIds.insert(icon, id);
            }
            if (!sent.contains(id)) {
                sent.insert(id);
                send({{"is", "icon"}, {"icon", id}, {"png", QString::fromLatin1(icon.toBase64())}});
            }
            result["icon"] = id;
        }
        return result;
    }

    static void send(const QJsonObject& message) {
        const QByteArray line = QJsonDocument(message).toJson(QJsonDocument::Compact) + '\n';
        fwrite(line.constData(), 1, size_t(line.size()), stdout);
        fflush(stdout);
    }

    PackBook book;
    PackCatalog next;           // a repeated scan, shown once it is complete
    PackScanner scanner;
    QSet<QString> sent;
    QHash<QByteArray, QString> iconIds;
    QString search, problem;
    bool adding = false;
};
}

int PackService::run(int argc, char* argv[]) {
    QCoreApplication app(argc, argv);
#ifdef Q_OS_WIN
    _setmode(_fileno(stdin), _O_BINARY);
    _setmode(_fileno(stdout), _O_BINARY);
#endif
    Service service;
    std::thread([&service]() {
        QFile in;
        if (in.open(stdin, QIODevice::ReadOnly)) {
            for (QByteArray line = in.readLine(); !line.isEmpty(); line = in.readLine())
                QMetaObject::invokeMethod(&service, [&service, line]() { service.obey(line); }, Qt::QueuedConnection);
        }
        QMetaObject::invokeMethod(qApp, &QCoreApplication::quit, Qt::QueuedConnection);
    }).detach();
    const int code = QCoreApplication::exec();
    // A pack being added is finished first; half of one never gets its real name.
    QThreadPool::globalInstance()->waitForDone();
    return code;
}
