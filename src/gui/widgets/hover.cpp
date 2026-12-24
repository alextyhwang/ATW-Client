#include "hover.h"

#include <QEvent>
#include <QPainter>
#include <QWidget>

namespace {
constexpr qreal kMost = 0.035;
}

Hover::Hover(QWidget* widget) : QObject(widget), widget(widget), change([widget]() { widget->update(); }) {
    widget->installEventFilter(this);
}

bool Hover::eventFilter(QObject* watched, QEvent* event) {
    if (event->type() == QEvent::HoverEnter || event->type() == QEvent::HoverLeave)
        change.to(event->type() == QEvent::HoverEnter && widget->isEnabled() ? 1 : 0, Motion::kQuick);
    return QObject::eventFilter(watched, event);
}

qreal Hover::scale(const QRectF& face, qreal room) const {
    return 1 + qMin(kMost, 2 * room / face.width()) * change.now();
}

void Hover::grow(QPainter& painter, const QRectF& face, qreal room) const {
    if (change.now() <= 0)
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
