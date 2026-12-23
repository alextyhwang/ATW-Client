#include "shadertiles.h"

#include <QFocusEvent>
#include <QHelpEvent>
#include <QKeyEvent>
#include <QMouseEvent>
#include <QPainter>
#include <QToolTip>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"

using namespace AtwTheme;

namespace {
constexpr int kGap = 10;
constexpr int kPicture = 92;
constexpr int kTile = kPicture + 58;
constexpr int kLine = 34;
constexpr int kLineStep = 38;
constexpr int kPad = 9;

// The font has no ellipsis.
QString cut(const QFontMetricsF& metrics, QString text, qreal room) {
    if (metrics.horizontalAdvance(text) <= room)
        return text;
    while (!text.isEmpty() && metrics.horizontalAdvance(text + QStringLiteral("...")) > room)
        text.chop(1);
    return text.trimmed() + QStringLiteral("...");
}
}

ShaderTiles::ShaderTiles(QWidget* parent) : QWidget(parent) {
    setMouseTracking(true);
    setFocusPolicy(Qt::TabFocus);
    QSizePolicy policy(QSizePolicy::Expanding, QSizePolicy::Fixed);
    policy.setHeightForWidth(true);
    setSizePolicy(policy);
    setAccessibleName(QStringLiteral("Shader looks"));
}

void ShaderTiles::setRows(const QVector<ShaderRow>& next) {
    rows = next;
    current = qBound(0, current, qMax(0, int(rows.size()) - 1));
    if (hot >= rows.size())
        setHot(-1);
    setFixedHeight(heightForWidth(width()));
    update();
}

void ShaderTiles::setLocked(bool value) {
    if (locked == value)
        return;
    locked = value;
    setHot(-1);
    update();
}

QVector<QRect> ShaderTiles::places(int width) const {
    QVector<QRect> result;
    const int wide = (width - kGap) / 2;
    int tiles = 0, y = 0;
    for (const ShaderRow& row : rows) {
        if (tile(row)) {
            result << QRect(tiles % 2 ? width - wide : 0, tiles / 2 * (kTile + kGap), wide, kTile);
            y = (++tiles + 1) / 2 * (kTile + kGap);
        } else {
            result << QRect(0, y, width, kLine);
            y += kLineStep;
        }
    }
    return result;
}

int ShaderTiles::heightForWidth(int width) const {
    const QVector<QRect> all = places(width);
    return all.isEmpty() ? kTile : all.last().bottom() + 1;
}

void ShaderTiles::resizeEvent(QResizeEvent* event) {
    QWidget::resizeEvent(event);
    if (event->oldSize().width() != width())
        pictures.clear();
}

int ShaderTiles::at(const QPoint& position) const {
    const QVector<QRect> all = places(width());
    for (int i = 0; i < all.size(); ++i)
        if (pressable(rows[i]) && all[i].contains(position))
            return i;
    return -1;
}

void ShaderTiles::setHot(int index) {
    if (hot == index)
        return;
    hot = index;
    setCursor(hot >= 0 && !locked ? Qt::PointingHandCursor : Qt::ArrowCursor);
    update();
}

void ShaderTiles::press(int index) {
    if (!locked && index >= 0 && index < rows.size() && pressable(rows[index]) && !rows[index].active)
        emit picked(rows[index].key);
}

QPixmap ShaderTiles::picture(const QString& path, const QSize& size) {
    if (path.isEmpty())
        return {};
    auto known = pictures.constFind(path);
    if (known != pictures.constEnd())
        return known.value();
    QPixmap whole(path);
    if (!whole.isNull()) {
        const qreal dpr = devicePixelRatioF();
        const QSize pixels = (QSizeF(size) * dpr).toSize();
        whole = whole.scaled(pixels, Qt::KeepAspectRatioByExpanding, Qt::SmoothTransformation);
        whole = whole.copy(QRect(QPoint((whole.width() - pixels.width()) / 2, (whole.height() - pixels.height()) / 2), pixels));
        whole.setDevicePixelRatio(dpr);
    }
    pictures.insert(path, whole);
    return whole;
}

