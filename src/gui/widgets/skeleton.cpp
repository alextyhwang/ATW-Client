#include "skeleton.h"

#include <QDir>
#include <QFile>
#include <QFileInfo>
#include <QJsonDocument>
#include <QJsonObject>
#include <QPainter>
#include <QPointer>
#include <QVector>
#include <QWidget>

#include <cmath>
#include <utility>

#include "gui/style/motion.h"
#include "util/fs.h"

namespace {
constexpr int kRow = 8, kSlant = 4;         // each row of the band begins a little further left than the one above
constexpr int kPart = 20;
constexpr int kAlpha[] = {6, 12, 18, 12, 6};
constexpr int kBand = kPart * 5;
constexpr int kSpeed = 460;                 // pixels a second
constexpr int kStep = 2;
constexpr int kAlone = 40;                  // so many frames without a shape, and the light goes out

QJsonObject counts;
bool countsRead = false;

QString countsFile() { return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/cache/shapes.json")); }

class Light {
public:
    static Light& instance() {
        static Light* light = new Light();
        return *light;
    }

    // False when nothing is to move.
    bool join(QWidget* widget, const QRectF& piece) {
        if (Motion::reduced())
            return false;
        const QRect area = piece.toAlignedRect().adjusted(-2, -2, 2, 2);
        bool known = false;
        for (auto& each : seen)
            if (each.first == widget) {
                each.second |= area;
                known = true;
            }
        if (!known)
            seen.append({widget, area});
        if (!on) {
            on = true;
            alone = 0;
            window = widget->window()->size();
            start();
        }
        return true;
    }

    bool on = false;
    int at = -kBand;            // where the band begins in the window's first row

private:
    Light() : sweep([this]() { step(); }) {}

    void start() {
        const int way = window.width() + window.height() * kSlant / kRow + kBand;
        sweep.set(0);
        sweep.to(way, way * 1000 / kSpeed, Motion::Curve::Linear, [this]() {
            if (on)
                start();
        });
    }

    void step() {
        const int now = int(sweep.now()) / kStep * kStep - kBand;
        if (!on || now == at)
            return;
        at = now;
        if (seen.isEmpty()) {
            if (++alone > kAlone) {
                on = false;
                sweep.set(0);
            }
            return;
        }
        alone = 0;
        // Who still has a shape says so again when it paints.
        for (const auto& each : std::exchange(seen, {}))
            if (each.first)
                each.first->update(each.second);
    }

    Motion sweep;
    QVector<std::pair<QPointer<QWidget>, QRect>> seen;
    QSize window;
    int alone = 0;
};
}

Skeleton::Skeleton(std::function<void()> renew) : renew(std::move(renew)) {
    timer.setSingleShot(true);
    QObject::connect(&timer, &QTimer::timeout, &timer, [this]() {
        if (!shown) {
            shown = true;
            timer.start(kLeastMs);
        } else {
            shown = missing;
        }
        this->renew();
    });
}

void Skeleton::expect(bool more) {
    missing = more;
    if (!shown && more && !timer.isActive())
        timer.start(kPatienceMs);
    else if (!shown && !more)
        timer.stop();
    else if (shown && !more && !timer.isActive())
        shown = false;
}

bool Skeleton::moving() { return Light::instance().on; }

void Skeleton::paint(QPainter& painter, QWidget* on, const QRectF& piece, const QColor& color) {
    painter.fillRect(piece, color);
    light(painter, on, piece);
}

void Skeleton::light(QPainter& painter, QWidget* on, const QRectF& piece) {
    Light& light = Light::instance();
    if (!light.join(on, piece))
        return;
    // The rows are those of the window, so the band goes on from one piece to the next.
    const QPoint from = on->mapTo(on->window(), QPoint());
    for (int row = int(std::floor((piece.top() + from.y()) / kRow)); row * kRow - from.y() < piece.bottom(); ++row) {
        const int left = light.at - row * kSlant - from.x();
        for (int part = 0; part < 5; ++part) {
            const QRectF lit = QRectF(left + part * kPart, row * kRow - from.y(), kPart, kRow) & piece;
            if (!lit.isEmpty())
                painter.fillRect(lit, QColor(255, 255, 255, kAlpha[part]));
        }
    }
}

void Skeleton::figure(QPainter& painter, QWidget* on, const QPointF& topLeft, qreal pixel, const QColor& color) {
    for (const QRectF& part : {QRectF(4, 0, 8, 8), QRectF(0, 8, 16, 12), QRectF(4, 20, 8, 12)})
        paint(painter, on, QRectF(topLeft.x() + part.x() * pixel, topLeft.y() + part.y() * pixel, part.width() * pixel, part.height() * pixel), color);
}

int Skeleton::last(const QString& what, int fits) {
    if (!countsRead) {
        countsRead = true;
        QFile file(countsFile());
        if (file.open(QIODevice::ReadOnly))
            counts = QJsonDocument::fromJson(file.readAll()).object();
    }
    return qMax(0, counts.value(what).toInt(fits));
}

void Skeleton::remember(const QString& what, int count) {
    if (last(what, -1) == count && counts.contains(what))
        return;
    counts[what] = count;
    QDir().mkpath(QFileInfo(countsFile()).path());
    QFile file(countsFile());
    if (file.open(QIODevice::WriteOnly))
        file.write(QJsonDocument(counts).toJson(QJsonDocument::Compact));
}
