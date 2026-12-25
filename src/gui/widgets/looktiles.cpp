#include "looktiles.h"

#include <QCursor>
#include <QFocusEvent>
#include <QHelpEvent>
#include <QKeyEvent>
#include <QMouseEvent>
#include <QPainter>
#include <QScrollBar>
#include <QToolTip>
#include <QVBoxLayout>
#include <QVariantAnimation>

#include <algorithm>
#include <cmath>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/skeleton.h"
#include "launch/launchshow.h"

using namespace AtwTheme;

namespace {
constexpr int kName = 25;           // the line at the bottom
constexpr int kSign = 26;
constexpr int kRemove = 22, kRemoveGap = 5, kCross = 10;
// The game's colors for the same tiles, see LookPage.
constexpr QRgb kEmpty = 0x2B2B2D, kCard = 0x343435, kHot = 0x3C3C3E, kShown = 0x4D4D54, kLooking = 0x8E8F99, kPanel = 0x1B1B1E;

// The game's 14 x 14 check, see Icon.CHECK.
void drawCheck(QPainter& painter, const QPointF& topLeft, qreal cell) {
    static const char* rows[] = {"............##", "...........###", "..........####", ".........####.", "........####..", "##.....####...",
                                 "###...####....", "####.####.....", ".#######......", "..#####.......", "...###........", "....#........."};
    painter.setPen(Qt::NoPen);
    painter.setBrush(Qt::white);
    for (int y = 0; y < 12; ++y)
        for (int x = 0; x < 14; ++x)
            if (rows[y][x] == '#')
                painter.drawRect(QRectF(topLeft.x() + x * cell, topLeft.y() + y * cell, cell, cell));
}

void frame(QPainter& painter, const QRect& r, int line, const QColor& color) {
    painter.fillRect(QRect(r.left(), r.top(), r.width(), line), color);
    painter.fillRect(QRect(r.left(), r.bottom() + 1 - line, r.width(), line), color);
    painter.fillRect(QRect(r.left(), r.top(), line, r.height()), color);
    painter.fillRect(QRect(r.right() + 1 - line, r.top(), line, r.height()), color);
}
}

LookTiles::LookTiles(const Shape& shape, QWidget* parent) : QWidget(parent), shape(shape) {
    setMouseTracking(true);
    setFocusPolicy(Qt::TabFocus);
    setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Fixed);
}

void LookTiles::setTiles(const QVector<LookTile>& next) {
    const bool resized = next.size() != tiles.size();
    for (int i = int(turns.size()); i < next.size(); ++i) {
        Turn turn;
        turn.there = std::make_unique<Motion>([this, i]() { update(tileRect(i)); });
        turn.there->set(1);
        turns.push_back(std::move(turn));
    }
    turns.resize(size_t(next.size()));
    for (int i = 0; i < next.size(); ++i) {
        const LookTile::Soon before = i < tiles.size() ? tiles[i].soon : LookTile::Soon::Nothing;
        if (next[i].soon == before)
            continue;
        turns[i].before = before;
        turns[i].there->set(0);
        turns[i].there->to(1, Motion::kShort);
    }
    tiles = next;
    current = qBound(0, current, qMax(0, int(tiles.size()) - 1));
    if (resized) {
        setFixedHeight(sizeHint().height());
        // Another tile may be under the pointer now.
        point(underMouse() ? mapFromGlobal(QCursor::pos()) : QPoint(-1, -1));
    }
    update();
}

QSize LookTiles::sizeHint() const {
    const int rows = qMax(1, int(tiles.size() + shape.columns - 1) / shape.columns);
    return {200, rows * rowStep() - shape.gap};
}

void LookTiles::fit(int viewHeight) {
    const int next = qMax(60, (viewHeight - (shape.rows - 1) * shape.gap) / shape.rows);
    if (next == tall)
        return;
    tall = next;
    setFixedHeight(sizeHint().height());
    update();
}

QRect LookTiles::tileRect(int index) const {
    // Leftover pixels go into the gaps' positions, so both edges line up with the page.
    const int column = index % shape.columns, row = index / shape.columns;
    const qreal wide = (width() - (shape.columns - 1) * shape.gap) / qreal(shape.columns);
    const int left = qRound(column * (wide + shape.gap)), right = qRound(column * (wide + shape.gap) + wide);
    return {left, row * rowStep(), right - left, tall};
}

int LookTiles::tileAt(const QPoint& position) const {
    for (int i = 0; i < tiles.size(); ++i)
        if ((tiles[i].enabled || tiles[i].removable) && tileRect(i).contains(position))
            return i;
    return -1;
}

