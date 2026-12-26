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
#include "gui/widgets/skeleton.h"
#include "core/look/scenes.h"
#include "core/shaders/shaderdesk.h"

using namespace AtwTheme;
using Button = PackRow::Button;

namespace {
constexpr int kRow = 48;
constexpr int kShaderRow = 88;     // Off and three of them fit without scrolling
constexpr int kPicture = 150, kPictureHigh = 84, kLevel = 72;
constexpr int kHeader = 27;
constexpr int kPad = 8;
constexpr int kButton = 24;     // height, and width of the square ones
constexpr int kUse = 54;
constexpr int kGap = 4;
constexpr int kEdge = 3;
constexpr QRgb kPiece = 0x3E3E41, kPieceName = 0x46464A;     // of the shapes
constexpr int kButtons = 3 * kButton + 2 * kGap;

// Draws one line, following color codes, cut with "..." (the font has no ellipsis). A name is bold; bold letters are no wider than others.
void drawText(QPainter& painter, const QRectF& rect, const QString& text, const QColor& normal, bool name = false) {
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
        painter.setFont(font(kTextSize, name));
        painter.drawText(QPointF(x, baseline), run);
        x += metrics.horizontalAdvance(run);
        if (run.size() < span.text.size())
            break;
    }
    if (cut) {
        painter.setPen(color);
        painter.drawText(QPointF(x, baseline), dots);
    }
    painter.setFont(font());
}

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

// The card's picture in the middle of its rectangle, read once.
void drawPicture(QPainter& painter, const QRect& rect, const QString& look) {
    const qreal ratio = painter.device()->devicePixelRatioF();
    const QSize size = (QSizeF(rect.size()) * ratio).toSize();
    const QString key = QStringLiteral("atw-look:%1:%2").arg(look).arg(size.width());
    QPixmap picture;
    if (!QPixmapCache::find(key, &picture)) {
        if (!picture.load(Scenes::shaders() + QLatin1Char('/') + look + QStringLiteral("-card.jpg")))
            return painter.fillRect(rect, QColor(kPiece));
        picture = picture.scaled(size, Qt::KeepAspectRatioByExpanding, Qt::SmoothTransformation);
        picture = picture.copy((picture.width() - size.width()) / 2, (picture.height() - size.height()) / 2, size.width(), size.height());
        QPixmapCache::insert(key, picture);
    }
    painter.drawPixmap(rect, picture);
}

void drawArrow(QPainter& painter, const QRectF& face, bool up, const QColor& color) {
    const qreal x = qRound(face.center().x()), y = qRound(face.center().y()) - 4;
    for (int i = 0; i < 4; ++i) {
        const int half = up ? i + 1 : 4 - i;
        painter.fillRect(QRectF(x - half, y + 2 * i, 2 * half, 2), color);
    }
}
}

class PackDelegate : public QStyledItemDelegate {
public:
    explicit PackDelegate(PackList* list) : QStyledItemDelegate(list), list(list) {}

    QSize sizeHint(const QStyleOptionViewItem&, const QModelIndex& index) const override {
        const PackRow& row = list->packs->row(index.row());
        return {100, row.kind == PackRow::Kind::Header ? kHeader : row.shader ? kShaderRow : kRow};
    }

