//
// Packs tab: every resource pack on this computer, and which ones the game uses. A switch shows the shaders in the
// same list; looking at them and trying them out is the game's part (ShadersPage in ATW Rebrand).
//

#ifndef PACKSPAGE_H
#define PACKSPAGE_H

#include <QElapsedTimer>

#include "configurationpage.h"
#include "core/packs/packbook.h"
#include "core/shaders/shaderdesk.h"
#include "gui/pages/packlist.h"
#include "gui/widgets/skeleton.h"

class QLabel;
class QLineEdit;
class QPushButton;
class QTimer;
class SegmentSwitch;

class PacksPage : public ConfigurationPage {
    Q_OBJECT
public:
    explicit PacksPage(Config& config, QWidget* parent = nullptr);

    QString title() override { return QStringLiteral("Packs"); }
    QString description() override { return QStringLiteral("Resource packs."); }
    QIcon icon() override { return QIcon(":/res/icons/cog.svg"); }
    // Choices are saved as they are made.
    void apply() override {}
    void load() override {}

protected:
    void showEvent(QShowEvent* event) override;
    void hideEvent(QHideEvent* event) override;
    void dragEnterEvent(QDragEnterEvent* event) override;
    void dragLeaveEvent(QDragLeaveEvent* event) override;
    void dropEvent(QDropEvent* event) override;
    bool event(QEvent* event) override;

private:
    QString gameDir() const;
    void scan();
    void checkGame();
    void showRows();
    void use(const PackRow& row);
    // Files and folders the player chose or dropped: into the game's folder and in use.
    void addFiles(const QStringList& paths);
    // Changes the list as it is on disk now, so nothing the game saved is lost.
    void change(const std::function<void(PackSelection::Choice&)>& edit);
    void setProblem(const QString& problem);
    void updateStatus();
    bool shaders() const;
    void lookAtShaders();

    PackList* list;
    QLineEdit* search;
    QLabel* status;
    QPushButton* add;
    SegmentSwitch* kind;
    QTimer* gameTimer;

    ShaderDesk desk;
    PackScanner scanner;
    Skeleton soon{[this]() { showRows(); }};    // the shapes of packs while they are looked for the first time
    PackBook book;
    PackCatalog next;           // a repeated scan, shown once it is complete
    QElapsedTimer sinceScan;
    QString problem;
    bool scanning = false;
    bool running = false;
    bool adding = false;
};

#endif // PACKSPAGE_H
