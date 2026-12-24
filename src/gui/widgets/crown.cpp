#include "crown.h"

#include <QPainter>
#include <QRadialGradient>
#include <QTimer>

#include <cmath>

#include "gui/widgets/playerview.h"
#include "util/uisounds.h"

namespace {
// Seconds: the crown begins, is complete, and how long another click is only a click.
constexpr qreal kBegins = 0.08, kComplete = 0.43, kAgain = 1.2;
// Where the second layer of the head is in a skin.
constexpr int kLeft = 32, kWide = 32, kTall = 16;
const QColor kHot(0xFF, 0xFB, 0xE0), kGlow(0xFF, 0xC6, 0x2E);
const QColor kGold[] = {QColor(0xFF, 0xC5, 0x3D), QColor(0xFF, 0xE9, 0xA0), QColor(0xE0, 0xA0, 0x20)};
const char* const kPotato[] = {"..ddddd..", ".dlpppsd.", "dllppppsd", "dppspppsd", "dpppppsd.", ".dsppsd..", "..dddd..."};

qreal noise(int seed, int i, int which) {
    const double wave = std::sin(seed * 12.9898 + i * 78.233 + which * 37.719) * 43758.5453;
    return wave - std::floor(wave);
}

// How bright the crown is around the head, from 0 for as it is to 1 for white hot. Below 0 it is not there yet.
qreal heat(qreal t, int column) {
    const qreal comes = kBegins + (kComplete - kBegins) * ((column * 5 + 9) % kWide) / kWide;
    if (t < comes)
        return -1;
    if (t < kComplete)
        return 0.85;
    const qreal after = t - kComplete;
    qreal most = std::exp(-after / 0.22);
    // A glint runs around it, twice.
    for (const qreal start : {0.45, 1.15}) {
        const qreal far = std::abs(column - ((after - start) / 0.55 * (kWide + 8) - 4));
        if (after > start && far < 3)
            most = qMax(most, 0.9 * (1 - far / 3));
    }
    return qMin<qreal>(1, most);
}

QColor between(const QColor& a, const QColor& b, qreal t) {
    return QColor(qRound(a.red() + (b.red() - a.red()) * t), qRound(a.green() + (b.green() - a.green()) * t), qRound(a.blue() + (b.blue() - a.blue()) * t), a.alpha());
}

QColor brown(char c) {
    return c == 'l' ? QColor(0xF0, 0xCD, 0x8C) : c == 's' ? QColor(0xB5, 0x7F, 0x38) : c == 'd' ? QColor(0x7E, 0x52, 0x20) : QColor(0xD8, 0xA6, 0x57);
}
}

QImage Crown::lit(const QImage& skin, qreal t) {
    QImage picture = skin.convertToFormat(QImage::Format_ARGB32);
    if (t >= kEnds || picture.width() < kLeft + kWide)
        return picture;
    for (int y = 0; y < kTall; ++y)
        for (int x = 0; x < kWide; ++x) {
            const QColor color = picture.pixelColor(kLeft + x, y);
            if (color.alpha())
                picture.setPixelColor(kLeft + x, y, heat(t, x) < 0 ? QColor(0, 0, 0, 0) : between(color, kHot, heat(t, x)));
        }
    return picture;
}

qreal Crown::light(qreal t) {
    if (t < kBegins || t >= kEnds)
        return 0;
    if (t < kComplete)
        return 0.45 * (t - kBegins) / (kComplete - kBegins);
    const qreal after = t - kComplete;
    return (0.5 + 0.08 * std::sin(after * 9) + 0.5 * std::exp(-after / 0.25)) * qMin<qreal>(1, (kEnds - t) / 0.6);
}