int LookTiles::waiting() const {
    return int(std::count_if(tiles.begin(), tiles.end(), [](const LookTile& tile) { return tile.soon != LookTile::Soon::Nothing; }));
}

QRect LookTiles::removeRect(int index) const {
    const QRect tile = tileRect(index);
    return {tile.right() + 1 - kRemove - kRemoveGap, tile.top() + kRemoveGap, kRemove, kRemove};
}

QString LookTiles::label(int index, int room) const {
    const QFontMetrics metrics(AtwTheme::font());
    QString text = tiles[index].name;
    if (metrics.horizontalAdvance(text) <= room)
        return text;
    // The font has no ellipsis.
    while (!text.isEmpty() && metrics.horizontalAdvance(text + QStringLiteral("...")) > room)
        text.chop(1);
    return text.trimmed() + QStringLiteral("...");
}

QRectF LookTiles::pictureRect(const QRect& tile) const {
    const QRect room(tile.left(), tile.top() + 2, tile.width(), tile.height() - kName);
    // Whole screen pixels for each of the picture's, so all of them are the same size.
    const qreal dpr = devicePixelRatioF();
    const qreal scale = qMax<qreal>(1, std::floor(qMin((room.width() - 10) * dpr / shape.picture.width(), (room.height() - 6) * dpr / shape.picture.height()))) / dpr;
    const QSizeF size = QSizeF(shape.picture) * scale;
    return {QPointF(room.left() + qRound((room.width() - size.width()) / 2), room.top() + qRound((room.height() - size.height()) / 2)), size};
}

void LookTiles::paintShape(QPainter& painter, int index, LookTile::Soon what) {
    const QRect tile = tileRect(index);
    const QColor piece(what == LookTile::Soon::All ? 0x37373A : 0x46464A);
    if (what == LookTile::Soon::All) {
        Skeleton::paint(painter, this, tile, QColor(kEmpty));
        const int wide = tile.width() * (index % 3 == 0 ? 44 : index % 3 == 1 ? 60 : 36) / 100 / 2 * 2;
        Skeleton::paint(painter, this, QRect(tile.left() + (tile.width() - wide) / 2, tile.bottom() - 17, wide, 8), piece);
    }
    const QRectF picture = pictureRect(tile);
    if (shape.picture == QSize(16, 32))
        Skeleton::figure(painter, this, picture.topLeft(), picture.width() / 16, piece);
    else
        Skeleton::paint(painter, this, picture, piece);
}

