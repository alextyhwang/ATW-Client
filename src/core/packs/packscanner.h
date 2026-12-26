//
// Finds resource packs in the places Minecraft launchers keep them, plus Downloads (not on the Mac, see guarded()). It
// lists known folders only, reads new or changed packs on a few background threads and
// remembers the rest in data/cache/packs.bin by path, size and time.
//

#ifndef ATW_PACKSCANNER_H
#define ATW_PACKSCANNER_H

#include <QHash>
#include <QStringList>
#include <QVector>

#include <functional>
#include <memory>

#include "packreader.h"

class QObject;

struct PackPlace {
    QString label;          // "Prism", "Downloads"
    QString folder;
    bool nested = true;     // also look inside folders that only group packs
};

struct FoundPack {
    PackInfo info;
    QString place;
    int rank = 0;           // lower wins when the same pack is in several places
};

namespace PackPlaces {
// The player's own folders. The game runs with a private home in its environment, which a finder started by the game
// inherits, so the system is asked instead. ATW_TEST_HOME names a made-up home in builds for tests (ATW_TESTING).
struct Home {
    QString home, roaming, local, minecraft, downloads, documents;
    bool test = false;
};
Home home();
// macOS asks the player when a program reads this: Downloads, Desktop, Documents, iCloud, folders of other programs, other disks. Nothing here looks there by itself;
// what is chosen in the system's file window or dropped needs no permission. Always false on Windows and Linux.
bool guarded(const QString& path, const Home& at);
// The folder the game loads packs from.
QString gameFolder(const QString& gameDir);
// Existing pack folders, this client's first. Without a game folder, only those of others.
QVector<PackPlace> all(const QString& gameDir);
}

class PackScanner {
public:
    struct Job;

    PackScanner();
    ~PackScanner();     // stops a running scan and waits for the file being read

    // Calls found() and then done() on the receiver's thread. A new scan replaces a
    // running one, whose callbacks no longer arrive.
    void start(const QString& gameDir, const QString& cacheFile, int iconPixels, QObject* receiver,
               std::function<void(const QVector<FoundPack>&)> found, std::function<void()> done);
    void stop();

private:
    std::shared_ptr<Job> job;
};

// One row per pack: copies of a pack are merged into the best-ranked one.
class PackCatalog {
public:
    struct Entry {
        FoundPack pack;
        QStringList otherPaths;
    };

    void add(const FoundPack& pack);
    void clear();
    const QVector<Entry>& entries() const { return list; }
    bool sameAs(const PackCatalog& other) const;

private:
    QVector<Entry> list;
    QHash<QByteArray, int> byIdentity;
};

#endif // ATW_PACKSCANNER_H
