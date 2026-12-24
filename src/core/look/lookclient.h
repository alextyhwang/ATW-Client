//
// The Skin tab's connection to the game's skin engine: LookService in ATW Rebrand's jar,
// run by the package's own Java while the tab is open. It loads and changes skins and
// capes, keeps the list of skins, words every message and sends the player's shape; this
// class only starts it and unpacks what it says.
//

#ifndef ATW_LOOKCLIENT_H
#define ATW_LOOKCLIENT_H

#include <QHash>
#include <QImage>
#include <QObject>
#include <QVector>

class QJsonObject;
class QProcess;

struct LookSkin {
    QString id;                 // empty when there is none
    QString picture;            // key for LookClient::picture()
    bool slim = false;
    // In the list only.
    QString name;               // of the included ones
    bool worn = false;

    bool operator==(const LookSkin& other) const { return id == other.id && slim == other.slim; }
    bool operator!=(const LookSkin& other) const { return !(*this == other); }
};

struct LookCape {
    QString id, name, picture;
    bool worn = false;
};

struct LookState {
    QString account, name, text;
    bool loaded = false;        // skin and capes are known
    bool busy = false;
    bool ready = false;         // a change can be sent
    bool problem = false;
    bool signIn = false;        // the problem is the sign-in
    bool again = false;         // trying again makes sense now
    bool result = false;        // text, if any, is what the last change or file did
    LookSkin worn, opened, stock;
    QVector<LookSkin> skins;    // to pick from: worn before, then included
    QVector<LookCape> capes;

    QString wornCape() const;
};

struct LookPicture {
    QImage whole, front, slim;  // front of a skin with classic and with slim arms
};

// One flat side of a box: where it faces, and four corners as x, y, z, u, v.
struct LookSide {
    float normal[3];
    float corner[4][5];
};

struct LookModel {
    QVector<LookSide> classic, classicOuter, slim, slimOuter, cape;
    float tall = 32;
};

class LookClient : public QObject {
    Q_OBJECT
public:
    explicit LookClient(QObject* parent = nullptr);
    ~LookClient() override;     // a change that was already sent is still finished

    // False when Java or the mod is missing.
    bool start();
    void stop();
    bool running() const { return process; }

    // A made-up Minecraft server on this computer stands in, for tests.
    static bool isTest();

    void open(const QString& id, const QString& token);
    void again();
    void openFile(const QString& path);
    void wear(const LookSkin& skin);
    // Takes it out of the list, not off the player.
    void remove(const LookSkin& skin);
    void wearCape(const QString& id);   // empty takes the cape off

    const LookState& state() const { return now; }
    const LookModel& model() const { return shape; }
    LookPicture picture(const QString& key) const { return pictures.value(key); }

signals:
    void changed();
    void ended();               // on its own, not by stop()

private:
    void send(const QJsonObject& order);
    void read();
    void take(const QJsonObject& message);

    QProcess* process = nullptr;
    LookState now;
    LookModel shape;
    QHash<QString, LookPicture> pictures;
};

#endif // ATW_LOOKCLIENT_H
