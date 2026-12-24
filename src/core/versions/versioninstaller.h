//
// Gets one version after the other onto this computer and takes them away again. Lives in a thread of its own; VersionStore
// is what the windows talk to.
//
// A version is there when its mark is (GameVersions::installed). The mark is written last, after every file has been
// checked, so an install that ends anywhere before, even by a power cut of the program, leaves a version that is
// not there yet, and what has arrived is used the next time.
//

#ifndef ATW_CORE_VERSIONS_VERSIONINSTALLER_H
#define ATW_CORE_VERSIONS_VERSIONINSTALLER_H

#include <QElapsedTimer>
#include <QHash>
#include <QLockFile>
#include <QObject>
#include <QScopedPointer>
#include <QSet>
#include <QStringList>
#include <QThreadPool>
#include <QTimer>

#include <atomic>
#include <functional>
#include <memory>

#include "core/versions/downloads.h"
#include "core/versions/gameversions.h"
#include "core/versions/versionfiles.h"

class VersionInstaller : public QObject {
    Q_OBJECT
public:
    // Both can be called from any thread. The first ends an install as soon as it can stop.
    void cancel() { stopping = true; }
    void allow() { stopping = false; }

    explicit VersionInstaller(const QString& root);
    ~VersionInstaller() override;

public slots:
    void measure();
    void install(const QString& id);
    void remove(const QString& id);

signals:
    void measured(const QHash<QString, qint64>& missing);
    void progress(const QString& id, qint64 done, qint64 total, const QString& words);
    // why is empty when the version is there, or gone after remove(). Also empty when it was cancelled.
    void finished(const QString& id, const QString& why);

private:
    // Something to make once all it needs has arrived. run() is for a pool thread and returns what went wrong.
    struct Step {
        QSet<QByteArray> waits;
        std::function<QString()> run;
        std::function<void()> done;
    };
    // Where a file is when it arrives.
    enum class From { Memory, Part, Shelf };

    void open();
    void begin(const GameVersions::Version& version);
    void fetch(int file, bool input);
    void fetch(const VersionFiles::Object& object);
    void join(int file);
    void download(const QByteArray& hash, qint64 size, const QString& address);
    void place(const QByteArray& hash, From from, const QByteArray& data = {});
    void placed(const QByteArray& hash, const QString& why, bool damaged);
    void work(const std::function<QString()>& job, const std::function<void(const QString&)>& then);
    void advance();
    void complete();
    void fail(const QString& why);
    void end(const QString& why);
    void tell();
    void refused(Downloads::Problem problem, const QString& host, int status);

    QString makeWhole(const VersionFiles::File& file, const QStringList& places) const;
    QString makeFolder(const VersionFiles::Folder& folder);
    QString makeJars(const QVector<int>& jars);
    QString runSetup(const QStringList& jobs);
    QString input(int file) const;
    QString temporary() const;
    QString writeTrouble(const QString& path) const;

    const QString root;
    VersionFiles::List list;
    QHash<QByteArray, qint64> sizes;
    QScopedPointer<VersionFiles::Disk> disk;
    QScopedPointer<QLockFile> lock;
    std::atomic<bool> stopping{false};

    // The install that runs now.
    QString id;
    GameVersions::Version version;
    VersionFiles::Plan plan;
    std::unique_ptr<Downloads> downloads;
    QHash<QByteArray, QStringList> targets;     // where a file goes, below the package
    QSet<QByteArray> inputs;                    // files something is made from
    QHash<QByteArray, GameVersions::SpeedMod> speed;
    QVector<Step> steps;
    QVector<int> pieced;                        // files that come in pieces
    QSet<QByteArray> early;                     // what the setup needs before the game is complete
    QSet<QByteArray> arriving;
    QThreadPool files, makers;
    int busy = 0;       // jobs in the pools
    QString trouble;    // the first thing that went wrong
    qint64 total = 0;
    QTimer beat;
};

#endif // ATW_CORE_VERSIONS_VERSIONINSTALLER_H
