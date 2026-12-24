#include "sharedprofiles.h"

#include <QDir>
#include <QDirIterator>
#include <QFile>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QSaveFile>

#include "core/onboard/gameoptions.h"

namespace {
constexpr int kMost = 8;        // Lunar has no room for more
const QString kKeys = QStringLiteral("atw-keys.txt"), kOffered = QStringLiteral("/atw-profiles.txt");

QByteArray read(const QString& path) {
    QFile file(path);
    return file.open(QIODevice::ReadOnly) ? file.readAll() : QByteArray();
}

bool write(const QString& path, const QByteArray& bytes) {
    QSaveFile file(path);
    return QDir().mkpath(QFileInfo(path).path()) && file.open(QIODevice::WriteOnly) && file.write(bytes) == bytes.size() && file.commit();
}

QJsonObject entry(const QString& name, bool first) {
    return {{"name", name}, {"displayName", name}, {"default", first}, {"active", first}, {"iconName", first ? "" : "crossed-swords"}, {"server", ""}};
}
}

QByteArray SharedProfiles::newerKeys(const QByteArray& classic) {
    QByteArray keys;
    for (const GameOptions::Line& line : GameOptions::read(classic)) {
        QByteArray value = line.value;
        if (line.name.startsWith("key_")) {
            const int code = value.toInt();
            value = code ? GameOptions::keyName(code) : QByteArray("key.keyboard.unknown");
            if (value.isEmpty())
                continue;
        }
        keys += line.name + ':' + value + '\n';
    }
    // 1.8.9 has no second hand, and its key is one that is used here.
    return keys + "key_key.swapOffhand:key.keyboard.unknown\n";
}

int SharedProfiles::offer(const QString& profiles, const QString& settings, bool classic) {
    int added = 0;
    QList<QByteArray> offered = read(settings + kOffered).split('\n');
    const QString manager = settings + QStringLiteral("/profile_manager.json");
    for (const QString& name : QDir(profiles).entryList(QDir::Dirs | QDir::NoDotAndDotDot)) {
        const QString from = profiles + '/' + name + (classic ? QStringLiteral("/classic") : QStringLiteral("/newer")), to = settings + '/' + name;
        if (offered.contains(name.toUtf8()) || !QFileInfo(from).isDir())
            continue;
        QJsonArray all = QJsonDocument::fromJson(read(manager)).array();
        if (all.isEmpty())
            all << entry(QStringLiteral("Default"), true);
        bool there = QFileInfo::exists(to);
        for (const QJsonValue& each : all)
            there |= each.toObject()[QStringLiteral("name")].toString().compare(name, Qt::CaseInsensitive) == 0;
        // One of the player's own with that name stays as it is. With a full list there may be room another time.
        if (!there) {
            if (all.size() >= kMost)
                continue;
            bool done = true;
            QDirIterator files(from, QDir::Files, QDirIterator::Subdirectories);
            while (files.hasNext()) {
                const QString file = files.next();
                done = done && write(to + file.mid(from.size()), read(file));
            }
            const QByteArray keys = read(profiles + '/' + name + QStringLiteral("/keys.txt"));
            done = done && (keys.isEmpty() || write(to + '/' + kKeys, classic ? keys : newerKeys(keys)));
            all << entry(name, false);
            if (!done || !write(manager, QJsonDocument(all).toJson(QJsonDocument::Compact)))
                continue;
            ++added;
        }
        offered << name.toUtf8();
        offered.removeAll(QByteArray());
        write(settings + kOffered, offered.join('\n') + '\n');
    }
    return added;
}
