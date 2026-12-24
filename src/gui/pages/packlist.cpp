#include "packlist.h"

#include <QKeyEvent>
#include <QMouseEvent>
#include <QPainter>
#include <QPixmapCache>
#include <QPolygonF>
#include <QScrollBar>
#include <QStyledItemDelegate>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"

using namespace AtwTheme;
using Button = PackRow::Button;

namespace {
constexpr int kRow = 48;
constexpr int kHeader = 27;
constexpr int kPad = 8;
constexpr int kButton = 24;     // height, and width of the square ones
constexpr int kUse = 54;
constexpr int kGap = 4;
constexpr int kEdge = 3;
constexpr int kButtons = 3 * kButton + 2 * kGap;

// Stands in for a pack without an icon: a pixel block in the accent color.
void drawBlock(QPainter& painter, const QRectF& rect) {
    painter.save();
    painter.setPen(Qt::NoPen);
    painter.translate(rect.topLeft());
    painter.scale(rect.width() / 66, rect.height() / 66);
    painter.setBrush(tint(Color::AccentLight));
    painter.drawPolygon(QPolygonF({{33, 6}, {60, 19}, {33, 32}, {6, 19}}));
    painter.setBrush(tint(Color::Accent));
    painter.drawPolygon(QPolygonF({{6, 19}, {33, 32}, {33, 60}, {6, 47}}));
    painter.setBrush(tint(Color::AccentDark));
    painter.drawPolygon(QPolygonF({{33, 32}, {60, 19}, {60, 47}, {33, 60}}));
    painter.restore();
}

void drawIcon(QPainter& painter, const QRect& rect, const PackInfo& pack) {
    QPixmap pixmap;
    if (!pack.icon.isEmpty()) {
        const int side = qRound(rect.width() * painter.device()->devicePixelRatioF());
        const QString key = QStringLiteral("atw-pack:%1:").arg(side) + QString::fromLatin1(pack.identity.toHex());
        if (!QPixmapCache::find(key, &pixmap) && pixmap.loadFromData(pack.icon, "PNG")) {
            if (pixmap.width() > side)
                pixmap = pixmap.scaled(side, side, Qt::IgnoreAspectRatio, Qt::SmoothTransformation);
            QPixmapCache::insert(key, pixmap);
        }
    }
    if (pixmap.isNull()) {
        drawBlock(painter, rect);
        return;
    }
    // Small icons are pixel art and stay sharp when enlarged.
    painter.setRenderHint(QPainter::SmoothPixmapTransform, false);
    painter.drawPixmap(rect, pixmap);
}

void drawArrow(QPainter& painter, const QRectF& face, bool up, const QColor& color) {
    const qreal x = qRound(face.center().x()), y = qRound(face.center().y()) - 4;
    for (int i = 0; i < 4; ++i) {
        const int half = up ? i + 1 : 4 - i;
        painter.fillRect(QRectF(x - half, y + 2 * i, 2 * half, 2), color);
    }
}
}

void PackPaint::text(QPainter& painter, const QRectF& rect, const QString& text, const QColor& normal) {
    const QFontMetricsF metrics(painter.font());
    const QString plain = PackText::plain(text);
    const QString dots = QStringLiteral("...");
    const bool cut = metrics.horizontalAdvance(plain) > rect.width();
    const qreal right = rect.right() - (cut ? metrics.horizontalAdvance(dots) : 0);
    const qreal baseline = rect.top() + (rect.height() + metrics.ascent()) / 2;
    qreal x = rect.left();
    QColor color = normal;
    for (const PackSpan& span : PackText::spans(text)) {
        if (x >= right)
            break;
        QString run = span.text;
        while (!run.isEmpty() && x + metrics.horizontalAdvance(run) > right + 0.5)
            run.chop(1);
        color = span.color < 0 ? normal : QColor(QRgb(span.color));
        painter.setPen(color);
        painter.drawText(QPointF(x, baseline), run);
        if (span.bold)
            painter.drawText(QPointF(x + 1, baseline), run);
        x += metrics.horizontalAdvance(run);
        if (run.size() < span.text.size())
            break;
    }
    if (cut) {
        painter.setPen(color);
        painter.drawText(QPointF(x, baseline), dots);
    }
}

