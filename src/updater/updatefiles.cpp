#include "updatefiles.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QRegularExpression>
#include <QUrl>

#include <algorithm>

namespace {
const char* const kTheirs[] = {"config", "logs", "data/agents-custom", "data/games", "data/looks", "data/lunar", "data/packs", "data/home/.lunarclient/settings", "data/home/.lunarclient/profiles",
                               "data/home/.lunarclient/licenses", "data/home/.weave", "data/home/AppData/Roaming/.minecraft/lunarclient"};
const char* const kOurs[] = {"data/home/.weave/mods", "data/home/.weave/.cache", "data/home/AppData/Roaming/.minecraft/lunarclient/assets"};

template<size_t N> bool under(const QString& name, const char* const (&folders)[N]) {
    // Windows and the Mac take CONFIG for config.
    return std::any_of(std::begin(folders), std::end(folders), [&name](const char* each) {
        const QLatin1String folder(each);
        return name.startsWith(folder, Qt::CaseInsensitive) && (name.size() == folder.size() || name[folder.size()] == QLatin1Char('/'));
    });
}

bool hash(const QByteArray& text) {
    return text.size() == 64 && std::all_of(text.begin(), text.end(), [](char c) { return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f'); });
}

QStringList strings(const QJsonValue& value) {
    QStringList all;
    for (const QJsonValue& each : value.toArray())
        all << each.toString();
    return all;
}
}

bool Update::allowed(const QString& name) {
    static const QRegularExpression odd(QStringLiteral("[\\x00-\\x1f\\\\:]"));
    if (name.isEmpty() || name.startsWith(QLatin1Char('/')) || name.contains(odd))
        return false;
    for (const QString& part : name.split(QLatin1Char('/')))
        if (part.isEmpty() || part == QLatin1String(".") || part == QLatin1String("..") || part.endsWith(QLatin1Char(' ')) || part.endsWith(QLatin1Char('.')))
            return false;
    return !name.startsWith(QLatin1String("update-files"), Qt::CaseInsensitive) && (!under(name, kTheirs) || under(name, kOurs));
}

Update::Package Update::Package::read(const QString& root) {
    QFile file(root + QStringLiteral("/versions/update.json"));
    if (!file.open(QIODevice::ReadOnly))
        return {};
    const QJsonObject note = QJsonDocument::fromJson(file.readAll()).object();
    Package package{note[QStringLiteral("address")].toString(), note[QStringLiteral("system")].toString(), note[QStringLiteral("version")].toString(),
                    qint64(note[QStringLiteral("build")].toDouble()), strings(note[QStringLiteral("files")]), note[QStringLiteral("nightly")].toBool()};
    // Programs come from there, so nobody on the way may change them. This computer itself is for tests.
    const QUrl address(package.address);
    const bool safe = address.scheme() == QLatin1String("https") || (address.scheme() == QLatin1String("http") && address.host() == QLatin1String("127.0.0.1"));
    if (note[QStringLiteral("format")].toInt() != 1 || !safe || !package.address.endsWith(QLatin1Char('/')) || package.system.isEmpty())
        return {};
    return package;
}

Update::Latest Update::Latest::read(const QByteArray& json, const QString& system) {
    const QJsonObject all = QJsonDocument::fromJson(json).object(), one = all[QStringLiteral("systems")].toObject()[system].toObject();
    const QJsonArray list = one[QStringLiteral("list")].toArray();
    Latest latest{one[QStringLiteral("version")].toString(), qint64(one[QStringLiteral("build")].toDouble()), strings(one[QStringLiteral("news")]).mid(0, 3),
                  list.at(0).toString().toLatin1(), qint64(list.at(1).toDouble())};
    latest.big = qint64(one[QStringLiteral("big")].toDouble(double(latest.build)));
    static const QRegularExpression count(QStringLiteral("^v\\d{1,5}$"));
    latest.inner = one[QStringLiteral("inner")].toString();
    if (!count.match(latest.inner).hasMatch())
        latest.inner.clear();
    static const QRegularExpression number(QStringLiteral("^\\d{1,3}(\\.\\d{1,3}){1,3}$"));
    if (all[QStringLiteral("format")].toInt() != 1 || !hash(latest.list) || latest.size <= 0 || latest.size > (64 << 20) || !number.match(latest.version).hasMatch())
        return {};
    return latest;
}

QVector<Update::File> Update::readList(const QByteArray& packed) {
    QVector<File> files;
    const QJsonArray rows = QJsonDocument::fromJson(qUncompress(packed)).array();
    for (const QJsonValue& value : rows) {
        const QJsonArray row = value.toArray();
        File file;
        file.name = row.at(0).toString();
        if (!allowed(file.name))
            return {};
        if (row.size() == 2) {
            file.link = row.at(1).toString();
            // Links are inside the Mac's programs only and stay there.
            const QString inside = QDir::cleanPath(QFileInfo(file.name).path() + QLatin1Char('/') + file.link);
            if (file.link.isEmpty() || QDir::isAbsolutePath(file.link) || !file.name.section(QLatin1Char('/'), 0, 0).endsWith(QLatin1String(".app"))
                || !inside.startsWith(file.name.section(QLatin1Char('/'), 0, 0) + QLatin1Char('/')))
                return {};
            files << file;
            continue;
        }
        file.hash = row.at(1).toString().toLatin1();
        file.size = qint64(row.at(2).toDouble());
        file.mode = row.at(3).toInt();
        file.time = qint64(row.at(4).toDouble());
        for (const QJsonValue& piece : row.at(5).toArray())
            file.pieces << qMakePair(piece.toArray().at(0).toString().toLatin1(), qint64(piece.toArray().at(1).toDouble()));
        file.other = row.at(6).toString().toLatin1();
        const bool whole = std::all_of(file.pieces.begin(), file.pieces.end(), [](const auto& piece) { return hash(piece.first) && piece.second > 0; });
        if (!hash(file.hash) || (!file.other.isEmpty() && !hash(file.other)) || file.size < 0 || !whole || file.pieces.isEmpty() != (file.size == 0))
            return {};
        files << file;
    }
    return files;
}
