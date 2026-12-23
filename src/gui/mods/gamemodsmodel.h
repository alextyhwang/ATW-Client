//
// The jars in the mods folder of a version other than 1.8.9, each with its picture, what it does
// in plain words and a switch. They are switched on the list the game's own Mods page uses; the next start does the rest.
//

#ifndef ATW_GUI_MODS_GAMEMODSMODEL_H
#define ATW_GUI_MODS_GAMEMODSMODEL_H

#include <QAbstractListModel>
#include <QStyledItemDelegate>

#include "core/mods/gamemods.h"
#include "core/mods/modtexts.h"

class GameModsModel : public QAbstractListModel {
    Q_OBJECT
public:
    using QAbstractListModel::QAbstractListModel;

    enum { AboutRole = Qt::UserRole };  // the line below the name

    // Reads the folder of this version again.
    void show(const GameVersions::Version& version, const QString& folder);

    // What the mod in this row does: our words, else those in its own file.
    ModTexts::Text text(int row) const;

    int rowCount(const QModelIndex& parent = {}) const override;
    QVariant data(const QModelIndex& index, int role) const override;
    bool setData(const QModelIndex& index, const QVariant& value, int role) override;
    Qt::ItemFlags flags(const QModelIndex& index) const override;

signals:
    // With what went wrong, or nothing.
    void changed(const QString& problem);

private:
    GameVersions::Version version;
    QString folder;
    QVector<Atw::Core::GameMods::Entry> mods;
};

// Draws a row the way the Mods tab shows ATW's own mods.
class GameModRow : public QStyledItemDelegate {
public:
    static constexpr int kHeight = 52;

    using QStyledItemDelegate::QStyledItemDelegate;

    // Whether a point is on or near the switch of the row that fills this rectangle.
    static bool onSwitch(const QRect& row, const QPoint& point);

    void paint(QPainter* painter, const QStyleOptionViewItem& option, const QModelIndex& index) const override;
    bool editorEvent(QEvent* event, QAbstractItemModel* model, const QStyleOptionViewItem& option, const QModelIndex& index) override;
};

#endif // ATW_GUI_MODS_GAMEMODSMODEL_H
