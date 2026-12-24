//
// Picks the Minecraft version. It opens from the strip in LAUNCH and takes the place of the tabs
// and their card: one tile for each big version, its smaller ones as chips below, and at the bottom
// what picking it means (here already, or a download).
//

#ifndef ATW_GUI_VERSIONPANEL_H
#define ATW_GUI_VERSIONPANEL_H

#include <QFrame>
#include <QHash>
#include <QImage>
#include <QVector>

#include <functional>

#include "core/versions/versiongroups.h"

class QGridLayout;
class QLabel;
class QPainter;
class QPushButton;
class QScrollArea;
class VersionChip;
class VersionStore;
class VersionTile;

class VersionPanel : public QFrame {
Q_OBJECT
public:
    VersionPanel(VersionStore* store, QWidget* parent = nullptr);

    void setCurrent(const QString& version);

    // Reads the picture of a version (core/look/scenes.h) on another thread and hands it over on this one, unless the receiver is gone.
    static void readScene(const QString& file, QObject* receiver, std::function<void(const QImage&)> done);
    // The arrow onto a tray for a version that is not here, 16 x 14.
    static void paintDownload(QPainter& painter, const QPointF& at, const QColor& color);
    // "820 MB", or nothing while it is unknown.
    static QString size(qint64 bytes);

signals:
    void picked(const QString& version);
    void closed();

protected:
    void showEvent(QShowEvent* event) override;

private:
    // The version a click on the group picks: one that is here, the last chosen first. Without any, the last chosen or the newest.
    QString best(const GameVersions::Group& group) const;
    void showChips();
    // Reads the picture on another thread the first time.
    void showScene(VersionTile* tile, const QString& file);
    void refresh();

    VersionStore* store;
    QVector<GameVersions::Group> groups;
    QVector<VersionTile*> tiles;
    QVector<VersionChip*> chips;
    QHash<QString, QString> chosen;     // group to version, while the launcher is open
    QHash<QString, QImage> scenes;      // by file
    QString current;
    QScrollArea* scroll;
    QWidget* chipBox;
    QGridLayout* chipGrid;
    QLabel* about;
    QPushButton* action;                // Cancel or Remove
    bool sure = false;                  // Remove was pressed once
};

#endif // ATW_GUI_VERSIONPANEL_H
