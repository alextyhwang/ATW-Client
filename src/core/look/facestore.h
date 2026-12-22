//
// The heads beside the account names. Kept in data/cache/faces by player id and asked for
// again from Minecraft's public profile service, without any sign-in, once per start.
//

#ifndef ATW_FACESTORE_H
#define ATW_FACESTORE_H

#include <QHash>
#include <QImage>
#include <QObject>
#include <QSet>

class QNetworkAccessManager;
class QNetworkReply;

class FaceStore : public QObject {
    Q_OBJECT
public:
    explicit FaceStore(QObject* parent = nullptr);

    // 8 x 8 pixels, or null until it is known. uuid has no dashes.
    QImage face(const QString& uuid);
    // The Skin page has just seen what this player wears.
    void learn(const QString& uuid, const QImage& skin);

signals:
    void changed();

private:
    void ask(const QString& uuid);
    void fetchSkin(const QString& uuid, const QString& address);
    QNetworkReply* get(const QString& address);

    QNetworkAccessManager* network = nullptr;
    QHash<QString, QImage> faces;
    QSet<QString> asked;
};

#endif // ATW_FACESTORE_H
