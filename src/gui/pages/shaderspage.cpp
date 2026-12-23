#include "shaderspage.h"

#include <QDesktopServices>
#include <QDir>
#include <QHBoxLayout>
#include <QLabel>
#include <QPushButton>
#include <QScrollArea>
#include <QShowEvent>
#include <QTimer>
#include <QUrl>
#include <QVBoxLayout>

#include "core/packs/packselection.h"
#include "core/versions/gameversions.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/segmentswitch.h"
#include "gui/widgets/shadertiles.h"
#include "gui/widgets/widgetutils.h"
#include "util/fs.h"

ShadersPage::ShadersPage(Config& config, QWidget* parent) : ConfigurationPage(config, parent) {
    connect(&desk, &ShaderDesk::changed, this, &ShadersPage::refresh);
    connect(&desk, &ShaderDesk::load, this, [this](const QString& pack, bool) {
        problem.clear();
        desk.place().use(pack, &problem);
    });
    connect(&desk, &ShaderDesk::rendererWanted, this, [this](const QString& name) { desk.place().setRenderer(name); });

    heading = WidgetUtils::rowLabel(QStringLiteral("Shaders"), 30);
    levels = new SegmentSwitch(ShaderDesk::levelNames());
    levels->setAccessibleName(QStringLiteral("Quality"));
    levels->setToolTip(QStringLiteral("Lower is faster"));
    connect(levels, &SegmentSwitch::picked, &desk, &ShaderDesk::setLevel);
    QHBoxLayout* header = new QHBoxLayout();
    header->setContentsMargins(0, 0, 0, 0);
    header->addWidget(heading);
    header->addStretch();
    header->addWidget(levels);

    asking = new QWidget();
    asking->setObjectName(QStringLiteral("shaderQuestion"));
    asking->setStyleSheet(QStringLiteral("QWidget#shaderQuestion { background-color: #1B1B1E; }"));
    question = new QLabel();
    question->setObjectName(QStringLiteral("setupStatus"));
    question->setWordWrap(true);
    answer = new QPushButton();
    answer->setObjectName(QStringLiteral("primary"));
    answer->setCursor(Qt::PointingHandCursor);
    connect(answer, &QPushButton::clicked, this, [this]() {
        const ShaderOffer offer = desk.offer();
        desk.take(offer.action, offer.level);
    });
    QHBoxLayout* asked = new QHBoxLayout(asking);
    asked->setContentsMargins(10, 6, 6, 6);
    asked->addWidget(question, 1);
    asked->addWidget(answer);

    tiles = new ShaderTiles();
    connect(tiles, &ShaderTiles::picked, &desk, &ShaderDesk::use);
    QScrollArea* scroll = new QScrollArea();
    scroll->setObjectName(QStringLiteral("pageScroll"));
    scroll->setFrameShape(QFrame::NoFrame);
    scroll->setWidgetResizable(true);
    scroll->setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
    scroll->setVerticalScrollBarPolicy(Qt::ScrollBarAlwaysOn);     // the tiles keep their width
    scroll->setMinimumHeight(150);
    QWidget* inside = new QWidget();
    QVBoxLayout* margin = new QVBoxLayout(inside);
    margin->setContentsMargins(0, 0, 8, 0);
    margin->addWidget(tiles);
    margin->addStretch();
    scroll->setWidget(inside);
    scroll->viewport()->setAutoFillBackground(false);
    inside->setAutoFillBackground(false);
    connect(tiles, &ShaderTiles::focused, scroll, [scroll](const QRect& row) { scroll->ensureVisible(row.center().x(), row.center().y(), 0, row.height() / 2 + 8); });

    status = new QLabel();
    status->setObjectName(QStringLiteral("setupStatus"));
    status->setWordWrap(true);
    openFolder = new QPushButton(QStringLiteral("Open Folder"));
    openFolder->setCursor(Qt::PointingHandCursor);
    connect(openFolder, &QPushButton::clicked, this, [this]() {
        QDir().mkpath(desk.place().folder());
        QDesktopServices::openUrl(QUrl::fromLocalFile(desk.place().folder()));
    });
    QHBoxLayout* footer = new QHBoxLayout();
    footer->setContentsMargins(0, 0, 0, 0);
    footer->addWidget(status, 1);
    footer->addWidget(openFolder);

    QVBoxLayout* layout = new QVBoxLayout(this);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->setSpacing(8);
    layout->addLayout(header);
    layout->addWidget(asking);
    layout->addWidget(scroll, 1);
    layout->addLayout(footer);

    gameTimer = new QTimer(this);
    gameTimer->setInterval(2000);
    connect(gameTimer, &QTimer::timeout, this, &ShadersPage::checkGame);
}

void ShadersPage::showEvent(QShowEvent* event) {
    ConfigurationPage::showEvent(event);
    if (event->spontaneous())
        return;
    running = PackSelection::gameRunning(FS::getPackageRoot());
    gameTimer->start();
    look();
}

void ShadersPage::hideEvent(QHideEvent* event) {
    ConfigurationPage::hideEvent(event);
    if (!event->spontaneous())
        gameTimer->stop();
}

bool ShadersPage::event(QEvent* event) {
    // Back from Explorer or the browser: there may be new packs.
    if (event->type() == QEvent::WindowActivate && isVisible() && !desk.busy())
        look();
    return ConfigurationPage::event(event);
}

void ShadersPage::look() {
    problem.clear();
    const GameVersions::Version& version = GameVersions::find(config.gameVersion);
    const ShaderFiles files(version.id, GameVersions::gameDirectory(config, version));
    heading->setText(QStringLiteral("Shaders for ") + version.id);
    desk.open(version.id, files.gameDir(), files.renderer(), files.active(), false);
}

void ShadersPage::checkGame() {
    const bool now = PackSelection::gameRunning(FS::getPackageRoot());
    if (now == running)
        return;
    running = now;
    if (!desk.busy())
        look();     // the game may have changed it
}

void ShadersPage::refresh() {
    tiles->setRows(desk.rows());
    tiles->setLocked(running);
    levels->setVisible(desk.hasLevels());
    levels->setEnabled(!running);
    levels->setCurrent(qMax(0, desk.level()));
    const ShaderOffer offer = desk.offer();
    asking->setVisible(!offer.button.isEmpty() && !running);
    question->setText(offer.text);
    answer->setText(offer.button);
    status->setText(running ? QStringLiteral("Change shaders in the game while it runs.") : !problem.isEmpty() ? problem : desk.status());
}
