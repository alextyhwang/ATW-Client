#include "smoothscroll.h"

#include <QAbstractItemView>
#include <QApplication>
#include <QPlainTextEdit>
#include <QScrollBar>
#include <QVariantAnimation>
#include <QWheelEvent>
#include <cmath>

namespace {
constexpr int kNotch = 120, kEase = 170;
constexpr quint64 kGesture = 250;       // milliseconds
// Of a notch, for touchpads that only send parts of it. Three lines of 20, as Qt has it.
constexpr double kPixels = 60.0 / kNotch;
}

void SmoothScroll::install(QApplication& app, bool calm) { app.installEventFilter(new SmoothScroll(calm, &app)); }

SmoothScroll::Turn SmoothScroll::turn(const QWheelEvent* event) {
    static bool small = false;
    static quint64 last = 0;
    const bool goesOn = event->timestamp() - last < kGesture;
    last = event->timestamp();
    // Qt has real pixels from macOS and Wayland. On X11 they mean nothing.
    static const bool exact = QGuiApplication::platformName() != QLatin1String("xcb");
    if (exact && !event->pixelDelta().isNull()) {
        small = true;
        return {true, double(event->pixelDelta().y())};
    }
    const int units = event->angleDelta().y();
    // macOS counts lines of a mouse with notches, and a slow one is only a part. Elsewhere parts of a notch are fingers.
    static const bool mac = QGuiApplication::platformName() == QLatin1String("cocoa");
    if (mac) {
        small = false;
        return {false, units == 0 ? 0.0 : std::copysign(qBound(double(kNotch), std::abs(double(units)), 3.0 * kNotch), units)};
    }
    // A quick swipe can hit a whole notch by chance, so a gesture that began with small steps stays one.
    small = units % kNotch != 0 || (small && goesOn);
    return {small, small ? units * kPixels : double(units)};
}

int SmoothScroll::rows(const QWheelEvent* event, int row, double& rest) {
    const Turn turned = turn(event);
    if (!turned.small) {
        rest = 0;
        return turned.amount > 0 ? 1 : turned.amount < 0 ? -1 : 0;
    }
    if (rest * turned.amount < 0)
        rest = 0;
    rest += turned.amount;
    const int rows = int(rest / row);
    rest -= rows * row;
    return rows;
}

bool SmoothScroll::eventFilter(QObject* watched, QEvent* event) {
    if (event->type() != QEvent::Wheel || !watched->isWidgetType())
        return false;
    auto* area = qobject_cast<QAbstractScrollArea*>(watched->parent());
    if (!area || area->viewport() != watched || qobject_cast<QPlainTextEdit*>(area))
        return false;
    if (auto* view = qobject_cast<QAbstractItemView*>(area); view && view->verticalScrollMode() != QAbstractItemView::ScrollPerPixel)
        return false;
    return scroll(area, static_cast<QWheelEvent*>(event));
}

bool SmoothScroll::scroll(QAbstractScrollArea* area, const QWheelEvent* event) {
    QScrollBar* bar = area->verticalScrollBar();
    // Nothing to scroll here: the page around it may have something.
    if (bar->maximum() <= bar->minimum())
        return false;
    auto* own = dynamic_cast<Rows*>(area);
    const Turn turned = turn(event);
    if (own && !turned.small) {
        if (turned.amount != 0)
            own->notch(turned.amount / kNotch);
        return true;
    }
    if (!ways.contains(bar)) {
        connect(bar, &QObject::destroyed, this, [this, bar]() { ways.remove(bar); });
        ways[bar].target = bar->value();
    }
    Way& way = ways[bar];
    const bool easing = way.motion && way.motion->state() == QAbstractAnimation::Running;
    // Somebody else moved it since: the bar, a key or the page.
    if (!easing || bar->value() != way.set)
        way.target = bar->value();
    if (turned.small) {
        if (easing)
            way.motion->stop();
        if (way.rest * turned.amount < 0)
            way.rest = 0;
        way.rest += turned.amount;
        const int whole = int(way.rest);
        way.rest -= whole;
        // As from the bar itself, so that whoever else moves the list hears of it.
        if (whole)
            bar->setSliderPosition(bar->value() - whole);
        return true;
    }
    if (turned.amount == 0)
        return true;
    way.rest = 0;
    const double step = qMin(double(bar->singleStep()) * QApplication::wheelScrollLines(), double(bar->pageStep()));
    way.target = qBound(bar->minimum(), way.target - qRound(turned.amount / kNotch * step), bar->maximum());
    if (calm) {
        bar->setSliderPosition(way.target);
        return true;
    }
    if (!way.motion) {
        way.motion = new QVariantAnimation(bar);
        way.motion->setDuration(kEase);
        way.motion->setEasingCurve(QEasingCurve::OutCubic);
        connect(way.motion, &QVariantAnimation::valueChanged, this, [this, bar](const QVariant& value) {
            Way& way = ways[bar];
            if (way.motion->state() != QAbstractAnimation::Running)
                return;
            if (bar->value() != way.set) {
                way.motion->stop();
                return;
            }
            bar->setSliderPosition(value.toInt());
            way.set = bar->value();
        });
    }
    way.motion->stop();
    way.set = bar->value();
    // From wherever it is, so quick turns of the wheel run into each other.
    way.motion->setStartValue(bar->value());
    way.motion->setEndValue(way.target);
    way.motion->start();
    return true;
}