void LookTiles::paintEvent(QPaintEvent* event) {
    QPainter painter(this);
    auto centered = [&](const QString& text, const QRect& area, const QColor& color) {
        painter.setFont(AtwTheme::font(kTextSize, true));
        const QFontMetrics metrics(painter.font());
        const int x = area.left() + (area.width() - metrics.horizontalAdvance(text)) / 2, y = area.top() + (area.height() + metrics.ascent()) / 2;
        painter.setPen(QColor(0, 0, 0, 90));
        painter.drawText(x, y + 2, text);
        painter.setPen(color);
        painter.drawText(x, y, text);
    };
    for (int i = 0; i < tiles.size(); ++i) {
        const LookTile& tile = tiles[i];
        const QRect r = tileRect(i);
        if (!r.intersects(event->rect()))
            continue;
        const qreal there = turns[i].there->now();
        if (tile.soon == LookTile::Soon::All) {
            painter.setOpacity(there);
            paintShape(painter, i, tile.soon);
            painter.setOpacity(1);
            continue;
        }
        const bool over = i == hot && tile.enabled, removing = tile.removable && (i == hot || (keyboard && i == current && hasFocus()));
        painter.fillRect(r, QColor(tile.shown ? kShown : over ? kHot : kCard));
        if (tile.worn) {
            QColor glow = tint(Color::Accent);
            glow.setAlphaF(0.6);
            paintInnerGlow(painter, r, glow, 3, 5);
            frame(painter, r, 2, tint(Color::Glow));
        } else if (tile.shown) {
            frame(painter, r, 1, QColor(kLooking));
        }
        const QRect room(r.left(), r.top() + 2, r.width(), r.height() - kName);
        const QColor ink(!tile.enabled ? Color::InactiveText : tile.worn || tile.shown || over ? Color::ActiveText : Color::Value);
        if (!tile.picture.isNull()) {
            const QRectF picture = pictureRect(r);
            painter.setRenderHint(QPainter::SmoothPixmapTransform, tile.picture.width() > picture.width() * devicePixelRatioF());
            painter.drawImage(picture, tile.picture);
        } else if (tile.sign == LookTile::Sign::Cross) {
            paintGlyph(painter, Glyph::CloseCross, QRectF(room.center().x() - kSign / 2 + 1, room.center().y() - kSign / 2 + 1, kSign, kSign), ink);
        } else if (tile.sign == LookTile::Sign::Plus) {
            const int x = room.center().x() + 1, y = room.center().y() + 1;
            painter.fillRect(QRect(x - kSign / 2, y - 3, kSign, 6), ink);
            painter.fillRect(QRect(x - 3, y - kSign / 2, 6, kSign), ink);
        }
        // The shape goes away over what took its place.
        const LookTile::Soon shape = tile.soon != LookTile::Soon::Nothing ? tile.soon : turns[i].before;
        if (shape == LookTile::Soon::Picture && (tile.soon == shape || there < 1)) {
            painter.setOpacity(tile.soon == shape ? there : 1 - there);
            paintShape(painter, i, shape);
            painter.setOpacity(1);
        }
        centered(label(i, r.width() - 8), QRect(r.left(), r.bottom() + 1 - kName, r.width(), kName - 4), ink);
        if (removing) {
            const QRect button = removeRect(i);
            const bool aim = i == hot && onRemove;
            painter.fillRect(button, QColor(aim ? QRgb(Color::Danger) : kPanel));
            paintGlyph(painter, Glyph::CloseCross, QRectF(button).adjusted((kRemove - kCross) / 2., (kRemove - kCross) / 2., (kCross - kRemove) / 2., (kCross - kRemove) / 2.),
                       QColor(aim ? QRgb(0xFFFFFF) : QRgb(Color::Value)));
        } else if (tile.worn) {
            // The check sits in the corner of the outline.
            const QRect corner(r.right() + 1 - 21, r.top(), 21, 19);
            painter.fillRect(corner, tint(Color::Glow));
            drawCheck(painter, QPointF(corner.left() + 4, corner.top() + 4), 13 / 14.0);
        }
        if (keyboard && i == current && hasFocus()) {
            painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 160), 2));
            painter.setBrush(Qt::NoBrush);
            painter.drawRect(r.adjusted(4, 4, -4, -4));
        }
        if (turns[i].before == LookTile::Soon::All && there < 1) {
            painter.setOpacity(1 - there);
            paintShape(painter, i, LookTile::Soon::All);
            painter.setOpacity(1);
        }
    }
}

bool LookTiles::event(QEvent* event) {
    if (event->type() == QEvent::ToolTip) {
        const QPoint at = static_cast<QHelpEvent*>(event)->pos();
        const int index = tileAt(at);
        if (index >= 0 && !onRemove && label(index, tileRect(index).width() - 8) != tiles[index].name)
            QToolTip::showText(mapToGlobal(at), tiles[index].name, this);
        else
            QToolTip::hideText();
        return true;
    }
    return QWidget::event(event);
}

void LookTiles::point(const QPoint& position) {
    const int index = tileAt(position);
    const bool small = index >= 0 && tiles[index].removable && removeRect(index).contains(position);
    if (hot == index && onRemove == small)
        return;
    hot = index;
    onRemove = small;
    setCursor(small || (hot >= 0 && tiles[hot].enabled) ? Qt::PointingHandCursor : Qt::ArrowCursor);
    update();
}

void LookTiles::drop(int index) {
    if (index >= 0 && index < tiles.size() && tiles[index].removable)
        emit removed(index);
}

void LookTiles::mouseMoveEvent(QMouseEvent* event) {
    point(event->position().toPoint());
}

void LookTiles::leaveEvent(QEvent*) {
    point({-1, -1});
}

void LookTiles::mousePressEvent(QMouseEvent* event) {
    const int index = tileAt(event->position().toPoint());
    if (event->button() != Qt::LeftButton || index < 0)
        return;
    point(event->position().toPoint());
    current = index;
    keyboard = false;
    if (onRemove)
        drop(index);
    else if (tiles[index].enabled)
        emit picked(index);
}

void LookTiles::focusInEvent(QFocusEvent* event) {
    // Focus also comes here by itself when the button that had it is turned off.
    keyboard = window()->testAttribute(Qt::WA_KeyboardFocusChange);
    QWidget::focusInEvent(event);
}

