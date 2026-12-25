//
// What an update of the launcher consists of. The package's own note, versions/update.json, says where it came from; latest.json there names the newest
// build of each system, and a list with every file of it. scripts/versions/small.py writes all three. No network in here.
//

#ifndef ATW_UPDATER_UPDATEFILES_H
#define ATW_UPDATER_UPDATEFILES_H

#include <QByteArray>
#include <QPair>
#include <QString>
#include <QStringList>
#include <QVector>

namespace Update {

// This package. Without a note, or with one that is not whole, it is no copy that updates itself.
struct Package {
    QString address;        // private: never into a log, a message or a report
    QString system, version;
    qint64 build = 0;
    QStringList files;      // the program's, all of them
    bool nightly = false;   // follows our own branch: every update has the whole scene, with our own numbers

    bool valid() const { return build > 0; }
    static Package read(const QString& root);
};

struct Latest {
    QString version;
    qint64 build = 0;
    QStringList news;
    QByteArray list;        // SHA-256 of the packed list
    qint64 size = 0;
    qint64 big = 0;         // the build of the last big update: who is older sees the whole scene
    QString inner;          // our own count, such as v10

    bool valid() const { return build > 0; }
    static Latest read(const QByteArray& json, const QString& system);
};

struct File {
    QString name;
    QByteArray hash;
    qint64 size = 0, time = 0;
    int mode = 0;
    QByteArray other;       // what an installed version puts there instead, such as a larger picture: that is right too
    QString link;           // where a link leads; then nothing else counts
    QVector<QPair<QByteArray, qint64>> pieces;      // what is downloaded, each packed by qCompress
};

// Empty when anything in it is not as it should be, above all a name that is not the program's.
QVector<File> readList(const QByteArray& packed);

// Whether an update may write there: below the package, and nothing of the player's. The same lists are in scripts/update_copy.py.
bool allowed(const QString& name);

} // namespace Update

#endif // ATW_UPDATER_UPDATEFILES_H
