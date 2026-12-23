#include "modsmodel.h"

#include <QFileInfo>

using namespace Atw::Core;

void ModsModel::setMods(const QList<Mod>& current) {
    if (mods == current)
        return;
    beginResetModel();
    mods = current;
    endResetModel();
}

int ModsModel::rowCount(const QModelIndex& parent) const {
    return parent.isValid() ? 0 : int(mods.size());
}

QVariant ModsModel::data(const QModelIndex& index, int role) const {
    const Mod& mod = mods[index.row()];
    switch (role) {
        case Qt::DisplayRole:
            return mod.id.isEmpty() ? mod.name + QStringLiteral(" (damaged or not a mod)") : mod.name;
        case Qt::ToolTipRole:
            return QFileInfo(mod.path).fileName();
        case Qt::CheckStateRole:
            return mod.enabled ? Qt::Checked : Qt::Unchecked;
    }
    return {};
}

bool ModsModel::setData(const QModelIndex& index, const QVariant& value, int role) {
    if (role != Qt::CheckStateRole)
        return false;
    const Mod mod = mods[index.row()];
    const bool done = WeaveMods::setEnabled(mod, value.toInt() == Qt::Checked);
    emit changed(done ? QString() : QStringLiteral("Couldn't switch %1. Close the game and try again.").arg(mod.name));
    return done;
}

Qt::ItemFlags ModsModel::flags(const QModelIndex& index) const {
    return QAbstractListModel::flags(index) | Qt::ItemIsUserCheckable;
}

bool ModsModel::removeRows(int row, int count, const QModelIndex&) {
    QString problem;
    for (const Mod& mod : mods.mid(row, count)) {
        if (!WeaveMods::remove(mod))
            problem = QStringLiteral("Couldn't remove %1. Close the game and try again.").arg(mod.name);
    }
    emit changed(problem);
    return problem.isEmpty();
}