    void paint(QPainter* p, const QStyleOptionViewItem& option, const QModelIndex& index) const override {
        const PackRow& row = list->packs->row(index.row());
        const QRect r = option.rect;
        QPainter& painter = *p;
        painter.save();
        painter.setFont(font());
        if (row.kind == PackRow::Kind::Header) {
            painter.fillRect(r, QColor(Color::Edge));
            drawText(painter, QRectF(r).adjusted(kPad, 0, -kPad, 0), row.text, QColor(Color::Label));
            painter.restore();
            return;
        }
        if (row.kind == PackRow::Kind::Hint) {
            drawText(painter, QRectF(r).adjusted(kPad, 0, -kPad, 0), row.text, QColor(0x7C7C80));
            painter.restore();
            return;
        }
        const bool current = list->currentIndex() == index && list->hasFocus();
        const bool hovered = list->hot.row == index.row();
        if (current || hovered)
            painter.fillRect(r, QColor(current ? 0x414147 : 0x3A3A3D));
        if (row.active)
            painter.fillRect(QRect(r.left(), r.top(), 3, r.height()), tint(Color::Accent));

        if (row.shader) {
            paintLook(painter, r, index.row(), row);
            painter.restore();
            return;
        }
        // "Off" of the shaders has no picture.
        const bool bare = row.alone && row.installedName.isEmpty();
        const QRect icon(r.left() + kPad + 2, r.top() + (r.height() - PackList::kIcon) / 2, PackList::kIcon, PackList::kIcon);
        const bool pending = list->pending(row);
        if (!pending && !bare)
            drawIcon(painter, icon, row.pack.info);
        const int left = bare ? icon.left() : icon.right() + 1 + 10;
        const int right = r.right() + 1 - kPad - kButtons - 10;
        const bool lone = !pending && row.version.isEmpty() && row.note.isEmpty() && row.description.isEmpty();
        drawText(painter, QRectF(left, lone ? r.top() + (r.height() - 18) / 2 : r.top() + 5, right - left, 18), row.text,
                 QColor(row.usable || row.active ? Color::ActiveText : Color::Label), true);

        const QFontMetricsF metrics(painter.font());
        qreal x = left;
        const qreal top = r.top() + 25;
        auto part = [&](const QString& text, const QColor& color) {
            if (text.isEmpty() || x > right - 20)
                return;
            drawText(painter, QRectF(x, top, right - x, 18), text, color);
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
    // Picture, name and what it is like; below that how heavy it is, or its three levels while it is in use.
    void paintLook(QPainter& painter, const QRect& r, int index, const PackRow& row) const {
        const QRect picture(r.left() + kPad + 2, r.top() + (r.height() - kPictureHigh) / 2, kPicture, kPictureHigh);
        drawPicture(painter, picture, row.pack.info.path);
        const int left = picture.right() + 1 + 10, right = r.right() + 1 - kPad - kUse - 6;
        drawText(painter, QRectF(left, r.top() + 7, right - left, 18), row.text, QColor(Color::ActiveText), true);
        drawText(painter, QRectF(left, r.top() + 28, right - left, 18), row.note, QColor(Color::Value));
        if (row.active && row.levels) {
            for (const Button each : {Button::Low, Button::Medium, Button::High})
                drawButton(painter, r, index, each, true, int(each) - int(Button::Low) == row.level);
        } else if (row.version == QLatin1String("Best here")) {
            const QRectF chip(left, r.top() + 55, QFontMetricsF(painter.font()).horizontalAdvance(row.version) + 16, 22);
            paintSurface(painter, chip, selectedTabSurface(), 0);
            drawText(painter, chip.adjusted(8, 0, 0, 0), row.version, QColor(Color::ActiveText));
        } else {
            drawText(painter, QRectF(left, r.top() + 57, right - left, 18), row.version, QColor(Color::Label));
        }
        if (row.removable())
            drawButton(painter, r, index, Button::Remove, true);
        else if (!row.active && row.usable)
            drawButton(painter, r, index, Button::Use, true);
    }

    void drawButton(QPainter& painter, const QRect& row, int index, Button button, bool enabled, bool chosen = false) const {
        enabled = enabled && !list->locked;
        const PackList::Spot spot{index, button};
        const bool hovered = enabled && list->hot == spot;
        const qreal depth = hovered && list->pressed == spot ? 2 : 0;
        QRectF face = PackList::buttonRect(row, button);
        face.setHeight(face.height() - kEdge);
        face.translate(0, depth);
        Surface surface = chosen ? selectedTabSurface() : tabSurface();
        surface.top = rgbMix(surface.top, enabled ? (hovered ? 0.12 : 0.06) : 0);
        surface.bottom = rgbMix(surface.bottom, enabled ? (hovered ? 0.10 : 0.04) : 0);
        if (hovered)
            surface.glow.setAlphaF(0.22);
        paintSurface(painter, face, surface, kEdge - depth);
        const QColor color(enabled ? (hovered || chosen ? Color::ActiveText : Color::Value) : Color::InactiveText);
        if (button == Button::Use || PackList::isLevel(button)) {
            const QFontMetricsF metrics(painter.font());
            const QString text = button == Button::Use ? QStringLiteral("Use") : ShaderDesk::levelNames()[int(button) - int(Button::Low)];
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

PackList::PackList(PackListModel* model, QWidget* parent) : QListView(parent), packs(model), there([this]() { viewport()->update(); }) {
    there.set(1);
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
}

void PackList::setLooking(bool now, bool shapes, int rows) {
    looking = now;
    more = rows;
    if (shapes)
        measureShapes();
    if (shapes != shaped) {
        shaped = shapes;
        there.set(0);
        there.to(1, Motion::kShort);
    }
    viewport()->update();
}

int PackList::waiting() const {
    return shaped ? int(grounds.size()) : 0;
}

void PackList::measureShapes() {
    grounds.clear();
    pieces.clear();
    const int wide = viewport()->width();
    int bottom = 0;
    bool others = false;        // the second heading is there
    const auto words = [&](const QRect& row, int turn) {
        pieces.append({QRect(row.left() + kPad + 2 + kIcon + 10, row.top() + 31, turn % 3 == 0 ? 150 : turn % 3 == 1 ? 104 : 184, 8), kPiece});
    };
    const auto icon = [&](const QRect& row) { pieces.append({QRect(row.left() + kPad + 2, row.top() + (kRow - kIcon) / 2, kIcon, kIcon), kPiece}); };
    for (int i = 0; i < packs->rowCount(); ++i) {
        const QRect row = visualRect(packs->index(i));
        bottom = row.bottom() + 1;
        others |= i > 0 && packs->row(i).kind == PackRow::Kind::Header;
        if (pending(packs->row(i))) {
            icon(row);
            words(row, i);
        }
    }
    int count = more;
    if (count > 0 && !others && bottom < viewport()->height()) {
        pieces.append({QRect(0, bottom, wide, kHeader), Color::Edge});
        pieces.append({QRect(kPad, bottom + 9, 74, 9), kPieceName});
        bottom += kHeader;
    }
    for (; count > 0 && bottom < viewport()->height(); --count, bottom += kRow) {
        const QRect row(0, bottom, wide, kRow);
        grounds << row;
        icon(row);
        pieces.append({QRect(row.left() + kPad + 2 + kIcon + 10, row.top() + 11, count % 3 == 0 ? 128 : count % 3 == 1 ? 176 : 92, 9), kPieceName});
        words(row, count);
        pieces.append({buttonRect(row, Button::Use), kPiece});
    }
}

void PackList::paintEvent(QPaintEvent* event) {
    QListView::paintEvent(event);
    if (dropTarget) {
        QPainter painter(viewport());
        painter.setPen(QPen(tint(Color::Accent), 2, Qt::DashLine));
        painter.setBrush(Qt::NoBrush);
        painter.drawRoundedRect(viewport()->rect().adjusted(3, 3, -4, -4), 4, 4);
    }
    if (!shaped && there.now() >= 1)
        return;
    QPainter painter(viewport());
    painter.setOpacity(shaped ? there.now() : 1 - there.now());
    for (const QRect& ground : grounds)
        painter.fillRect(ground, QColor(Color::Body));
    for (const auto& piece : pieces)
        Skeleton::paint(painter, viewport(), piece.first, QColor(piece.second));
}

void PackList::setLocked(bool value) {
    if (locked == value)
        return;
    locked = value;
    viewport()->update();
}

void PackList::setDropTarget(bool value) {
    if (dropTarget == value)
        return;
    dropTarget = value;
    viewport()->update();
}

QRect PackList::buttonRect(const QRect& row, Button button) {
    const int right = row.right() + 1 - kPad;
    const int top = row.top() + (row.height() - kButton) / 2;
    switch (button) {
    case Button::Use: return {right - kUse, top, kUse, kButton};
    case Button::Remove: return {right - kButton, top, kButton, kButton};
    case Button::Down: return {right - 2 * kButton - kGap, top, kButton, kButton};
    case Button::Up: return {right - kButtons, top, kButton, kButton};
    case Button::Low:
    case Button::Medium:
    case Button::High:
        return {row.left() + kPad + 2 + kPicture + 10 + (int(button) - int(Button::Low)) * (kLevel + kGap), row.bottom() + 1 - kButton - 8, kLevel, kButton};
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
    for (const Button button : {Button::Use, Button::Up, Button::Down, Button::Remove, Button::Low, Button::Medium, Button::High}) {
        const bool shown = isLevel(button) ? row.shader && row.active && row.levels
                         : button == Button::Use ? !row.active && row.usable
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
    else if (isLevel(button) && row.active && row.levels)
        emit levelRequested(int(button) - int(Button::Low));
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
        case Qt::Key_Left:
        case Qt::Key_Right:
            if (const PackRow& row = packs->row(index); row.active && row.levels) {
                const int next = qBound(0, row.level + (event->key() == Qt::Key_Left ? -1 : 1), 2);
                trigger(index, Button(int(Button::Low) + next));
                return;
            }
            break;
        default:
            break;
        }
    }
    QListView::keyPressEvent(event);
}