void ShaderTiles::paintEvent(QPaintEvent* event) {
    QPainter painter(this);
    painter.setFont(AtwTheme::font(16));
    const QVector<QRect> all = places(width());
    for (int i = 0; i < rows.size(); ++i) {
        if (!all[i].intersects(event->rect()))
            continue;
        const bool over = !locked && (i == hot || (keyboard && hasFocus() && i == current));
        tile(rows[i]) ? drawTile(painter, all[i], rows[i], over) : drawLine(painter, all[i], rows[i], over);
    }
}

void ShaderTiles::drawTile(QPainter& painter, const QRect& r, const ShaderRow& row, bool over) {
    const QFontMetricsF metrics(painter.font());
    painter.fillRect(r, QColor(over ? 0x3C3C3E : Color::Body));
    const QRect top(r.left(), r.top(), r.width(), kPicture);
    const QPixmap shown = picture(row.picture, top.size());
    if (!shown.isNull()) {
        painter.drawPixmap(top, shown);
    } else {
        // Without the pictures: evening light over water, in the accent color.
        const bool off = row.kind == ShaderRow::Kind::Off;
        const int water = top.top() + top.height() * 6 / 10;
        QLinearGradient sky(top.topLeft(), QPointF(top.left(), water)), sea(QPointF(top.left(), water), top.bottomLeft());
        sky.setColorAt(0, off ? QColor(0x4A4B52) : tint(Color::AccentDeep));
        sky.setColorAt(1, off ? QColor(0x5B5C64) : tint(Color::AccentLight));
        sea.setColorAt(0, off ? QColor(0x3D3E45) : tint(Color::Accent));
        sea.setColorAt(1, off ? QColor(0x33343A) : tint(Color::AccentDark));
        painter.fillRect(QRect(top.left(), top.top(), top.width(), water - top.top()), sky);
        painter.fillRect(QRect(top.left(), water, top.width(), top.bottom() + 1 - water), sea);
    }
    if (row.progress >= 0) {
        painter.fillRect(QRect(top.left(), top.bottom() - 4, top.width(), 5), QColor(0x17171A));
        painter.fillRect(QRect(top.left(), top.bottom() - 4, qRound(top.width() * qMin(1.0, row.progress)), 5), tint(Color::Glow));
    }
    if (!row.note.isEmpty()) {
        const int wide = qRound(metrics.horizontalAdvance(row.note)) + 12;
        const QRect chip(top.right() + 1 - wide, top.top(), wide, 22);
        painter.fillRect(chip, QColor(27, 27, 30, 215));
        painter.setPen(QColor(Color::Value));
        painter.drawText(QPointF(chip.left() + 6, chip.top() + (chip.height() + metrics.ascent()) / 2), row.note);
    }
    const qreal room = r.width() - 2 * kPad;
    const int line = top.bottom() + 1 + 21;
    painter.setPen(QColor(locked && !row.active ? Color::Label : row.active || over ? Color::ActiveText : Color::Value));
    painter.drawText(QPointF(r.left() + kPad, line), cut(metrics, row.name, room));
    painter.save();
    painter.setFont(AtwTheme::font(14));
    painter.setPen(QColor(Color::Label));
    const QRect words(r.left() + kPad, line + 5, r.width() - 2 * kPad, r.bottom() - line - 7);
    painter.drawText(words, Qt::AlignLeft | Qt::AlignTop | Qt::TextWordWrap, row.line);
    painter.restore();
    if (row.active) {
        const QColor color = tint(Color::Glow);
        painter.fillRect(QRect(r.left(), r.top(), r.width(), 2), color);
        painter.fillRect(QRect(r.left(), r.bottom() - 1, r.width(), 2), color);
        painter.fillRect(QRect(r.left(), r.top(), 2, r.height()), color);
        painter.fillRect(QRect(r.right() - 1, r.top(), 2, r.height()), color);
    }
}

