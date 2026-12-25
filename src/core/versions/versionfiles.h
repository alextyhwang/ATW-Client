//
// Which files each Minecraft version needs, and which of them are here. The list is versions/files.json from
// the package, written by scripts/versions/package.py; every file in it has a hash. No network in here.
//

#ifndef ATW_CORE_VERSIONS_VERSIONFILES_H
#define ATW_CORE_VERSIONS_VERSIONFILES_H

#include <QByteArray>
#include <QHash>
#include <QPair>
#include <QSet>
#include <QString>
#include <QStringList>
#include <QVector>

namespace VersionFiles {
// The file with the address of services/marks, which the games read; empty in a package without one.
QString marks(const QString& root);


struct File {
    QString to;             // below the package; empty for one that is only read, such as an archive
    QByteArray hash;        // in hex: SHA-1, SHA-256 or SHA-512, by its length
    qint64 size = 0;
    QString from;           // address; empty for ours
    QString same;           // a file of 1.8.9 with the same content
    // Our server takes 25 MB at most. A larger file is there in pieces, each packed by qCompress, with the hash and size of what is downloaded.
    QVector<QPair<QByteArray, qint64>> pieces;
};

// Made from archives in one go, and there or not there as a whole.
struct Folder {
    QString to;
    QVector<int> unpack;
    int strip = 0;                      // leading folders to leave out
    QVector<QPair<QString, int>> with;  // more files to put in
    bool page = false;                  // Lunar's menu page, which gets our script
    bool java = false;                  // gets our copy of the program, with our name and icon
    QByteArray key;                     // changes with anything that goes into it
};

// A jar of Lunar's that we change after the download. All versions share these.
struct Jar {
    QString to;
    int file = 0;
    bool brand = false, patch = false;
    QByteArray made;                    // SHA-1 of what comes out
    qint64 size = 0;
};

// A sound, picture or text of Mojang's, named by its hash.
struct Object {
    QByteArray hash;
    qint64 size = 0;
    quint32 lists = 0;                  // the asset lists it is in, one bit for each
};

struct Needs {
    QVector<int> files, folders, jars;
    int objects = 0;                    // bit in Object::lists
    int pack = -1;                      // ATW's pack in the version's game folder
};

struct List {
    QString server;                     // address of our files; empty when the package brings them
    QString mirror;                     // for tests: everything from here, by its hash
    QVector<File> files;
    QVector<Folder> folders;
    QVector<Jar> jars;
    QVector<Object> objects;
    QHash<QString, Needs> versions;
    QSet<QString> keep;                 // belongs to 1.8.9 as well and is never removed

    QString address(const File& file) const;
    QString address(const Object& object) const;
    QString address(const QString& usual, const QByteArray& hash) const;
    // Empty when the file is missing or anything in it is not as it should be.
    static List load(const QString& root);
};

// What is still to do for a version. Numbers are places in the lists above.
struct Plan {
    QVector<int> files;     // to fetch and put in place
    QVector<int> copies;    // the same file is in 1.8.9 or in another launcher, see Disk::nearby
    QVector<int> inputs;    // to fetch for the folders and jars below
    QVector<int> folders, jars;
    QVector<int> objects;   // to fetch
    QVector<int> links;     // 1.8.9 has them
    QVector<int> others;    // objects another launcher has
    qint64 bytes = 0;       // to download
    qint64 room = 0;        // needed on the disk, roughly
};

// The package's folder. Remembers which files have been checked, so that asking again is quick.
class Disk {
public:
    // shelves: folders with files named by their hash, looked into before anything is downloaded.
    // games: folders of other launchers with Minecraft's own files, which are only read.
    Disk(const QString& root, const List& list, const QStringList& shelves, const QStringList& games = {});

    Plan plan(const QString& version);
    // Looks at everything again. Before several plans, or after changes.
    void look();

    bool has(const QString& to, const QByteArray& hash, qint64 size);
    bool has(const Folder& folder) const;
    void remember(const QString& to, const QByteArray& hash);

    // Where a file with this content is right now, or an empty string.
    QString shelf(const QByteArray& hash, qint64 size) const;
    // Minecraft's own file in another launcher on this computer, by its place and size. Its content still has to be checked.
    QString nearby(const File& file) const;
    QString nearby(const Object& object) const;
    // The usual places of other launchers. ATW_NEARBY names others, for tests; empty means none.
    static QStringList launchers();
    // Where a download grows, and stays when it is stopped.
    QString part(const QByteArray& hash) const;
    // Everything needed to do its work: lock, parts, marks.
    QString store() const { return path(QStringLiteral("data/lunar/atw-store")); }
    QString path(const QString& to) const { return root + QLatin1Char('/') + to; }
    static QString object(const QByteArray& hash);          // data/lunar/shared/assets/objects/ab/abcd...
    static QString classicObject(const QByteArray& hash);   // the same in 1.8.9

    // Takes away what this version needs and none of the others does. Returns what could not be removed.
    QStringList remove(const QString& version, const QStringList& others);

private:
    bool has(int file);
    qint64 toFetch(const QByteArray& hash, qint64 size) const;
    qint64 toFetch(const File& file) const;
    void forget(const QStringList& gone);

    const QString root;
    const List& list;
    const QStringList shelves, games;
    QHash<QString, QByteArray> known;       // path below the package, and the hash it had when it was put there
    // Since look():
    QHash<int, bool> seen;
    QHash<QByteArray, qint64> parts, shelved;      // what is in the parts and on the shelves
    QHash<QByteArray, qint64> here, classic;    // Mojang's files by name
    QVector<QHash<QByteArray, qint64>> theirs;  // the same in each of games
};

QByteArray hashOf(const QString& path, const QByteArray& like);
QByteArray hashOf(const QByteArray& data, const QByteArray& like);
bool sameHash(const QString& path, const QByteArray& hash);

} // namespace VersionFiles

#endif // ATW_CORE_VERSIONS_VERSIONFILES_H
