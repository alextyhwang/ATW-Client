#include "gamemodsmodel.h"

using namespace Atw::Core;

void GameModsModel::show(const GameVersions::Version& current, const QString& path) {
    version = current;
    folder = path;
    const QVector<GameMods::Entry> found = GameMods::list(version, folder);
    if (mods == found)
        return;
    beginResetModel();
    mods = found;
    endResetModel();
}

int GameModsModel::rowCount(const QModelIndex& parent) const {
    return parent.isValid() ? 0 : int(mods.size());
}

QVariant GameModsModel::data(const QModelIndex& index, int role) const {
    const GameMods::Entry& mod = mods[index.row()];
    switch (role) {
        case Qt::DisplayRole:
            return mod.speed ? mod.name : mod.name + QStringLiteral(" (added by you)");
        case Qt::ToolTipRole:
            return mod.present ? mod.file : mod.on ? QStringLiteral("Downloads at the next start") : QStringLiteral("Not downloaded while it is off");
        case Qt::CheckStateRole:
            return mod.on ? Qt::Checked : Qt::Unchecked;
    }
    return {};
}

bool GameModsModel::setData(const QModelIndex& index, const QVariant& value, int role) {
    if (role != Qt::CheckStateRole)
        return false;
    GameMods::Entry& mod = mods[index.row()];
    const bool on = value.toInt() == Qt::Checked;
    const bool done = GameMods::setEnabled(version, folder, mod.file, on);
    if (done) {
        mod.on = on;
        emit dataChanged(index, index);
    }
    emit changed(done ? QString() : QStringLiteral("Couldn't switch %1. Check that the ATW folder is writable.").arg(mod.name));
    return done;
}

Qt::ItemFlags GameModsModel::flags(const QModelIndex& index) const {
    return QAbstractListModel::flags(index) | Qt::ItemIsUserCheckable;
}
