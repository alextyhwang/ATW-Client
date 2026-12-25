//
// The packs of our looks, once for all versions, in data/looks. The launcher gets them from Modrinth while nobody waits, so that
// a click on a look starts at once. A version's own shaderpacks folder gets a copy with that click and not before: what the player removes there stays away.
//

#ifndef ATW_LOOKSTORE_H
#define ATW_LOOKSTORE_H

#include <QNetworkAccessManager>
#include <QObject>
#include <QTimer>
#include <QVector>

#include "shaderlooks.h"

class QNetworkReply;

class LookStore : public QObject {
    Q_OBJECT
public:
    explicit LookStore(const QString& folder = place(), QObject* parent = nullptr);

    static QString place();
    // The packs offered on a version as it draws now.
    static QVector<ShaderLook::File> offered(const QString& version, const QString& gameDir);

    // Gets what is missing, one after the other and without a word. What no look uses any more goes. Files it had once and somebody deleted stay away.
    void want(const QVector<ShaderLook::File>& files);
    bool busy() const { return reply; }

    // The pack, checked, or nothing.
    static QByteArray take(const QString& folder, const ShaderLook::File& file);
    static bool keep(const QString& folder, const ShaderLook::File& file, const QByteArray& bytes);
    static bool right(const QByteArray& bytes, const ShaderLook::File& file);

signals:
    void done();        // nothing is missing any more, or it goes on another time

private:
    void next();
    void finish();

    const QString folder;
    QVector<ShaderLook::File> waiting;
    ShaderLook::File now;
    QNetworkAccessManager network;
    QNetworkReply* reply = nullptr;
    QTimer silence;
};

#endif // ATW_LOOKSTORE_H
