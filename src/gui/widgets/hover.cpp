#include "hover.h"

#include <QEvent>
#include <QPainter>
#include <QWidget>

#include "launch/launchshow.h"

namespace {
constexpr qreal kMost = 0.035;
}

Hover::Hover(QWidget* widget) : QObject(widget), widget(widget) {
    change.setEasingCurve(QEasingCurve::OutCubic);
    change.setDuration(140);
    connect(&change, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) {
        now = value.toReal();
        this->widget->update();
    });
    widget->installEventFilter(this);
}

bool Hover::eventFilter(QObject* watched, QEvent* event) {
    if (event->type() == QEvent::HoverEnter || event->type() == QEvent::HoverLeave) {
        const qreal to = event->type() == QEvent::HoverEnter && widget->isEnabled() ? 1 : 0;
        change.stop();
        if (LaunchShow::reducedMotion()) {
            now = to;
            widget->update();
        } else {
            change.setStartValue(now);
            change.setEndValue(to);
            change.start();
        }
    }
    return QObject::eventFilter(watched, event);
}

qreal Hover::scale(const QRectF& face, qreal room) const {
    return 1 + qMin(kMost, 2 * room / face.width()) * now;
}

void Hover::grow(QPainter& painter, const QRectF& face, qreal room) const {
    if (now <= 0)
        return;
    const qreal size = scale(face, room);
    painter.translate(face.center());
    painter.scale(size, size);
    painter.translate(-face.center());
    painter.setRenderHint(QPainter::SmoothPixmapTransform);
}

QRectF Hover::grown(const QRectF& face, qreal room) const {
    QRectF result(QPointF(), face.size() * scale(face, room));
    result.moveCenter(face.center());
    return result;
}
