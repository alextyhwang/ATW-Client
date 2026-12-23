//
// Which Minecraft versions are on this computer, and getting the others.
//
// The package brings 1.8.9. Every other version in the catalog is downloaded when the player asks for it:
// Lunar's, Mojang's and Azul's files from their own servers, ours from the ATW server, each checked by its hash.
//

#ifndef ATW_CORE_VERSIONS_VERSIONSTORE_H
#define ATW_CORE_VERSIONS_VERSIONSTORE_H

#include <QObject>
#include <QString>

class VersionStore : public QObject {
    Q_OBJECT
public:
    enum class State {
        Ready,       // can start
        Missing,     // can be downloaded
        Waiting,     // asked for, behind another download
        Loading      // being downloaded or prepared
    };

    struct Progress {
        qint64 done = 0, total = 0;     // bytes; total is 0 while it is unknown
        QString words;                  // what is going on, for the player: "Downloading", "Preparing"
    };

    explicit VersionStore(QObject* parent = nullptr);

    State state(const QString& id) const;
    Progress progress(const QString& id) const;
    // What a download would still fetch, in bytes, without what other versions share with it. 0 while unknown.
    qint64 missingBytes(const QString& id) const;

    void install(const QString& id);
    // Stops a download. What has arrived stays and is used the next time.
    void cancel(const QString& id);
    // Frees the space of what only this version uses. Worlds, options and packs in data/games stay.
    void remove(const QString& id);

signals:
    // The state, the progress or the size of a version is another one now.
    void changed(const QString& id);
    // In words for the player. The version is Missing again.
    void failed(const QString& id, const QString& why);
};

#endif // ATW_CORE_VERSIONS_VERSIONSTORE_H
