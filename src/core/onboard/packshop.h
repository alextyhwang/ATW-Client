//
// Popular resource packs from Modrinth (docs.modrinth.com), for the first start. It asks for a list by Minecraft version and
// for nothing else, says only "ATW-Client/<version>" about itself, and loads a pack only when the player picked it, checked by
// its hash. Answers are kept for a day in data/cache/modrinth, and are used for longer without internet.
//

#ifndef ATW_CORE_ONBOARD_PACKSHOP_H
#define ATW_CORE_ONBOARD_PACKSHOP_H

#include <QByteArray>
#include <QHash>
#include <QNetworkAccessManager>
#include <QObject>
#include <QSet>
#include <QString>
#include <QVector>

#include <functional>

struct PackOffer {
    QString project;            // Modrinth's id
    QString title, author;
    QString icon;               // its address; may be empty
    QString file, url;
    QByteArray sha512;          // in hex
    qint64 size = 0;
};

// It may live on a thread of its own, and should beside a window: before the first request Windows looks for a proxy, and waits for that.
class PackShop : public QObject {
    Q_OBJECT
public:
    // The folder keeps the answers.
    explicit PackShop(const QString& cacheFolder, QObject* parent = nullptr);

    // Answers with offers(), with an empty list when there is no internet and nothing is kept.
    void look(const QString& version);
    // Answers with pictureCame() once it is here, with nothing when it cannot be had.
    void askPicture(const PackOffer& offer);
    // Puts the pack into the folder. Answers with fetched(), whose name is empty when it did not work.
    void fetch(const QString& version, const PackOffer& offer, const QString& folder);
    int fetching() const { return int(loading.size()); }

    // What is asked for. Public for the tests.
    static QVector<PackOffer> readSearch(const QByteArray& json);
    // Adds the file for this version; false when there is none.
    static bool readFile(const QByteArray& json, const QString& version, PackOffer& offer);
    static bool trusted(const QString& url);
    // Packs for 1.8.9 that were looked at by hand (docs/ONBOARDING.md).
    static const QStringList& classicPicks();

signals:
    void offers(const QString& version, const QVector<PackOffer>& list);
    void pictureCame(const QString& project, const QByteArray& image);
    void fetched(const QString& version, const QString& project, const QString& fileName);

private:
    struct Looking {
        QVector<PackOffer> list;
        int open = 0;
    };

    // From the cache while it is new, else from Modrinth, else from the cache however old it is.
    void ask(const QString& path, std::function<void(const QByteArray&)> done);
    void answer(const QString& version);

    QString cache, server;
    QNetworkAccessManager network;
    QHash<QString, Looking> looking;
    QSet<QString> pictures, loading;
};

#endif // ATW_CORE_ONBOARD_PACKSHOP_H