void Crown::glow(QPainter& painter, const QPointF& middle, qreal wide, qreal tall, qreal share) {
    if (share <= 0)
        return;
    painter.save();
    painter.translate(middle);
    painter.scale(1, tall / wide);
    QRadialGradient light(QPointF(0, 0), wide / 2);
    for (int i = 0; i <= 8; ++i) {
        QColor color = kGlow;
        const qreal at = i / 8.0, fall = std::exp(-at * at * 4) - std::exp(-4.0) * at;
        color.setAlphaF(qBound<qreal>(0, share * fall, 1));
        light.setColorAt(at, color);
    }
    painter.fillRect(QRectF(-wide / 2, -wide / 2, wide, wide), light);
    painter.restore();
}

Crown::Crown(PlayerView* player, QWidget* page) : QWidget(page), player(player), time([this]() {
    this->player->crown(time.now());
    update();
}) {
    setAttribute(Qt::WA_TransparentForMouseEvents);
    setAttribute(Qt::WA_NoSystemBackground);
    hide();
}

void Crown::begin() {
    if (isVisible() && !calm && time.now() < kAgain)
        return;
    calm = Motion::reduced();
    setGeometry(parentWidget()->rect());
    raise();
    show();
    UiSounds::play(UiSounds::Cue::Techno);
    const auto over = [this]() {
        player->crown(kEnds);
        hide();
    };
    if (calm) {
        time.set(1.75);
        QTimer::singleShot(int(kEnds * 1000), this, over);
        return;
    }
    time.set(0);
    time.to(kEnds, int(kEnds * 1000), Motion::Curve::Linear, over);
}

void Crown::paintEvent(QPaintEvent*) {
    const qreal t = time.now(), unit = player->unit();
    if (t >= kEnds)
        return;
    QPainter painter(this);
    const QPointF crown = QPointF(player->mapTo(parentWidget(), QPoint(0, 0))) + player->crownAt();
    glow(painter, crown, 15 * unit, 9 * unit, light(t) * 0.3);
    if (calm)
        return;
    for (int i = 0; i < 34; ++i)
        fly(painter, crown, t - kComplete, i, false, unit);
    for (int i = 0; i < 9; ++i)
        fly(painter, crown, t - kComplete, i, true, unit);
}

// One potato or piece of gold: up, to a side and down again. The same every time, so nothing has to be remembered between two frames.
void Crown::fly(QPainter& painter, const QPointF& from, qreal t, int i, bool potato, qreal unit) const {
    const int seed = potato ? 7 : 2;
    t -= 0.12 * noise(seed, i, 5);
    const qreal lives = potato ? 1.5 : 0.7 + 0.8 * noise(seed, i, 4);
    if (t < 0 || t > lives)
        return;
    const qreal scale = unit / 11.8, turn = 3.14159265 * (potato ? 1.12 + 0.76 * (i + noise(seed, i, 1)) / 9 : 1.04 + 0.92 * noise(seed, i, 1));
    const qreal speed = (potato ? 300 + 130 * noise(seed, i, 2) : 160 + 300 * noise(seed, i, 2)) * scale;
    const QPointF at = from + QPointF(std::cos(turn) * (speed * t + 40 * scale), std::sin(turn) * speed * t + 430 * scale * t * t);
    painter.setOpacity(qMin<qreal>(1, (lives - t) / 0.3));
    if (!potato) {
        const int size = qMax(2, qRound((3 + 4 * noise(seed, i, 3)) * scale));
        // Gold twinkles.
        painter.fillRect(QRect(qRound(at.x() - size / 2.0), qRound(at.y() - size / 2.0), size, size), kGold[(i + int(t * 12)) % 3]);
    } else {
        const int cell = qMax(1, qRound((2.4 + 1.2 * noise(seed, i, 3)) * scale)), left = qRound(at.x() - 4.5 * cell), top = qRound(at.y() - 3.5 * cell);
        for (int y = 0; y < 7; ++y)
            for (int x = 0; x < 9; ++x)
                if (kPotato[y][x] != '.')
                    painter.fillRect(QRect(left + x * cell, top + y * cell, cell, cell), brown(kPotato[y][x]));
    }
    painter.setOpacity(1);
}
