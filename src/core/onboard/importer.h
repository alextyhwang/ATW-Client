//
// Takes over what the player has in Minecraft, Lunar and other launchers (foundgames.h). It only copies, or links packs as
// the Packs tab does: nothing in the other folders changes, and sign-ins are not touched. What it replaces in this package
// goes to data/replaced first. It works on a thread of its own.
//

#ifndef ATW_CORE_ONBOARD_IMPORTER_H
#define ATW_CORE_ONBOARD_IMPORTER_H

#include <QObject>
#include <QString>
#include <QStringList>
#include <QThread>
#include <QVector>

#include <atomic>

#include "core/onboard/foundgames.h"

class Config;

namespace Import {

// What the player left switched on.
struct Choice {
    bool options = true, servers = true, packs = true, lunar = true, worlds = false;
};

// Where a version of this client keeps its game files.
struct Target {
    QString version, folder;
    int packFormat = 1;
};

struct Places {
    QVector<Target> targets;    // 1.8.9 and every version of the catalog, also those that are not downloaded yet
    QString classicLunar;       // settings/game of the Lunar 1.8.9 uses, which is an older build and writes an older format
    QString newerLunar;         // that of all others; empty without them
    QString replaced;           // where files go that something else takes the place of
    QString versionOf(int dataVersion) const;       // the first version here that can open such a world
};
Places places(const Config& config);

// Whether something of the player's own is already in these places, so that the import has to ask first.
bool changed(const Places& places);
// Remembers how the files are now: that is how the package came, or how the last import left them.
void remember(const Places& places);

struct Result {
    QStringList problems;       // in words for the player
    int servers = 0, packs = 0, profiles = 0, worlds = 0;
};

// Everything but the worlds, which takes a moment.
Result take(const FoundGames::Found& found, const Choice& choice, const Places& places);

// Lunar's settings in the format of 1.8.9's build. there is the file it has now, which shows how it writes a value.
QByteArray forClassicLunar(const QByteArray& newer, const QByteArray& there);

} // namespace Import

class Importer : public QObject {
    Q_OBJECT
public:
    explicit Importer(QObject* parent = nullptr);
    ~Importer() override;       // stops copying worlds; a half one goes

    void start(const FoundGames::Found& found, const Import::Choice& choice, const Import::Places& places);
    // The game must not start before settled().
    bool settling() const { return busy; }
    bool copying() const { return worldsLeft; }

signals:
    void settled(const Import::Result& result);
    void worldProgress(qint64 done, qint64 total);
    void finished(const Import::Result& result);

private:
    QThread* thread = nullptr;
    std::atomic_bool stop{false};
    bool busy = false, worldsLeft = false;
};

#endif // ATW_CORE_ONBOARD_IMPORTER_H
