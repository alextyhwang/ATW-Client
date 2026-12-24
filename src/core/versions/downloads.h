//
// Many files at once, each checked by its hash before anybody sees it. Small ones stay in memory. Large ones grow in
// a file of their own, so that after a crash or a lost connection only the rest is fetched.
//

#ifndef ATW_CORE_VERSIONS_DOWNLOADS_H
#define ATW_CORE_VERSIONS_DOWNLOADS_H

#include <QCryptographicHash>
#include <QElapsedTimer>
#include <QFile>
#include <QHash>
#include <QNetworkAccessManager>
#include <QObject>
#include <QSet>
#include <QSharedPointer>
#include <QTimer>
#include <QVector>

class QNetworkReply;

class Downloads : public QObject {
    Q_OBJECT
public:
    struct Item {
        QByteArray hash;
        qint64 size = 0;
        QString url;
        QString part;           // where a large one grows; it is complete when it arrives
        bool optional = false;  // the rest goes on without it
        bool first = false;     // before the others, because something waits for it
        int tries = 0;
        qint64 notBefore = 0;
        qint64 counted = 0;     // of its part, in received()
    };
    enum class Problem { Offline, Clock, Server, Damaged, Disk };

    explicit Downloads(QObject* parent = nullptr);
    ~Downloads() override;

    static constexpr qint64 kLarge = 2 * 1024 * 1024;

    void add(const Item& item);
    void start();
    // Nothing arrives any more. Parts stay.
    void stop();
    // The hash of a small one was wrong.
    void again(const QByteArray& hash);
    qint64 received() const { return done + moving; }
    bool waitingForInternet() const { return lost > 1; }
    // For tests: how long nothing may arrive before it gives up.
    void setPatience(int ms) { patience = ms; }

signals:
    // data is empty for a large one, whose part is complete and checked. A small one still has to be checked.
    void arrived(const QByteArray& hash, const QByteArray& data);
    void skipped(const QByteArray& hash);       // an optional one
    // status is 0 for a server that never answered while others did.
    void failed(Downloads::Problem problem, const QString& host, int status);

private:
    struct Running {
        Item item;
        qint64 bytes = 0;       // of this item, also from before
        qint64 lastByte = 0;
        QSharedPointer<QFile> file;
        QSharedPointer<QCryptographicHash> sum;
        bool checked = false, broken = false, silent = false;
    };

    void next();
    void get(Item item);
    void read(QNetworkReply* reply);
    void ended(QNetworkReply* reply);
    void retry(Item item, qint64 wait);
    void giveUp(Problem problem, const QString& host, int status);
    void tick();

    QVector<Item> waiting;                  // the last one is next
    QHash<QByteArray, Item> given;          // small ones that may have to come again
    QHash<QNetworkReply*, Running> running;
    QVector<QNetworkAccessManager*> networks;
    int turn = 0;
    QSet<QString> answered;     // servers something came from
    QTimer clock;
    QElapsedTimer time;
    qint64 done = 0, moving = 0, lastByte = 0;
    int lost = 0;           // connections in a row that ended without an answer
    int patience = 40000;
    bool stopped = true;
};

#endif // ATW_CORE_VERSIONS_DOWNLOADS_H