class PackDelegate : public QStyledItemDelegate {
public:
    explicit PackDelegate(PackList* list) : QStyledItemDelegate(list), list(list) {}

    QSize sizeHint(const QStyleOptionViewItem&, const QModelIndex& index) const override {
        return {100, list->packs->row(index.row()).kind == PackRow::Kind::Header ? kHeader : kRow};
    }

    void paint(QPainter* p, const QStyleOptionViewItem& option, const QModelIndex& index) const override {
        const PackRow& row = list->packs->row(index.row());
        const QRect r = option.rect;
        QPainter& painter = *p;
        painter.save();
        painter.setFont(font(16));
        if (row.kind == PackRow::Kind::Header) {
            painter.fillRect(r, QColor(Color::Edge));
            PackPaint::text(painter, QRectF(r).adjusted(kPad, 0, -kPad, 0), row.text, QColor(Color::Label));
            painter.restore();
            return;
        }
        if (row.kind == PackRow::Kind::Hint) {
            PackPaint::text(painter, QRectF(r).adjusted(kPad, 0, -kPad, 0), row.text, QColor(0x7C7C80));
            painter.restore();
            return;
        }
        const bool current = list->previewed ? list->shown() == &row : list->currentIndex() == index && list->hasFocus();
        const bool hovered = list->hot.row == index.row();
        if (current || hovered)
            painter.fillRect(r, QColor(current ? 0x414147 : 0x3A3A3D));
        if (row.active)
            painter.fillRect(QRect(r.left(), r.top(), 3, r.height()), tint(Color::Accent));

        const QRect icon(r.left() + kPad + 2, r.top() + (r.height() - PackList::kIcon) / 2, PackList::kIcon, PackList::kIcon);
        drawIcon(painter, icon, row.pack.info);
        const int left = icon.right() + 1 + 10;
        const int right = r.right() + 1 - kPad - kButtons - 10;
        const bool lone = row.version.isEmpty() && row.note.isEmpty() && row.description.isEmpty();
        PackPaint::text(painter, QRectF(left, lone ? r.top() + (r.height() - 18) / 2 : r.top() + 5, right - left, 18), row.text,
                 QColor(row.usable || row.active ? Color::ActiveText : Color::Label));

        const QFontMetricsF metrics(painter.font());
        qreal x = left;
        const qreal top = r.top() + 25;
        auto part = [&](const QString& text, const QColor& color) {
            if (text.isEmpty() || x > right - 20)
                return;
            PackPaint::text(painter, QRectF(x, top, right - x, 18), text, color);
            x += metrics.horizontalAdvance(PackText::plain(text)) + 10;
        };
        part(row.version, row.warn ? QColor(Color::Warning) : tint(Color::Glow));
        part(row.what, QColor(Color::Value));
        part(row.note, QColor(Color::Label));
        part(row.description, QColor(0x7C7C80));

        if (row.active) {
            if (!row.alone) {
                drawButton(painter, r, index.row(), Button::Up, !row.first);
                drawButton(painter, r, index.row(), Button::Down, !row.last);
            }
            if (row.removable())
                drawButton(painter, r, index.row(), Button::Remove, true);
        } else if (row.usable) {
            drawButton(painter, r, index.row(), Button::Use, true);
        }
        painter.restore();
    }

private:
    void drawButton(QPainter& painter, const QRect& row, int index, Button button, bool enabled) const {
        enabled = enabled && !list->locked;
        const PackList::Spot spot{index, button};
        const bool hovered = enabled && list->hot == spot;
        const qreal depth = hovered && list->pressed == spot ? 2 : 0;
        QRectF face = PackList::buttonRect(row, button);
        face.setHeight(face.height() - kEdge);
        face.translate(0, depth);
        Surface surface = tabSurface();
        surface.top = rgbMix(surface.top, enabled ? (hovered ? 0.12 : 0.06) : 0);
        surface.bottom = rgbMix(surface.bottom, enabled ? (hovered ? 0.10 : 0.04) : 0);
        if (hovered)
            surface.glow.setAlphaF(0.22);
        paintSurface(painter, face, surface, kEdge - depth);
        const QColor color(enabled ? (hovered ? Color::ActiveText : Color::Value) : Color::InactiveText);
        if (button == Button::Use) {
            const QFontMetricsF metrics(painter.font());
            const QString text = QStringLiteral("Use");
            painter.setPen(color);
            painter.drawText(QPointF(face.left() + (face.width() - metrics.horizontalAdvance(text)) / 2,
                                     face.top() + (face.height() + metrics.ascent()) / 2), text);
        } else if (button == Button::Remove) {
            paintGlyph(painter, Glyph::CloseCross, face.adjusted(7, 6, -7, -6), color);
        } else {
            drawArrow(painter, face, button == Button::Up, color);
        }
    }

