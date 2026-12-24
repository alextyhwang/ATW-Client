#include "crown.h"

#include <QPainter>
#include <QTimer>

#include <cmath>

#include "util/uisounds.h"

namespace {
const char* const kShape[] = {".......l.......", "l.....lgl.....l", "gl....ggg....lg", "ggl..lgggl..lgg", "gggllgggggllggg",
                              "ggggggggggggggg", "ggrggggbggggrgg", "ggggggggggggggg", "ddddddddddddddd", ".ddddddddddddd."};
constexpr int kWide = 15, kTall = 10;
// Seconds: the crown lands, is gone, and how long another click is only a click.
constexpr qreal kLands = 0.43, kEnds = 2.6, kAgain = 1.2;

QColor tone(char c) {
    switch (c) {
    case 'l': return QColor(0xFF, 0xE9, 0xA0);
    case 'd': return QColor(0xC2, 0x7A, 0x1A);
    case 'r': return QColor(0xE8, 0x48, 0x4E);
    case 'b': return QColor(0x5A, 0xC8, 0xFA);
    default: return QColor(0xFF, 0xC5, 0x3D);
    }
}

qreal noise(int seed, int i, int which) {
    const double wave = std::sin(seed * 12.9898 + i * 78.233 + which * 37.719) * 43758.5453;
    return wave - std::floor(wave);
}
}

Crown::Crown(QWidget* page) : QWidget(page), time([this]() { update(); }) {
    setAttribute(Qt::WA_TransparentForMouseEvents);
    setAttribute(Qt::WA_NoSystemBackground);
    hide();
}

void Crown::begin(const QPointF& at, const QPointF& pointer, qreal size) {
    if (isVisible() && time.now() < kAgain && !calm)
        return;
    head = at;
    from = pointer;
    cell = qMax<qreal>(1, qRound(size));
    calm = Motion::reduced();
    setGeometry(parentWidget()->rect());
    raise();
    show();
    UiSounds::play(UiSounds::Cue::Techno);
    if (calm) {
        time.set(1);
        QTimer::singleShot(int(kEnds * 1000), this, &QWidget::hide);
        return;
    }
    time.set(0);
    time.to(kEnds, int(kEnds * 1000), Motion::Curve::Linear, [this]() { hide(); });
}

void Crown::paintEvent(QPaintEvent*) {
    const qreal t = time.now();
    if (t >= kEnds)
        return;
    QPainter painter(this);
    const QPointF corner(qRound(head.x() - kWide * cell / 2), head.y() + 2 * cell - kTall * cell);
    // It falls, and hops once.
    qreal up = 0;
    if (!calm && t < kLands)
        up = 22 * cell * (1 - t / kLands * (t / kLands));
    else if (!calm && t < kLands + 0.2)
        up = 2.2 * cell * 4 * ((t - kLands) / 0.2) * (1 - (t - kLands) / 0.2);
    painter.setOpacity(calm ? 1 : qMin<qreal>(1, t / 0.12) * qMin<qreal>(1, (kEnds - t) / 0.35));
    const qreal top = qRound(corner.y() - up);
    for (int y = 0; y < kTall; ++y)
        for (int x = 0; x < kWide; ++x)
            if (kShape[y][x] != '.')
                painter.fillRect(QRectF(corner.x() + x * cell, top + y * cell, cell, cell), tone(kShape[y][x]));
    if (calm)
        return;
    sparks(painter, from, t, 22, 1);
    sparks(painter, corner + QPointF(kWide, kTall * 1.2) * cell / 2, t - kLands, 26, 2);
}

// Gold pixels that fly up and fall. The same every time, so nothing has to be remembered between two frames.
void Crown::sparks(QPainter& painter, const QPointF& origin, qreal t, int count, int seed) const {
    if (t < 0 || t > 1)
        return;
    const qreal s = cell / 6;
    for (int i = 0; i < count; ++i) {
        const qreal turn = 3.14159265 * (1.08 + 0.84 * noise(seed, i, 1)), speed = 150 + 210 * noise(seed, i, 2), size = qMax(2, qRound((3 + 4 * noise(seed, i, 3)) * s));
        const qreal life = 1 - t / (0.6 + 0.4 * noise(seed, i, 4));
        if (life <= 0)
            continue;
        painter.setOpacity(qMin<qreal>(1, life * 2));
        painter.fillRect(QRectF(qRound(origin.x() + std::cos(turn) * speed * t * s - size / 2), qRound(origin.y() + (std::sin(turn) * speed * t + 420 * t * t) * s - size / 2), size, size),
                         tone("gld"[i % 3]));
    }
}
