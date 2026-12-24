#include "passage.h"

#include <QCoreApplication>
#include <QPaintEvent>
#include <QPainter>
#include <QWidget>
#include <QtMath>

#include <cstring>

#include "gui/style/atwtheme.h"

namespace {
constexpr int kTile = 32;           // of the picture's pixels
constexpr qreal kLeaves = 0.3;      // the part of the time in which the old one is gone
constexpr int kSide = 14, kDown = 28;
constexpr int kStrip = 128;         // of the picture's pixels
constexpr qreal kAtOnce = 700000;   // pixels of real widgets that one frame can paint
constexpr qreal kThere = 0.985;     // nobody sees the rest

QRect scaled(const QRect& rect, qreal by) { return QRectF(rect.x() * by, rect.y() * by, rect.width() * by, rect.height() * by).toAlignedRect(); }

// Where a picture differs from the other, or from one color without it, in whole tiles.
QRect differs(const QImage& picture, const QImage& other, QRgb ground, int from, int to) {
    const int width = picture.width(), columns = (width + kTile - 1) / kTile;
    int first = columns, last = -1, top = -1, bottom = -1;
    for (int y = from; y < qMin(to, picture.height()); ++y) {
        const QRgb* line = reinterpret_cast<const QRgb*>(picture.constScanLine(y));
        const QRgb* with = other.isNull() ? nullptr : reinterpret_cast<const QRgb*>(other.constScanLine(y));
        auto same = [&](int column) {
            const int begin = column * kTile, end = qMin(begin + kTile, width);
            if (with)
                return !std::memcmp(line + begin, with + begin, size_t(end - begin) * sizeof(QRgb));
            for (int x = begin; x < end; ++x)
                if (line[x] != ground)
                    return false;
            return true;
        };
        int left = 0, right = columns - 1;
        while (left < columns && same(left))
            ++left;
        if (left == columns)
            continue;
        while (right > left && right > last && same(right))
            --right;
        first = qMin(first, left);
        last = qMax(last, right);
        top = top < 0 ? y : top;
        bottom = y;
    }
    return last < 0 ? QRect() : QRect(first * kTile, top, qMin((last + 1) * kTile, width) - first * kTile, bottom + 1 - top);
}
}

class Passage::Strip : public QWidget {
public:
    Strip(Passage* passage, const QRect& place) : QWidget(passage->area), passage(passage) {
        setAttribute(Qt::WA_TransparentForMouseEvents);
        setAttribute(Qt::WA_OpaquePaintEvent);
        setGeometry(place);
    }

protected:
    void paintEvent(QPaintEvent* event) override {
        QPainter painter(this);
        const QPoint corner = pos() - passage->place().topLeft();
        // One pixel of the pictures is one of the screen.
        painter.scale(1 / passage->dpr, 1 / passage->dpr);
        painter.translate(-corner.x() * passage->dpr, -corner.y() * passage->dpr);
        passage->paint(painter, scaled(event->rect().translated(corner), passage->dpr), dirty);
    }

public:
    QRect dirty;        // the part of the pictures that changes in this strip

private:
    Passage* const passage;
};

Passage::Passage(QWidget* area, Ground ground)
    : QObject(area), area(area), ground(ground), change([this]() {
          if (still())
              return;
          for (Strip* strip : strips)
              if (!strip->dirty.isEmpty())
                  strip->update(scaled(strip->dirty, 1 / dpr).translated(place().topLeft() - strip->pos()));
      }), leave([this]() {
          while (!strips.isEmpty() && strips.size() > leave.target() - leave.now())
              delete strips.takeFirst();
          if (strips.isEmpty())
              old = fresh = QImage();
      }) {}

QRect Passage::place() const { return part.isNull() ? area->rect() : part; }

QImage Passage::picture() {
    const QRect from = place();
    QImage image(QSize(qCeil(from.width() * dpr), qCeil(from.height() * dpr)), QImage::Format_RGB32);
    image.fill(QColor(AtwTheme::Color::Frame));
    if (moving()) {
        // As it is at this moment, in the middle of the change before.
        QPainter painter(&image);
        paint(painter, image.rect(), image.rect());
        return image;
    }
    image.setDevicePixelRatio(dpr);
    area->render(&image, QPoint(), from, ground == Ground::Anything ? QWidget::DrawWindowBackground | QWidget::DrawChildren : QWidget::RenderFlags(QWidget::DrawChildren));
    image.setDevicePixelRatio(1);
    return image;
}

void Passage::before(const QRect& wanted) {
    if (!area->isVisible() || area->window()->isMinimized() || Motion::reduced()) {
        end();
        return;
    }
    if (!moving()) {
        end();
        part = wanted;
        dpr = area->devicePixelRatioF();
    }
    old = picture();
    // The last change is over, wherever it was.
    qDeleteAll(strips);
    strips.clear();
    change.set(0);
    fresh = QImage();
    part = wanted;
}