    static QColor rgbMix(const QColor& color, qreal amount) { return mix(color, Qt::white, amount); }

    PackList* list;
};

// ---- Model -------------------------------------------------------------------

void PackListModel::setRows(QVector<PackRow> next) {
    beginResetModel();
    rows = std::move(next);
    endResetModel();
}

int PackListModel::rowCount(const QModelIndex& parent) const {
    return parent.isValid() ? 0 : int(rows.size());
}

QVariant PackListModel::data(const QModelIndex& index, int role) const {
    if (!index.isValid() || index.row() >= rows.size())
        return {};
    const PackRow& row = rows[index.row()];
    if (role == Qt::ToolTipRole && !row.tip.isEmpty())
        return QStringLiteral("<p style='white-space:pre-wrap'>%1</p>").arg(row.tip.toHtmlEscaped());
    if (role == Qt::DisplayRole || role == Qt::AccessibleTextRole) {
        QString text = PackText::plain(row.text);
        if (row.kind == PackRow::Kind::Pack)
            text += QStringLiteral(", ") + row.version + (row.active ? QStringLiteral(", in use") : QString());
        return text;
    }
    return {};
}

Qt::ItemFlags PackListModel::flags(const QModelIndex& index) const {
    if (!index.isValid() || rows[index.row()].kind != PackRow::Kind::Pack)
        return Qt::NoItemFlags;
    return Qt::ItemIsEnabled | Qt::ItemIsSelectable | Qt::ItemNeverHasChildren;
}

// ---- View --------------------------------------------------------------------

PackList::PackList(PackListModel* model, QWidget* parent) : QListView(parent), packs(model) {
    setModel(model);
    setItemDelegate(new PackDelegate(this));
    setFrameShape(QFrame::NoFrame);
    setSelectionMode(QAbstractItemView::SingleSelection);
    setVerticalScrollMode(QAbstractItemView::ScrollPerPixel);
    setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
    setVerticalScrollBarPolicy(Qt::ScrollBarAlwaysOn);   // rows keep their width
    verticalScrollBar()->setSingleStep(kRow / 2);
    setMouseTracking(true);
    viewport()->setAttribute(Qt::WA_Hover);
}

void PackList::setRows(QVector<PackRow> rows) {
    const QModelIndex current = currentIndex();
    const QString key = current.isValid() ? packs->row(current.row()).pack.info.path : QString();
    const int scroll = verticalScrollBar()->value();
    replacing = true;
    packs->setRows(std::move(rows));
    hot = pressed = {};
    if (!key.isEmpty()) {
        for (int i = 0; i < packs->rowCount(); ++i) {
            if (packs->row(i).kind == PackRow::Kind::Pack && packs->row(i).pack.info.path == key) {
                selectionModel()->setCurrentIndex(packs->index(i), QItemSelectionModel::ClearAndSelect);
                break;
            }
        }
    }
    doItemsLayout();
    verticalScrollBar()->setValue(scroll);
    if (viewport()->underMouse())
        setHot(spotAt(viewport()->mapFromGlobal(QCursor::pos())));
    replacing = false;
    emit shownChanged();
}

void PackList::setLocked(bool value) {
    if (locked == value)
        return;
    locked = value;
    viewport()->update();
}

const PackRow* PackList::shown() const {
    if (currentIndex().isValid() && packs->row(currentIndex().row()).kind == PackRow::Kind::Pack)
        return &packs->row(currentIndex().row());
    for (int i = 0; i < packs->rowCount(); ++i)
        if (packs->row(i).kind == PackRow::Kind::Pack)
            return &packs->row(i);
    return nullptr;
}

void PackList::setPreviewed(bool value) {
    previewed = value;
    viewport()->update();
}

