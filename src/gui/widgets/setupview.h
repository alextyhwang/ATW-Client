//
// The first start, shown in the launcher's frame: color, what comes over from other launchers, versions, sign-in, skin and
// cape, resource packs. Then the launcher itself is there. A page that has nothing to offer is left out. "Import from
// Minecraft or Lunar" in the Game tab shows that page alone. The heading, the card and the buttons are the same for all pages,
// so only what is in the card changes. Downloads begin with the first page and one line at the top of the card shows them;
// no page waits for them. Developers: docs/ONBOARDING.md.
//

#ifndef ATW_GUI_SETUPVIEW_H
#define ATW_GUI_SETUPVIEW_H

#include <QHash>
#include <QImage>
#include <QSet>
#include <QVector>
#include <QWidget>

#include "core/onboard/foundgames.h"
#include "core/onboard/importer.h"
#include "core/onboard/packshop.h"
#include "core/packs/packscanner.h"

class AccountPlate;
class Config;
class DownloadBar;
class ImportRow;
class PackCard;
class PasswordPanel;
class ProgramLogo;
class Passage;
class SetupHeader;
class SignInPanel;
class SkinPage;
class QHBoxLayout;
class QLabel;
class QPushButton;
class QScrollArea;
class QStackedWidget;
class QThread;
class QVBoxLayout;
class SegmentSwitch;
class StepBlocks;
class CardSurface;
class VersionCard;
class VersionStore;

class SetupView : public QWidget {
    Q_OBJECT
public:
    enum class Mode { FirstStart, ImportOnly };
    SetupView(Mode mode, Config& config, AccountPlate* account, VersionStore* versions, QWidget* parent = nullptr);
    ~SetupView() override;

    // Something the game needs is still on its way: the import, or packs. The launcher keeps this view until idle().
    bool settling() const { return importer->settling() || !arriving.isEmpty(); }
    bool working() const { return settling() || importer->copying(); }
    // Where the setup is in a window that is wider than it needs.
    QRect column() const;

signals:
    void finished();
    // settling() or working() may be over.
    void settled();
    void saveFailed();
    // The version the player is going to start with.
    void versionPicked(const QString& version);
    void message(const QString& text, bool error);

protected:
    void keyPressEvent(QKeyEvent* event) override;
    void resizeEvent(QResizeEvent* event) override;

private:
    enum Page { Color, Takeover, Versions, SignIn, Skin, Packs, Pages };

    // Makes the page and returns where its content goes.
    QVBoxLayout* sheet(Page page);
    void buildColor();
    void buildTakeover();
    void buildVersions();
    void buildSignIn();
    void buildSkin();
    void buildPacks();

    // The pages there are now, in order.
    QVector<Page> plan() const;
    void show(Page page);
    void go(int by);
    void next();
    void later();
    // Heading and buttons of the page that shows.
    void tell(const QString& title, const QString& body, const QString& skip, const QString& next);

    void foundAll(const FoundGames::Found& result);
    void fillTakeover();
    void takeOver();

    void fillVersions();
    void tellSize();
    void takeVersions();
    // Asks for every version that is certain by now, and for nothing twice.
    void fetch();
    void tellDownloads();
    void askOffers();

    void fillPacks();
    void showPacks(const QString& version);
    // The list of another version, or the same one with something new in it.
    void changePacks(const QString& version);
    void takePacks();
    void usePack(const QString& version, const QString& fileName);

    const Mode mode;
    Config& config;
    AccountPlate* const account;
    VersionStore* const versions;
    QWidget* sheets[Pages] = {};
    QStackedWidget* pages;
    QWidget *stage, *foot;              // the line of the download with the page below it, and the buttons
    Passage *turn, *footTurn;
    SetupHeader* header;
    StepBlocks* blocks;
    QPushButton *backButton, *skipButton, *nextButton;
    Page current = Color;

    // What is on this computer already.
    bool searched = false, waiting = false, imported = false, asked = false;
    FoundGames::Found found;
    Importer* importer;
    Import::Places places;
    QHash<int, QImage> logos;           // by FoundGames::Kind
    bool choosing = false;              // the list to leave single things out
    QWidget *calm = nullptr, *choice = nullptr;
    QHBoxLayout* badges = nullptr;
    QVector<ProgramLogo*> logoCards;    // what is in it
    QLabel* what = nullptr;
    QPushButton *bring = nullptr, *choose = nullptr;
    ImportRow *optionsRow = nullptr, *serversRow = nullptr, *packsRow = nullptr, *lunarRow = nullptr, *worldsRow = nullptr;

    // The sign-in page: a password for somebody who brought the sign-in along (welcome), or Microsoft.
    bool unlocks() const;
    bool wantsSignIn() const;
    void fillSignIn();
    PasswordPanel* welcome = nullptr;
    QWidget *welcomeBox = nullptr, *microsoft = nullptr;
    bool another = false;               // "Use another account" instead of the password
    SignInPanel* signIn = nullptr;
    bool signedInHere = false;          // the page was shown
    QWidget* buyRow = nullptr;

    QVector<VersionCard*> cards;
    QStringList picked;                 // versions to play, the first one to start with
    bool decided = false;               // the player has seen them and gone on
    QLabel* sizeLabel = nullptr;

    SkinPage* skin = nullptr;

    // Packs, for each picked version: the player's own that fit and Modrinth's.
    PackShop* const shop;
    QThread* const shopThread;          // where it lives
    PackScanner scanner;
    PackCatalog own;
    QHash<QString, QVector<PackOffer>> offers;
    QSet<QString> asking;
    QHash<QString, QStringList> chosen; // version to paths of own packs and ids of Modrinth's
    QHash<QString, QStringList> inUse;  // the same, before the player changed anything
    QHash<QString, PackCard*> packCards;
    QHash<QString, QPixmap> pictures;
    QString packVersion;
    QWidget* packSwitchRow = nullptr;
    SegmentSwitch* packSwitch = nullptr;
    QScrollArea* packScroll = nullptr;
    Passage* packTurn = nullptr;
    QStringList packTabs;               // the versions the page was opened for

    DownloadBar* bar = nullptr;
    QStringList arriving;               // packs that are being downloaded, by version and id
};

#endif // ATW_GUI_SETUPVIEW_H
