#include "speedmods.h"

#include <QFile>
#include <QNetworkReply>
#include <QUrl>

#include <algorithm>

#include "core/mods/gamemods.h"
#include "util/fs.h"

using namespace Atw::Core;

namespace {
constexpr int kSilentMs = 15000;    // no byte for this long means no internet
constexpr int kSlowMs = 3000;
constexpr double kMegabyte = 1024 * 1024;
}

SpeedMods::SpeedMods(const GameVersions::Version& version, const QString& folder, QObject* parent)
    : QObject(parent), version(version), folder(folder) {
    silence.setSingleShot(true);
    silence.setInterval(kSilentMs);
    connect(&silence, &QTimer::timeout, this, &SpeedMods::giveUp);
    slow.setSingleShot(true);
    slow.setInterval(kSlowMs);
    connect(&slow, &QTimer::timeout, this, [this]() { emit doing(said = QStringLiteral("Slow internet, waiting for speed mods")); });
}

void SpeedMods::start() {
    const GameMods::Plan plan = GameMods::prepare(version, folder);
    notes << plan.notes;
    if (plan.missing.isEmpty())
        return end();
    QVector<GameVersions::SpeedMod> away;
    for (const GameVersions::SpeedMod& mod : plan.missing) {
        if (!mod.here()) {
            away << mod;
            continue;
        }
        // One of our own builds: it came with the version.
        QFile file(FS::combinePaths(FS::getPackageRoot(), mod.url));
        QString error;
        if (file.open(QIODevice::ReadOnly) && GameMods::install(mod, file.readAll(), folder, &error))
            notes << QStringLiteral("Put %1 in.").arg(mod.file);
        else
            notes << QStringLiteral("%1 is missing: %2").arg(mod.name, error.isEmpty() ? file.errorString() : error);
    }
    if (away.isEmpty())
        return end();
    for (const GameVersions::SpeedMod& mod : away)
        total += mod.size;
    // Qt itself opens only a few connections at a time.
    for (const GameVersions::SpeedMod& mod : away)
        get(mod);
    count();
    silence.start();
    slow.start();
}

void SpeedMods::get(const GameVersions::SpeedMod& mod) {
    QNetworkRequest request{QUrl(mod.url)};
    request.setAttribute(QNetworkRequest::RedirectPolicyAttribute, QNetworkRequest::NoLessSafeRedirectPolicy);
    QNetworkReply* reply = network.get(request);
    running.insert(reply, 0);
    connect(reply, &QNetworkReply::downloadProgress, this, [this, reply, mod](qint64 received, qint64) {
        if (received > mod.size)
            return reply->abort();
        running[reply] = received;
        silence.start();
        slow.start();
        count();
    });
    connect(reply, &QNetworkReply::finished, this, [this, reply, mod]() { got(reply, mod); });
}

void SpeedMods::got(QNetworkReply* reply, const GameVersions::SpeedMod& mod) {
    running.remove(reply);
    reply->deleteLater();
    QString error;
    if (reply->error() != QNetworkReply::NoError)
        error = reply->errorString();
    else if (GameMods::install(mod, reply->readAll(), folder, &error))
        notes << QStringLiteral("Downloaded %1.").arg(mod.file);
    if (error.isEmpty()) {
        ++came;
        done += mod.size;
    } else {
        notes << QStringLiteral("%1 was not downloaded: %2").arg(mod.name, error);
        // An older one of ours still does its work.
        const QVector<GameMods::Entry> all = GameMods::list(version, folder);
        lost += std::none_of(all.begin(), all.end(), [&mod](const GameMods::Entry& entry) { return entry.speed && entry.present && entry.name == mod.name; });
        if (!reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).isValid())
            giveUp();
    }
    if (running.isEmpty())
        end();
    else
        count();
}

void SpeedMods::giveUp() {
    if (offline)
        return;
    offline = true;
    slow.stop();
    const QList<QNetworkReply*> others = running.keys();
    for (QNetworkReply* other : others)
        other->abort();     // each ends up in got()
}

void SpeedMods::count() {
    if (offline)
        return;
    qint64 now = done;
    for (const qint64 bytes : running)
        now += bytes;
    const QString words = QStringLiteral("Downloading speed mods, %1 of %2 MB").arg(now / kMegabyte, 0, 'f', 1).arg(total / kMegabyte, 0, 'f', 1);
    if (words != said)
        emit doing(said = words);
}

void SpeedMods::end() {
    if (ended)
        return;
    ended = true;
    silence.stop();
    slow.stop();
    if (lost)
        emit doing(came ? QStringLiteral("Some speed mods could not be downloaded.") : offline ? QStringLiteral("No internet. Starting without speed mods.")
                                                                                              : QStringLiteral("Speed mods could not be downloaded."));
    else if (total)
        emit doing(QString());
    notes << GameMods::holdBack(version, folder, ownRenderer);
    for (QString& note : notes)
        note.prepend(QStringLiteral("[Mods] "));
    QTimer::singleShot(0, this, &SpeedMods::finished);
}
