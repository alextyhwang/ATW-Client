//
// The mods the player added, with a check box each.
//

#ifndef LUNAR_CLIENT_QT_MODSMODEL_H
#define LUNAR_CLIENT_QT_MODSMODEL_H

#include "core/mods/weavemods.h"

#include <QAbstractListModel>

class ModsModel : public QAbstractListModel {
Q_OBJECT
public:
    using QAbstractListModel::QAbstractListModel;

    void setMods(const QList<Mod>& mods);

    int rowCount(const QModelIndex& parent = {}) const override;
    QVariant data(const QModelIndex& index, int role) const override;
    bool setData(const QModelIndex& index, const QVariant& value, int role) override;
    Qt::ItemFlags flags(const QModelIndex& index) const override;
    bool removeRows(int row, int count, const QModelIndex& parent = {}) override;

signals:
    // The files changed, or could not be changed (then with a message).
    void changed(const QString& problem);

private:
    QList<Mod> mods;
};

#endif //LUNAR_CLIENT_QT_MODSMODEL_H