void Passage::go(Way wanted) {
    if (old.isNull())
        return;
    way = wanted;
    // What the change asked for would be done after this, and be seen moving.
    QCoreApplication::sendPostedEvents(nullptr, QEvent::LayoutRequest);
    fresh = picture();
    start(way == Way::Sink ? Motion::kLong : way == Way::Here ? Motion::kShort : Motion::kPage);
}

void Passage::arrive() {
    if (!area->isVisible() || area->window()->isMinimized() || Motion::reduced() || moving())
        return;
    end();
    part = {};
    way = Way::Here;
    dpr = area->devicePixelRatioF();
    QCoreApplication::sendPostedEvents(nullptr, QEvent::LayoutRequest);
    fresh = picture();
    start(Motion::kShort);
}

// What changes between these rows of the pictures.
QRect Passage::changes(int top, int bottom) const {
    const QRgb card = QColor(AtwTheme::Color::Frame).rgb();
    QRect rect;
    if (way == Way::Sink) {
        // The old one comes down into them from above.
        rect = old.size() == fresh.size() ? differs(old, fresh, 0, qMax(0, top - qRound(kDown * dpr)), bottom) : QRect(0, top, fresh.width(), bottom - top);
        if (!rect.isEmpty())
            rect = QRect(rect.x(), top, rect.width(), bottom - top);
    } else if (way == Way::Here && old.size() == fresh.size()) {
        rect = differs(old, fresh, 0, top, bottom);
    } else {
        const int side = way == Way::Here ? 0 : qRound(kSide * dpr);
        rect = differs(fresh, {}, card, top, bottom);
        if (!old.isNull())
            rect |= differs(old, {}, card, top, bottom);
        if (!rect.isEmpty())
            rect.adjust(-side, 0, side, 0);
    }
    return rect & fresh.rect();
}

void Passage::start(int ms) {
    const QRect whole = place();
    const int height = qMax(16, qRound(kStrip / dpr));
    bool any = false;
    for (int top = 0; top < whole.height(); top += height) {
        const int bottom = qMin(top + height, whole.height());
        Strip* strip = new Strip(this, QRect(whole.x(), whole.y() + top, whole.width(), bottom - top));
        strip->dirty = changes(qRound(top * dpr), qMin(qRound(bottom * dpr), fresh.height()));
        any |= !strip->dirty.isEmpty();
        strips << strip;
    }
    if (!any)
        return end();
    for (Strip* strip : strips) {
        strip->show();
        strip->raise();
    }
    change.set(old.isNull() ? kLeaves : 0);
    change.to(1, ms, Motion::Curve::Linear, [this, whole]() {
        leave.set(0);
        leave.follow(strips.size(), qCeil(whole.width() * dpr * whole.height() * dpr / kAtOnce) * 16);
    });
}

void Passage::end() {
    change.set(0);
    leave.set(0);
    qDeleteAll(strips);
    strips.clear();
    old = fresh = QImage();
}

// It has arrived as far as anybody can see, and has been painted so.
bool Passage::still() {
    const qreal now = change.now(), part = way == Way::Sink ? Motion::easeOut(now) : Motion::easeOut(qMax<qreal>(0, (now - kLeaves) / (1 - kLeaves)));
    const bool there = part >= kThere, before = arrived;
    arrived = there;
    return there && before;
}

int Passage::shift(qreal done) const {
    const int direction = way == Way::Forward ? 1 : way == Way::Back ? -1 : 0;
    return qRound(direction * kSide * dpr * done);
}

void Passage::paint(QPainter& painter, const QRect& exposed, const QRect& dirty) {
    const qreal now = change.now();
    const QRect moves = dirty & exposed;
    if (moves != exposed) {
        // The first time, or something was over the window: what does not change is painted too.
        painter.fillRect(exposed, QColor(AtwTheme::Color::Frame));
        painter.drawImage(exposed.topLeft(), fresh, exposed);
    }
    // The part of a picture that is moved by so much and lies in what is painted.
    auto draw = [&](const QImage& picture, const QPoint& by, qreal opacity) {
        const QRect from = moves.translated(-by) & picture.rect();
        painter.setOpacity(opacity);
        painter.drawImage(from.topLeft() + by, picture, from);
    };
    if (way == Way::Sink) {
        const qreal gone = Motion::easeOut(now);
        draw(fresh, {}, 1);
        if (gone < kThere)
            draw(old, {0, qRound(kDown * dpr * gone)}, 1 - gone);
    } else if (now >= 1 || Motion::easeOut(qMax<qreal>(0, (now - kLeaves) / (1 - kLeaves))) >= kThere) {
        draw(fresh, {}, 1);
    } else {
        painter.fillRect(moves, QColor(AtwTheme::Color::Frame));
        const qreal gone = now / kLeaves, there = Motion::easeOut(qMax<qreal>(0, (now - kLeaves) / (1 - kLeaves)));
        if (now < kLeaves)
            draw(old, {-shift(gone * 0.5), 0}, 1 - gone);
        else
            draw(fresh, {shift(1 - there), 0}, there);
    }
}