void LookTiles::keyPressEvent(QKeyEvent* event) {
    int next = current;
    switch (event->key()) {
    case Qt::Key_Left: next -= 1; break;
    case Qt::Key_Right: next += 1; break;
    case Qt::Key_Up: next -= shape.columns; break;
    case Qt::Key_Down: next += shape.columns; break;
    case Qt::Key_Return:
    case Qt::Key_Enter:
    case Qt::Key_Space:
        if (current < tiles.size() && tiles[current].enabled)
            emit picked(current);
        return;
    case Qt::Key_Delete:
#ifdef Q_OS_MACOS
    case Qt::Key_Backspace:     // called Delete there
#endif
        // Holding the key takes out one.
        if (!event->isAutoRepeat())
            drop(current);
        return;
    default:
        return QWidget::keyPressEvent(event);
    }
    keyboard = true;
    if (next >= 0 && next < tiles.size() && tiles[next].enabled) {
        current = next;
        emit focused(tileRect(current));
    }
    update();
}

// ---- Scrolling ----

TileScroll::TileScroll(LookTiles* tiles, QWidget* above, QWidget* parent)
    : QScrollArea(parent), tiles(tiles), still(LaunchShow::reducedMotion()) {
    setObjectName(QStringLiteral("pageScroll"));
    setFrameShape(QFrame::NoFrame);
    setWidgetResizable(true);
    setHorizontalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
    setVerticalScrollBarPolicy(Qt::ScrollBarAlwaysOn);      // tiles keep their width
    setFocusPolicy(Qt::NoFocus);
    setMinimumHeight(60);
    QWidget* box = new QWidget();
    box->setAutoFillBackground(false);
    QVBoxLayout* layout = new QVBoxLayout(box);
    layout->setContentsMargins(0, 0, 7, 0);
    layout->setSpacing(0);
    if (above)
        layout->addWidget(above);
    layout->addWidget(tiles);
    layout->addStretch();
    setWidget(box);
    viewport()->setAutoFillBackground(false);
    // With nothing to scroll the bar keeps its place but is not drawn.
    verticalScrollBar()->setEnabled(false);
    connect(verticalScrollBar(), &QScrollBar::rangeChanged, this, [this](int, int most) { verticalScrollBar()->setEnabled(most > 0); });
    // The bar, or fingers on a trackpad: they have the last word.
    connect(verticalScrollBar(), &QScrollBar::actionTriggered, this, [this]() {
        motion->stop();
        target = verticalScrollBar()->sliderPosition();
    });
    motion = new QVariantAnimation(this);
    motion->setDuration(170);
    motion->setEasingCurve(QEasingCurve::OutCubic);
    connect(motion, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) { verticalScrollBar()->setValue(value.toInt()); });
    connect(tiles, &LookTiles::focused, this, [this](const QRect& tile) {
        const int top = tile.top(), step = this->tiles->rowStep();
        if (top < target)
            go(top, true);
        else if (tile.bottom() >= target + viewport()->height())
            go(top + step - viewport()->height() - (step - tile.height()), true);
    });
}

void TileScroll::resizeEvent(QResizeEvent* event) {
    tiles->fit(viewport()->height());
    // What is left over goes below the last row, or the end would not be at the top of a row.
    widget()->layout()->setContentsMargins(0, 0, 7, viewport()->height() % tiles->rowStep() - tiles->tileRect(0).height());
    verticalScrollBar()->setPageStep(viewport()->height());
    verticalScrollBar()->setSingleStep(tiles->rowStep());
    QScrollArea::resizeEvent(event);
}

void TileScroll::go(int value, bool glide) {
    target = qBound(0, value, verticalScrollBar()->maximum());
    motion->stop();
    if (!glide || still) {
        verticalScrollBar()->setValue(target);
        return;
    }
    // From wherever it is, so quick turns of the wheel run into each other.
    motion->setStartValue(verticalScrollBar()->value());
    motion->setEndValue(target);
    motion->start();
}

void TileScroll::notch(double notches) {
    const int step = tiles->rowStep();
    if (motion->state() != QAbstractAnimation::Running)
        target = verticalScrollBar()->value();
    go((qRound(target / qreal(step)) - (notches > 0 ? qMax(1, qRound(notches)) : qMin(-1, qRound(notches)))) * step, true);
}

void TileScroll::reveal(int index, bool glide) {
    const QRect tile = tiles->tileRect(index);
    const int now = verticalScrollBar()->value(), step = tiles->rowStep();
    if (tile.top() < now || tile.bottom() >= now + viewport()->height())
        go(qRound((tile.top() - (viewport()->height() - tile.height()) / 2) / qreal(step)) * step, glide);
}