void PackList::currentChanged(const QModelIndex& current, const QModelIndex& previous) {
    QListView::currentChanged(current, previous);
    viewport()->update();
    if (!replacing)
        emit shownChanged();
}

QRect PackList::buttonRect(const QRect& row, Button button) {
    const int right = row.right() + 1 - kPad;
    const int top = row.top() + (row.height() - kButton) / 2;
    switch (button) {
    case Button::Use: return {right - kUse, top, kUse, kButton};
    case Button::Remove: return {right - kButton, top, kButton, kButton};
    case Button::Down: return {right - 2 * kButton - kGap, top, kButton, kButton};
    case Button::Up: return {right - kButtons, top, kButton, kButton};
    case Button::None: break;
    }
    return {};
}

PackList::Spot PackList::spotAt(const QPoint& position) const {
    const QModelIndex index = indexAt(position);
    if (!index.isValid() || packs->row(index.row()).kind != PackRow::Kind::Pack)
        return {};
    const PackRow& row = packs->row(index.row());
    const QRect rect = visualRect(index);
    for (const Button button : {Button::Use, Button::Up, Button::Down, Button::Remove}) {
        const bool shown = button == Button::Use ? !row.active && row.usable
                         : button == Button::Up ? row.active && !row.first
                         : button == Button::Down ? row.active && !row.last : row.removable();
        if (shown && buttonRect(rect, button).contains(position))
            return {index.row(), button};
    }
    return {index.row(), Button::None};
}

void PackList::setHot(const Spot& spot) {
    if (hot == spot)
        return;
    hot = spot;
    viewport()->setCursor(spot.button != Button::None && !locked ? Qt::PointingHandCursor : Qt::ArrowCursor);
    viewport()->update();
}

void PackList::trigger(int index, Button button) {
    if (locked || index < 0 || index >= packs->rowCount())
        return;
    const PackRow row = packs->row(index);   // the rows change while it is handled
    if (button == Button::Use && !row.active && row.usable)
        emit useRequested(row);
    else if (button == Button::Remove && row.removable())
        emit removeRequested(row);
    else if (button == Button::Up && row.active && !row.first)
        emit moveRequested(row, 1);
    else if (button == Button::Down && row.active && !row.last)
        emit moveRequested(row, -1);
}

bool PackList::viewportEvent(QEvent* event) {
    if (event->type() == QEvent::HoverMove || event->type() == QEvent::HoverEnter)
        setHot(spotAt(static_cast<QHoverEvent*>(event)->position().toPoint()));
    else if (event->type() == QEvent::HoverLeave || event->type() == QEvent::Leave)
        setHot({});
    return QListView::viewportEvent(event);
}

void PackList::mousePressEvent(QMouseEvent* event) {
    if (event->button() == Qt::LeftButton) {
        setHot(spotAt(event->position().toPoint()));
        pressed = hot;
        viewport()->update();
    }
    QListView::mousePressEvent(event);
}

void PackList::mouseReleaseEvent(QMouseEvent* event) {
    QListView::mouseReleaseEvent(event);
    if (event->button() != Qt::LeftButton)
        return;
    const Spot spot = spotAt(event->position().toPoint());
    const Spot start = pressed;
    pressed = {};
    viewport()->update();
    if (spot == start && spot.button != Button::None)
        trigger(spot.row, spot.button);
}

void PackList::mouseDoubleClickEvent(QMouseEvent* event) {
    mousePressEvent(event);
    if (hot.row >= 0 && hot.button == Button::None && event->button() == Qt::LeftButton)
        trigger(hot.row, packs->row(hot.row).active ? Button::Remove : Button::Use);
}

void PackList::keyPressEvent(QKeyEvent* event) {
    const int index = currentIndex().row();
    if (index >= 0) {
        const bool active = packs->row(index).active;
        const bool move = event->modifiers() & (Qt::ControlModifier | Qt::AltModifier);
        switch (event->key()) {
        case Qt::Key_Return:
        case Qt::Key_Enter:
        case Qt::Key_Space:
            trigger(index, active ? Button::Remove : Button::Use);
            return;
        case Qt::Key_Up:
        case Qt::Key_Down:
            if (move) {
                trigger(index, event->key() == Qt::Key_Up ? Button::Up : Button::Down);
                return;
            }
            break;
        default:
            break;
        }
    }
    QListView::keyPressEvent(event);
}
