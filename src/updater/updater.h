//
// Keeps the launcher new. It looks for a newer build beside everything else, fetches the files that changed and checks them, and only then says so. The
// change itself waits for the player's click and for the game to be closed (swap.h). Everything happens on a thread of its own.
// Only a package with versions/update.json has one; full packages and a developer's build do not.
//

#ifndef ATW_UPDATER_UPDATER_H
#define ATW_UPDATER_UPDATER_H

#include <QByteArray>
#include <QHash>
#include <QLockFile>
#include <QMetaType>
#include <QObject>
#include <QSet>
#include <QString>
#include <QStringList>
#include <QThread>
#include <QVector>

#include <atomic>
#include <memory>

#include "updater/swap.h"
#include "updater/updatefiles.h"

class Downloads;
class QNetworkAccessManager;
class QTimer;

struct UpdateNews {
    enum class Step {
        None,       // nothing newer, or nobody knows
        Getting, Checking,
        Ready,      // everything is here
        Waiting,    // for the game, after the player said yes
        Swapping,
        Done,       // the programs are the new ones; the new launcher can be started
        Failed      // only after the player said yes
    };
    Step step = Step::None;
    QString old, version;
    QStringList news;
    bool big = true;        // the whole scene, not only a still picture
    // What the scene shows of it, in our own copies: "v9" and "v10". Empty where a player would see 1.0.0 twice, and the old one where nobody knows it.
    QString oldName, newName;
    bool retells = false;   // the old launcher could not show the numbers, so the new one does
    void name(const QString& from, const QString& to);
    static QString before(qint64 build);
    double done = 0;        // of Getting, Checking or Swapping
    QString problem;        // one sentence for the player
    bool tried = false;     // this build did not start before, so nobody is told about it again
};
Q_DECLARE_METATYPE(UpdateNews)

class UpdateWork : public QObject {
    Q_OBJECT
public:
    explicit UpdateWork(const QString& root);
    ~UpdateWork() override;

    void open();
    void check();
    void wish(bool on);         // the player wants it now, or not any more
    void rest(bool on);         // a game runs: nothing is fetched meanwhile
    void undo(const QString& why);
    void tidy();
    std::atomic<bool> stopped{false};

signals:
    void changed(const UpdateNews& news);

private:
    void tell(UpdateNews::Step step, double done = 0, const QString& problem = {});
    void fail(const QString& why);
    void heard(const QByteArray& json);
    void look();                // the list is here: what has to be fetched
    void fetch();
    void build();               // everything is here: makes the files in new
    void go();                  // after the wish
    bool make(const Update::File& file);
    bool lockIt();
    QString part(const QByteArray& hash) const;

    const QString root;
    const Swap swap;
    Update::Package package;
    Update::Latest latest;
    QVector<Update::File> changedFiles;     // that new gets
    QHash<QString, QString> places;         // where a file goes, if not to its name
    Swap::Ready ready;
    std::unique_ptr<QLockFile> lock;
    QNetworkAccessManager* network = nullptr;
    Downloads* downloads = nullptr;
    QTimer* later = nullptr;
    QTimer* poll = nullptr;
    QSet<QByteArray> missing;
    qint64 toGet = 0, got = 0;
    UpdateNews now;
    bool wished = false, resting = false, asking = false;
};

class Updater : public QObject {
    Q_OBJECT
public:
    // Null for a copy that does not update itself.
    static Updater* make(QObject* parent);
    ~Updater() override;

    const UpdateNews& news() const { return now; }
    void wish(bool on = true);
    void rest(bool on);
    // The new launcher did not come: the old programs again.
    void undo();
    // This launcher is the new one and its window is there. What was kept for the way back goes a little later.
    static void arrived();
    // The old one asks, while it waits for that.
    static bool hasArrived();
    // What an update that was just made has to say.
    static UpdateNews justMade();

signals:
    void changed();

private:
    explicit Updater(QObject* parent);
    QThread thread;
    UpdateWork* work;
    UpdateNews now;
};

#endif // ATW_UPDATER_UPDATER_H
