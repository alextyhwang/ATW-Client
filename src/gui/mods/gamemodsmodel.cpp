#include "gamemodsmodel.h"

#include <QApplication>
#include <QHash>
#include <QMouseEvent>
#include <QPainter>
#include <QPixmap>

#include "gui/style/atwtheme.h"
#include "gui/widgets/pixeltoggle.h"

using namespace Atw::Core;

namespace {
constexpr int kIcon = 48, kEdge = 4, kGap = 12;     // the 24 px sprites, doubled

// Names and lines for the mods we ship. The game's Mods page has the same.
ModTexts::Text words(const QString& id) {
    return ModTexts::find(ModTexts::Group::Fabric, id, false);
}

QPixmap icon(const QString& id) {
    static QHash<QString, QPixmap> kept;
    if (!kept.contains(id)) {
        const QPixmap own = words(id).name.isEmpty() ? QPixmap() : QPixmap(QStringLiteral(":/res/mod-icons/%1.png").arg(id));
        kept[id] = own.isNull() ? QPixmap(QStringLiteral(":/res/mod-icons/missing.png")) : own;
    }
    return kept[id];
}

QString nameOf(const GameMods::Entry& mod) {
    const QString name = words(mod.id).name;
    return name.isEmpty() ? mod.name : name;
}

QString aboutOf(const GameMods::Entry& mod) {
    const QString line = words(mod.id).line;
    return line.isEmpty() ? QStringLiteral("Added by you") : line;
}

QRect switchIn(const QRect& row) {
    using namespace AtwTheme::Metrics;
    return QRect(row.right() + 1 - kEdge - ToggleWidth, row.top() + (row.height() - ToggleHeight) / 2, ToggleWidth, ToggleHeight);
}
}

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
            return nameOf(mod);
        case AboutRole:
            return aboutOf(mod);
        case Qt::AccessibleTextRole:
            return nameOf(mod) + QStringLiteral(". ") + aboutOf(mod);
        case Qt::DecorationRole:
            return icon(mod.id);
        case Qt::ToolTipRole:
            return mod.present ? mod.file : mod.on ? QStringLiteral("Downloads at the next start") : QStringLiteral("Not downloaded while it is off");
        case Qt::CheckStateRole:
            return mod.on ? Qt::Checked : Qt::Unchecked;
    }
    return {};
}

ModTexts::Text GameModsModel::text(int row) const {
    const GameMods::Entry& mod = mods[row];
    ModTexts::Text text = words(mod.id);
    if (!text.name.isEmpty())
        return text;
    const QString own = GameMods::description(folder, mod.file);
    return {mod.name, QStringLiteral("Added by you"), {{QStringLiteral("What it does"), own.isEmpty() ? QStringLiteral("Its author wrote no description.") : own}}, {}};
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
    emit changed(done ? QString() : QStringLiteral("Couldn't switch %1. Check that the ATW folder is writable.").arg(nameOf(mod)));
    return done;
}

Qt::ItemFlags GameModsModel::flags(const QModelIndex& index) const {
    return QAbstractListModel::flags(index) | Qt::ItemIsUserCheckable;
}

void GameModRow::paint(QPainter* painter, const QStyleOptionViewItem& given, const QModelIndex& index) const {
    QStyleOptionViewItem option = given;
    initStyleOption(&option, index);
    option.text.clear();
    option.icon = QIcon();
    option.features &= ~(QStyleOptionViewItem::HasDisplay | QStyleOptionViewItem::HasDecoration | QStyleOptionViewItem::HasCheckIndicator);
    const QStyle* style = option.widget ? option.widget->style() : QApplication::style();
    style->drawControl(QStyle::CE_ItemViewItem, &option, painter, option.widget);

    const QRect row = option.rect, toggle = switchIn(row);
    const bool on = index.data(Qt::CheckStateRole).toInt() == Qt::Checked, selected = option.state & QStyle::State_Selected;
    painter->save();
    painter->drawPixmap(row.left() + kEdge, row.top() + (row.height() - kIcon) / 2, kIcon, kIcon, index.data(Qt::DecorationRole).value<QPixmap>());
    const int left = row.left() + kEdge + kIcon + kGap, room = toggle.left() - kGap - left;
    QFont name = option.font, line = option.font;
    name.setPixelSize(18);
    line.setPixelSize(16);
    const auto write = [&](const QFont& font, const QColor& color, int top, int role) {
        painter->setFont(font);
        painter->setPen(color);
        painter->drawText(QRect(left, top, room, 20), Qt::AlignLeft | Qt::AlignVCenter, QFontMetrics(font).elidedText(index.data(role).toString(), Qt::ElideRight, room));
    };
    const int top = row.top() + (row.height() - 42) / 2 + 1;
    write(name, QColor(0xE7, 0xED, 0xF9), top, Qt::DisplayRole);
    write(line, selected ? QColor(0xC9, 0xD3, 0xE8) : QColor(0x92, 0x92, 0x92), top + 21, GameModsModel::AboutRole);
    PixelToggle::draw(*painter, toggle.topLeft(), on ? 1 : 0, option.state & QStyle::State_MouseOver, false, true);
    painter->restore();
}

bool GameModRow::onSwitch(const QRect& row, const QPoint& point) {
    return switchIn(row).adjusted(-kGap, -kGap, kEdge, kGap).contains(point);
}

bool GameModRow::editorEvent(QEvent* event, QAbstractItemModel* model, const QStyleOptionViewItem& option, const QModelIndex& index) {
    switch (event->type()) {
        case QEvent::MouseButtonPress:
        case QEvent::MouseButtonDblClick:
        case QEvent::MouseButtonRelease: {
            const QMouseEvent* mouse = static_cast<QMouseEvent*>(event);
            if (mouse->button() != Qt::LeftButton || !onSwitch(option.rect, mouse->position().toPoint()))
                return false;   // a click beside the switch opens the page of the mod
            if (event->type() == QEvent::MouseButtonRelease)
                return model->setData(index, index.data(Qt::CheckStateRole).toInt() == Qt::Checked ? Qt::Unchecked : Qt::Checked, Qt::CheckStateRole);
            return true;
        }
        default:
            return QStyledItemDelegate::editorEvent(event, model, option, index);   // the space bar
    }
}
