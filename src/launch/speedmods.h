//
// Gets the speed mods of a version before it starts. They come from Modrinth on the first start,
// because their licenses keep them out of the package, and stay in the version's mods folder
// (core/mods/gamemods.h). Without internet the game starts without them.
//

#ifndef ATW_LAUNCH_SPEEDMODS_H
#define ATW_LAUNCH_SPEEDMODS_H

#include <QHash>
#include <QNetworkAccessManager>
#include <QObject>
#include <QStringList>
#include <QTimer>

#include "core/versions/gameversions.h"

class QNetworkReply;

class SpeedMods : public QObject {
    Q_OBJECT
public:
    SpeedMods(const GameVersions::Version& version, const QString& folder, QObject* parent = nullptr);
    // finished() always follows, at once when there is nothing to do.
    void start();
    // This start is drawn by the speed mod that does that (GameMods::holdBack). Set before start().
    bool ownRenderer = false;
    // For the log.
    QStringList notes;

signals:
    // A few words for the player: how far the download is, or why mods are not there. Empty once all is well.
    void doing(const QString& words);
    void finished();

private:
    void get(const GameVersions::SpeedMod& mod);
    void got(QNetworkReply* reply, const GameVersions::SpeedMod& mod);
    // Without internet the others would only make the player wait as well.
    void giveUp();
    void count();
    void end();

    const GameVersions::Version version;
    const QString folder;
    QNetworkAccessManager network;
    QHash<QNetworkReply*, qint64> running;  // with the bytes so far
    qint64 total = 0, done = 0;
    int came = 0, lost = 0;
    bool offline = false, ended = false;
    QTimer silence, slow;     // slow: nothing came for a few seconds, which the player should know
    QString said;
};

#endif // ATW_LAUNCH_SPEEDMODS_H
