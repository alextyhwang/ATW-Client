//
// The jars in the mods folder of a version other than 1.8.9, with a check box each. They are
// switched on the list the game's own Mods page uses; the next start does the rest.
//

#ifndef ATW_GUI_MODS_GAMEMODSMODEL_H
#define ATW_GUI_MODS_GAMEMODSMODEL_H

#include <QAbstractListModel>

#include "core/mods/gamemods.h"

class GameModsModel : public QAbstractListModel {
    Q_OBJECT
public:
    using QAbstractListModel::QAbstractListModel;

    // Reads the folder of this version again.
    void show(const GameVersions::Version& version, const QString& folder);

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

#endif // ATW_GUI_MODS_GAMEMODSMODEL_H
