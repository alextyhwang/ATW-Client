//
// The Shaders page without its picture: which looks there are for a version, every word about them, getting a pack,
// and what happens on a click. The launcher's page and the game's page (through ShaderService) both draw what this
// says. It never turns a look on or changes one by itself.
//

#ifndef ATW_SHADERDESK_H
#define ATW_SHADERDESK_H

#include <QElapsedTimer>
#include <QNetworkAccessManager>
#include <QObject>
#include <QTimer>
#include <QVector>

#include "graphicscard.h"
#include "lookstore.h"
#include "shaderfiles.h"
#include "shaderlooks.h"

struct ShaderRow {
    enum class Kind { Header, Hint, Off, Look, Pack };

    Kind kind = Kind::Hint;
    QString key;                // for use(): empty for Off, a look's id, or a pack's file name
    QString name, line, note;   // note: how heavy it is, or how far a download is
    bool active = false;
    double progress = -1;       // 0 to 1 while it downloads
};

// A question with one button. Nothing happens until it is pressed.
struct ShaderOffer {
    enum class Action { None, OpenGl, Vulkan, Level, Off, Look };

    QString text, button;
    Action action = Action::None;
    int level = -1;
};

class ShaderDesk : public QObject {
    Q_OBJECT
public:
    explicit ShaderDesk(const GraphicsCard& card = GraphicsCard::best(), QObject* parent = nullptr, const QString& store = LookStore::place());

    // Looks at a version again. renderer is what draws now; inGame is false in the launcher, where a choice counts from the next start.
    void open(const QString& version, const QString& gameDir, const QString& renderer, const QString& active, bool inGame);
    bool isOpen() const { return files.gameDir().size() > 0; }

    QVector<ShaderRow> rows() const;
    QString status() const;
    ShaderOffer offer() const;
    // Low, Medium and High of the pack in use, and which one is chosen; -1 for the player's own mix.
    bool hasLevels() const { return !profiles.isEmpty(); }
    int level() const;
    static QStringList levelNames();
    // The level a look starts with on this computer.
    int firstLevel(const ShaderLook* look) const;
    bool busy() const { return reply; }

    void use(const QString& key);
    void setLevel(int level);
    void take(ShaderOffer::Action action, int level);

    // From the game: a pack that did not work, and what a look runs at.
    void failed(const QString& pack);
    void measured(int fps);

    const ShaderFiles& place() const { return files; }

signals:
    void changed();
    void load(const QString& pack);             // empty for off; also again after its settings changed
    void rendererWanted(const QString& renderer);

private:
    void choose(const QString& pack, const ShaderLook* look);
    void fetch(const ShaderLook& look, const ShaderLook::File& file);
    void finish();
    bool put(const ShaderLook::File& file, const QByteArray& bytes);
    QString nameOf(const QString& pack) const;
    bool packsRun() const;
    const ShaderLook::File* offered(const ShaderLook& look) const;
    bool openGlHelps() const;
    // Draws with the processor's own graphics, or with a small old card.
    const ShaderLook* light() const;
    // The one this computer should try first.
    const ShaderLook* best() const;
    bool weak() const { return card.megabytes < 3000; }
    // What the screen asks of this card at its own rate, 144 Hz at most, in millions of pixels a second of an RTX 4070; 0 when unknown.
    double demand() const;
    static bool same(const QString& path, const ShaderLook::File& file);

    const QString store;
    GraphicsCard card;
    ShaderFiles files;
    QString renderer, active, problem, waiting;    // waiting: the renderer from the next start on
    QStringList profiles;
    bool inGame = false, troubled = false, metalRunsPacks = false;
    int fps = -1;

    QNetworkAccessManager network;
    QNetworkReply* reply = nullptr;
    const ShaderLook* fetching = nullptr;
    ShaderLook::File wanted;
    QTimer silence;
    double progress = 0;
};

#endif // ATW_SHADERDESK_H