void ShaderTiles::drawLine(QPainter& painter, const QRect& r, const ShaderRow& row, bool over) {
    const QFontMetricsF metrics(painter.font());
    const qreal line = r.top() + (r.height() + metrics.ascent()) / 2;
    if (!pressable(row)) {
        painter.setPen(QColor(row.kind == ShaderRow::Kind::Header ? QRgb(Color::Label) : QRgb(0x7C7C80)));
        painter.drawText(QPointF(r.left(), line), cut(metrics, row.name, r.width()));
        return;
    }
    painter.fillRect(r, QColor(over ? 0x3C3C3E : Color::Body));
    if (row.active)
        painter.fillRect(QRect(r.left(), r.top(), 3, r.height()), tint(Color::Accent));
    const QString state = row.active ? QStringLiteral("In use") : over ? QStringLiteral("Use") : QString();
    const qreal wide = state.isEmpty() ? 0 : metrics.horizontalAdvance(state);
    painter.setPen(row.active ? tint(Color::Glow) : QColor(Color::ActiveText));
    painter.drawText(QPointF(r.right() + 1 - kPad - wide, line), state);
    const QString name = cut(metrics, row.name, r.width() * 0.6);
    painter.setPen(QColor(row.active || over ? Color::ActiveText : Color::Value));
    painter.drawText(QPointF(r.left() + kPad + 3, line), name);
    painter.setPen(QColor(Color::Label));
    const qreal x = r.left() + kPad + 3 + metrics.horizontalAdvance(name) + 12;
    painter.drawText(QPointF(x, line), cut(metrics, row.line, r.right() - kPad - wide - 10 - x));
}

bool ShaderTiles::event(QEvent* event) {
    if (event->type() == QEvent::ToolTip) {
        const auto* help = static_cast<QHelpEvent*>(event);
        const int index = at(help->pos());
        if (index < 0)
            QToolTip::hideText();
        else
            QToolTip::showText(help->globalPos(), rows[index].name + QStringLiteral("\n") + rows[index].line, this);
        return true;
    }
    return QWidget::event(event);
}

void ShaderTiles::mousePressEvent(QMouseEvent* event) {
    keyboard = false;
    if (event->button() == Qt::LeftButton)
        press(at(event->position().toPoint()));
}

void ShaderTiles::mouseMoveEvent(QMouseEvent* event) {
    setHot(at(event->position().toPoint()));
}

void ShaderTiles::leaveEvent(QEvent* event) {
    setHot(-1);
    QWidget::leaveEvent(event);
}

void ShaderTiles::keyPressEvent(QKeyEvent* event) {
    int step = 0;
    switch (event->key()) {
    case Qt::Key_Return:
    case Qt::Key_Enter:
    case Qt::Key_Space: return press(current);
    case Qt::Key_Left: step = -1; break;
    case Qt::Key_Right: step = 1; break;
    case Qt::Key_Up: step = current < rows.size() && tile(rows[current]) ? -2 : -1; break;
    case Qt::Key_Down: step = current + 2 < rows.size() && tile(rows[current + 2]) ? 2 : 1; break;
    default: return QWidget::keyPressEvent(event);
    }
    int next = current + step;
    while (next >= 0 && next < rows.size() && !pressable(rows[next]))
        next += step > 0 ? 1 : -1;
    if (next < 0 || next >= rows.size())
        return;
    current = next;
    keyboard = true;
    emit focused(places(width())[current]);
    update();
}

void ShaderTiles::focusInEvent(QFocusEvent* event) {
    keyboard = event->reason() != Qt::MouseFocusReason;
    update();
    QWidget::focusInEvent(event);
}

void ShaderTiles::focusOutEvent(QFocusEvent* event) {
    update();
    QWidget::focusOutEvent(event);
}
