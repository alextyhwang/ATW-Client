#include "playerview.h"

#include "gui/widgets/crown.h"
#include "gui/widgets/skeleton.h"

#include <QKeyEvent>
#include <QMouseEvent>
#include <QPainter>
#include <QTimer>
#include <QVector>
#include <QtMath>

#include <cmath>
#include <limits>

#include "core/look/lookclient.h"
#include "launch/launchshow.h"

namespace {
constexpr float kPitch = 9;
constexpr float kDegrees = 0.8f;    // of turning for each pixel dragged
constexpr int kSmooth = 2;          // drawn this much larger, so that slanted edges are smooth

struct Turn {
    float ca, sa, cb, sb;
};

struct Canvas {
    QImage image;
    QVector<float> depth;
};

// The game's light: Body.light in weave-mods/atw-rebrand.
float light(float nx, float ny, float nz) {
    return qMin(1.f, 0.6f + 0.46f * qMax(0.f, -0.3f * nx - 0.45f * ny + 0.84f * nz));
}

// Every side is a flat parallelogram seen without perspective, so its texture
// coordinates change evenly across the screen.
void draw(Canvas& canvas, const QVector<LookSide>& sides, const QImage& texture, const Turn& t, float scale, float tall) {
    if (texture.isNull())
        return;
    const int width = canvas.image.width(), height = canvas.image.height();
    const float grid = texture.width() / 64.f;     // larger capes have finer pixels
    for (const LookSide& side : sides) {
        const float* n = side.normal;
        float nz = n[2] * t.ca - n[0] * t.sa;
        const float nx = n[0] * t.ca + n[2] * t.sa, ny = n[1] * t.cb + nz * t.sb;
        nz = nz * t.cb - n[1] * t.sb;
        const float bright = light(nx, ny, nz);
        float x[4], y[4], z[4];
        for (int i = 0; i < 4; ++i) {
            const float* c = side.corner[i];
            const float px = c[0] * t.ca + c[2] * t.sa, pz = c[2] * t.ca - c[0] * t.sa, py = c[1] - tall / 2;
            x[i] = width / 2.f + px * scale;
            y[i] = height / 2.f + (py * t.cb + pz * t.sb) * scale;
            z[i] = pz * t.cb - py * t.sb;
        }
        const float ax = x[1] - x[0], ay = y[1] - y[0], bx = x[3] - x[0], by = y[3] - y[0], area = ax * by - ay * bx;
        if (std::fabs(area) < 0.01f)
            continue;       // seen from its edge
        const float u0 = side.corner[0][3], v0 = side.corner[0][4], u1 = side.corner[1][3], v1 = side.corner[3][4];
        const int left = qMax(0, int(std::floor(qMin(qMin(x[0], x[1]), qMin(x[2], x[3]))))),
                  right = qMin(width - 1, int(std::ceil(qMax(qMax(x[0], x[1]), qMax(x[2], x[3]))))),
                  top = qMax(0, int(std::floor(qMin(qMin(y[0], y[1]), qMin(y[2], y[3]))))),
                  bottom = qMin(height - 1, int(std::ceil(qMax(qMax(y[0], y[1]), qMax(y[2], y[3])))));
        for (int row = top; row <= bottom; ++row) {
            QRgb* line = reinterpret_cast<QRgb*>(canvas.image.scanLine(row));
            for (int column = left; column <= right; ++column) {
                const float dx = column + 0.5f - x[0], dy = row + 0.5f - y[0];
                const float across = (dx * by - dy * bx) / area, down = (ax * dy - ay * dx) / area;
                if (across < 0 || across > 1 || down < 0 || down > 1)
                    continue;
                float& before = canvas.depth[row * width + column];
                const float deep = z[0] + (z[1] - z[0]) * across + (z[3] - z[0]) * down;
                if (deep < before)
                    continue;
                // Never the pixel past the end of the side.
                const float u = qBound(qMin(u0, u1) + 0.01f, u0 + (u1 - u0) * across, qMax(u0, u1) - 0.01f);
                const float v = qBound(qMin(v0, v1) + 0.01f, v0 + (v1 - v0) * down, qMax(v0, v1) - 0.01f);
                const QPoint at(int(u * grid), int(v * grid));
                if (!texture.valid(at))
                    continue;
                const QRgb color = texture.pixel(at);
                const int alpha = qAlpha(color);
                if (alpha < 26)
                    continue;       // the game leaves these out too
                before = deep;
                const float share = alpha / 255.f;
                const QRgb under = line[column];    // premultiplied
                auto mix = [&](int over, int below) { return qBound(0, qRound(over * bright * share + below * (1 - share)), 255); };
                line[column] = qRgba(mix(qRed(color), qRed(under)), mix(qGreen(color), qGreen(under)), mix(qBlue(color), qBlue(under)),
                                     qRound(alpha + qAlpha(under) * (1 - share)));
            }
        }
    }
}
}

