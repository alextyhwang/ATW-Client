//
// The first start, shown in the launcher's frame: color, what is taken over from other launchers, sign-in, versions,
// resource packs, ready. A page that has nothing to offer is left out. "Import from Minecraft or Lunar" in the Game tab
// shows the import page alone. Developers: docs/ONBOARDING.md.
//

#ifndef ATW_GUI_SETUPVIEW_H
#define ATW_GUI_SETUPVIEW_H

#include <QHash>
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
class LaunchButton;
class PackCard;
class QHBoxLayout;
class QLabel;
class QPushButton;
class QScrollArea;
class QStackedWidget;
class QVBoxLayout;
class SegmentSwitch;
class StepBlocks;
class VersionCard;
class VersionStore;

class SetupView : public QWidget {
    Q_OBJECT
public:
    enum class Mode { FirstStart, ImportOnly };
    SetupView(Mode mode, Config& config, AccountPlate* account, VersionStore* versions, QWidget* parent = nullptr);
    ~SetupView() override;

signals:
    void finished();
    void launchRequested();
    void saveFailed();
    // The version the player is going to start with.
    void versionPicked(const QString& version);
    void message(const QString& text, bool error);

protected:
    void keyPressEvent(QKeyEvent* event) override;

private:
    enum Page { Color, Takeover, SignIn, Versions, Packs, Ready, Pages };

    struct Sheet {
        QWidget* page = nullptr;
        QLabel *title = nullptr, *body = nullptr;
        QVBoxLayout* content = nullptr;
        StepBlocks* blocks = nullptr;
        QPushButton *back = nullptr, *skip = nullptr, *next = nullptr;
    };

    // A page with a heading, room for its content and the buttons below. A large one has the big ATW tile above it.
    Sheet& sheet(Page page, bool large, const QString& title, const QString& body, const QString& skip, const QString& next);
    void buildColor();
    void buildTakeover();
    void buildSignIn();
    void buildVersions();
    void buildPacks();
    void buildReady();

    // The pages there are now, in order.
    QVector<Page> plan() const;
    void show(Page page);
    void go(int by);
    void refreshTiles();

    void foundAll(const FoundGames::Found& result);
    void fillTakeover();
    void takeOver();

    void fillVersions();
    void tellSize();
    void startDownloads();
    void tellDownloads();

    void fillPacks();
    void showPacks(const QString& version);
    void takePacks();
    void usePack(const QString& version, const QString& fileName);

    void fillReady();

    const Mode mode;
    Config& config;
    AccountPlate* const account;
    VersionStore* const versions;
    Sheet sheets[Pages];
    QStackedWidget* pages;
    QVector<QLabel*> tiles;
    Page current = Color;

    // What is on this computer already.
    bool searched = false, waiting = false, imported = false, asked = false;
    FoundGames::Found found;
    Importer* importer;
    Import::Places places;
    QHBoxLayout* badges = nullptr;
    ImportRow *optionsRow = nullptr, *serversRow = nullptr, *packsRow = nullptr, *lunarRow = nullptr, *worldsRow = nullptr;

    QVector<VersionCard*> cards;
    QStringList picked;                 // versions to play, the first one to start with
    QLabel* sizeLabel = nullptr;

    // Packs, for each picked version: the player's own that fit and Modrinth's.
    PackShop* shop;
    PackScanner scanner;
    PackCatalog own;
    QHash<QString, QVector<PackOffer>> offers;
    QSet<QString> asking;
    QHash<QString, QStringList> chosen; // version to paths of own packs and ids of Modrinth's
    QHash<QString, PackCard*> packCards;
    QHash<QString, QPixmap> pictures;
    QString packVersion;
    QWidget* packSwitchRow = nullptr;
    SegmentSwitch* packSwitch = nullptr;
    QScrollArea* packScroll = nullptr;

    QVector<DownloadBar*> bars;
    LaunchButton* launch = nullptr;
    QVBoxLayout* summary = nullptr;
    QString worldWords;
    QStringList arriving;               // packs that are being downloaded, by version and id
};

#endif // ATW_GUI_SETUPVIEW_H
