//
// Skin tab: what the account wears, trying other skins and capes on, and wearing them.
// The same page as Skin in the game's Mods window and the same engine behind it. The first start shows it as well, while the
// engine's files may still be on their way.
//

#ifndef SKINPAGE_H
#define SKINPAGE_H

#include "configurationpage.h"
#include "core/look/lookclient.h"

#include <memory>

class AccountSession;
class LookTiles;
class Crown;
class PlayerView;
class QLabel;
class QPushButton;
class QFrame;
class TileScroll;
class QStackedWidget;
class SegmentSwitch;
class Skeleton;
class QTimer;

class SkinPage : public ConfigurationPage {
    Q_OBJECT
public:
    SkinPage(Config& config, AccountSession* session, QWidget* parent = nullptr);
    ~SkinPage() override;

    QString title() override { return QStringLiteral("Skin"); }
    QString description() override { return QStringLiteral("Your skin and capes."); }
    QIcon icon() override { return QIcon(":/res/icons/cog.svg"); }
    // Changes are sent as they are made.
    void apply() override {}
    void load() override {}

    // The game is starting: give the memory back until this page is used again.
    void rest();
    // Someone signed in or out.
    void accountChanged();
    // Starts the engine before the page shows.
    void prepare() { begin(); }

signals:
    void signInRequested();
    void unlockRequested();
    // What the account wears now, for the head beside its name.
    void wornSeen(const QString& uuid, const QImage& skin);

protected:
    void showEvent(QShowEvent* event) override;
    void hideEvent(QHideEvent* event) override;
    bool event(QEvent* event) override;
    void resizeEvent(QResizeEvent* event) override;

private:
    enum class Wear { Nothing, Skin, Cape, TakeOff };
    enum class Need { Nothing, Password, SignIn, Retry };

    void begin();
    void refresh();
    // The saved sign-in was opened, here or anywhere else in the launcher, or it was not.
    void hearSession();
    void tryOn(const LookSkin& skin);
    void tryCape(const QString& id);
    void wornOnly();
    void chooseFile();
    void act();
    void wearNow();
    void say(const QString& text, Need need);
    void placeMessage();

    LookClient* look;
    AccountSession* session;
    QTimer* idle;
    QTimer* arriving;           // looks whether the engine's files are here
    QTimer* hearing;            // runs while the engine has a new token and has not said anything about it yet

    QLabel* name;
    PlayerView* player;
    Crown* crown;
    SegmentSwitch* tabs;        // Skins and Capes
    SegmentSwitch* arms;        // Classic and Slim
    QStackedWidget* lists;
    QPushButton* wear;
    QLabel* capesHint;
    // Over the end of the list, and only while there is something to say.
    QFrame* message;
    QLabel* status;
    QPushButton* action;
    QTimer* messageTimer;
    TileScroll* capeScroll;
    LookTiles* skins;
    LookTiles* capes;

    std::unique_ptr<Skeleton> soon;     // the shapes of skins, capes and player while they load

    // What is being tried on; without it the player shows what the account wears.
    LookSkin skin, opened;
    QString cape;
    bool tryingSkin = false, tryingCape = false;
    bool somebody = false;      // an account is there and nothing has to be typed first
    bool dismissed = false;     // the last result, once it was read or something else is tried on
    bool placed = false;        // the list of capes has been opened at the worn one
    bool renewed = false;       // Minecraft refused the token once; a second time in a row is a real problem
    bool ordered = false;       // a skin or cape was sent and has not been changed yet
    bool resend = false;        // it was refused with the old token and goes out again with the new one
    bool choosing = false;
    QString known;              // the account's name, before Minecraft has answered
    QString problem;            // of the sign-in, before the engine is asked
    Need need = Need::Nothing;
    Wear wearing = Wear::Nothing;   // what the button at the top does now
};

#endif // SKINPAGE_H