QImage PlayerView::render(const LookModel& model, const QImage& skin, bool slim, const QImage& cape,
                          QSize size, float scale, float yaw, float pitch) {
    Canvas canvas{QImage(size * kSmooth, QImage::Format_ARGB32_Premultiplied), {}};
    canvas.image.fill(Qt::transparent);
    canvas.depth.fill(-std::numeric_limits<float>::max(), canvas.image.width() * canvas.image.height());
    const float a = qDegreesToRadians(yaw), b = qDegreesToRadians(pitch);
    const Turn turn{std::cos(a), std::sin(a), std::cos(b), std::sin(b)};
    const float s = scale * kSmooth;
    draw(canvas, slim ? model.slim : model.classic, skin, turn, s, model.tall);
    draw(canvas, model.cape, cape, turn, s, model.tall);
    draw(canvas, slim ? model.slimOuter : model.classicOuter, skin, turn, s, model.tall);
    return canvas.image.scaled(size, Qt::IgnoreAspectRatio, Qt::SmoothTransformation);
}

PlayerView::PlayerView(QWidget* parent) : QWidget(parent), still(LaunchShow::reducedMotion()), there([this]() { update(); }) {
    there.set(1);
    setCursor(Qt::OpenHandCursor);
    setFocusPolicy(Qt::TabFocus);
    setAccessibleName(QStringLiteral("Your player"));
    timer = new QTimer(this);
    timer->setInterval(16);
    connect(timer, &QTimer::timeout, this, &PlayerView::step);
}

void PlayerView::setLook(const LookModel* shape, const QImage& newSkin, bool newSlim, const QImage& newCape) {
    if (model == shape && skin.cacheKey() == newSkin.cacheKey() && slim == newSlim && cape.cacheKey() == newCape.cacheKey())
        return;
    model = shape;
    skin = newSkin;
    slim = newSlim;
    cape = newCape;
    turnShape();
    turned();
}

void PlayerView::setExpected(bool now) {
    if (expected == now)
        return;
    expected = now;
    turnShape();
    update();
}

void PlayerView::turnShape() {
    const bool now = expected && (!model || skin.isNull());
    if (now == shaped)
        return;
    shaped = now;
    there.set(0);
    there.to(1, Motion::kShort);
}

void PlayerView::turnTo(float view) {
    target = view + 360 * std::round((yaw - view) / 360);
    if (still) {
        yaw = target;
        return turned();
    }
    last.start();
    timer->start();
}

void PlayerView::step() {
    const float share = 1 - std::exp(-last.restart() / 110.f);
    yaw += (target - yaw) * share;
    if (std::fabs(target - yaw) < 0.2f) {
        yaw = target;
        timer->stop();
    }
    turned();
}

void PlayerView::turned() {
    drawn = QImage();
    update();
}

void PlayerView::crown(qreal seconds) {
    crowned = seconds;
    turned();
}

void PlayerView::paintEvent(QPaintEvent*) {
    const auto shape = [this](QPainter& painter, qreal opacity) {
        painter.setOpacity(opacity);
        Skeleton::figure(painter, this, {width() / 2.0 - 8 * unit(), height() / 2.0 - 16 * unit()}, unit(), QColor(0x29, 0x29, 0x2D));
        painter.setOpacity(1);
    };
    if (!model || skin.isNull()) {
        QPainter painter(this);
        if (shaped)
            shape(painter, there.now());
        return;
    }
    const qreal dpr = devicePixelRatioF();
    const QSize pixels = size() * dpr;
    if (drawn.size() != pixels) {
        const float scale = float(qMin(pixels.height() / 36.0, pixels.width() / 21.0));
        drawn = render(*model, crowned < Crown::kEnds ? Crown::lit(skin, crowned) : skin, slim, cape, pixels, scale, yaw, kPitch);
        drawn.setDevicePixelRatio(dpr);
    }
    QPainter painter(this);
    if (crowned < Crown::kEnds) {
        const qreal light = Crown::light(crowned);
        Crown::glow(painter, crownAt(), 25 * unit(), 19 * unit(), light * 0.95);
        Crown::glow(painter, crownAt(), 15 * unit(), 9 * unit(), light * 1.2);
    }
    painter.drawImage(0, 0, drawn);
    if (there.now() < 1)
        shape(painter, 1 - there.now());
    if (hasFocus()) {
        painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 90), 2));
        painter.drawRect(rect().adjusted(2, 2, -3, -3));
    }
}

void PlayerView::mousePressEvent(QMouseEvent* event) {
    if (event->button() != Qt::LeftButton)
        return;
    timer->stop();
    grabbed = event->position().x();
    setCursor(Qt::ClosedHandCursor);
}

void PlayerView::mouseMoveEvent(QMouseEvent* event) {
    if (!(event->buttons() & Qt::LeftButton))
        return;
    yaw = target = yaw + float(event->position().x() - grabbed) * kDegrees;
    grabbed = event->position().x();
    turned();
}

void PlayerView::mouseReleaseEvent(QMouseEvent*) {
    setCursor(Qt::OpenHandCursor);
}

void PlayerView::keyPressEvent(QKeyEvent* event) {
    if (event->key() != Qt::Key_Left && event->key() != Qt::Key_Right)
        return QWidget::keyPressEvent(event);
    turnTo(target + (event->key() == Qt::Key_Left ? -30 : 30));
}
