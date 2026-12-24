#include "looktiles.h"

#include <QFocusEvent>
#include <QHelpEvent>
#include <QKeyEvent>
#include <QMouseEvent>
#include <QPainter>
#include <QScrollBar>
#include <QToolTip>
#include <QVBoxLayout>
#include <QVariantAnimation>

#include <cmath>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "launch/launchshow.h"

using namespace AtwTheme;

namespace {
constexpr int kType = 16;
constexpr int kName = 25;           // the line at the bottom
constexpr int kSign = 26;
// The game's colors for the same tiles, see LookPage.
constexpr QRgb kEmpty = 0x2A2A2C, kCard = 0x343435, kHot = 0x3C3C3E, kShown = 0x4D4D54, kLooking = 0x8E8F99;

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
    tiles = next;
    current = qBound(0, current, qMax(0, int(tiles.size()) - 1));
    if (resized) {
        hot = -1;
        setFixedHeight(sizeHint().height());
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
        if (tiles[i].enabled && tileRect(i).contains(position))
            return i;
    return -1;
}

QString LookTiles::label(int index, int room) const {
    const QFontMetrics metrics(AtwTheme::font(kType));
    QString text = tiles[index].name;
    if (metrics.horizontalAdvance(text) <= room)
        return text;
    // The font has no ellipsis.
    while (!text.isEmpty() && metrics.horizontalAdvance(text + QStringLiteral("...")) > room)
        text.chop(1);
    return text.trimmed() + QStringLiteral("...");
}

void LookTiles::paintEvent(QPaintEvent* event) {
    QPainter painter(this);
    painter.setFont(AtwTheme::font(kType));
    const QFontMetrics metrics(painter.font());
    auto centered = [&](const QString& text, const QRect& area, const QColor& color) {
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
        const bool over = i == hot;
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
            // Whole screen pixels for each of the picture's, so all of them are the same size.
            const qreal dpr = devicePixelRatioF();
            const qreal scale = qMax<qreal>(1, std::floor(qMin((room.width() - 10) * dpr / shape.picture.width(), (room.height() - 6) * dpr / shape.picture.height()))) / dpr;
            const QSizeF size = QSizeF(shape.picture) * scale;
            const QRectF picture(QPointF(room.left() + qRound((room.width() - size.width()) / 2), room.top() + qRound((room.height() - size.height()) / 2)), size);
            painter.setRenderHint(QPainter::SmoothPixmapTransform, tile.picture.width() > size.width() * dpr);
            painter.drawImage(picture, tile.picture);
        } else if (tile.sign == LookTile::Sign::Cross) {
            paintGlyph(painter, Glyph::CloseCross, QRectF(room.center().x() - kSign / 2 + 1, room.center().y() - kSign / 2 + 1, kSign, kSign), ink);
        } else if (tile.sign == LookTile::Sign::Plus) {
            const int x = room.center().x() + 1, y = room.center().y() + 1;
            painter.fillRect(QRect(x - kSign / 2, y - 3, kSign, 6), ink);
            painter.fillRect(QRect(x - 3, y - kSign / 2, 6, kSign), ink);
        }
        centered(label(i, r.width() - 8), QRect(r.left(), r.bottom() + 1 - kName, r.width(), kName - 4), ink);
        if (tile.worn) {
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
    }
}

bool LookTiles::event(QEvent* event) {
    if (event->type() == QEvent::ToolTip) {
        const QPoint at = static_cast<QHelpEvent*>(event)->pos();
        const int index = tileAt(at);
        if (index >= 0 && label(index, tileRect(index).width() - 8) != tiles[index].name)
            QToolTip::showText(mapToGlobal(at), tiles[index].name, this);
        else
            QToolTip::hideText();
        return true;
    }
    return QWidget::event(event);
}

void LookTiles::setHot(int index) {
    if (hot == index)
        return;
    hot = index;
    setCursor(hot >= 0 ? Qt::PointingHandCursor : Qt::ArrowCursor);
    update();
}

void LookTiles::mouseMoveEvent(QMouseEvent* event) {
    setHot(tileAt(event->position().toPoint()));
}

void LookTiles::leaveEvent(QEvent*) {
    setHot(-1);
}

void LookTiles::mousePressEvent(QMouseEvent* event) {
    const int index = tileAt(event->position().toPoint());
    if (event->button() != Qt::LeftButton || index < 0)
        return;
    current = index;
    keyboard = false;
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
