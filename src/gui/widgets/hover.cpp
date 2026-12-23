#include "hover.h"

#include <QEvent>
#include <QHoverEvent>
#include <QLinearGradient>
#include <QPainter>
#include <QPainterPath>
#include <QWidget>
#include <QtMath>

#include "launch/launchshow.h"

Hover::Hover(QWidget* widget) : QObject(widget), widget(widget) {
    fade.setEasingCurve(QEasingCurve::OutCubic);
    connect(&fade, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) {
        now = value.toReal();
        this->widget->update();
    });
    sweep.setStartValue(0.0);
    sweep.setEndValue(1.0);
    sweep.setDuration(520);
    sweep.setEasingCurve(QEasingCurve::OutQuad);
    connect(&sweep, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) {
        swept = value.toReal();
        this->widget->update();
    });
    widget->installEventFilter(this);
}

bool Hover::eventFilter(QObject* watched, QEvent* event) {
    const bool in = event->type() == QEvent::HoverEnter;
    if (event->type() == QEvent::HoverMove || in) {
        const QPointF p = static_cast<QHoverEvent*>(event)->position();
        at = {qBound<qreal>(-1, 2 * p.x() / qMax(1, widget->width()) - 1, 1), qBound<qreal>(-1, 2 * p.y() / qMax(1, widget->height()) - 1, 1)};
        widget->update();
    }
    if (in || event->type() == QEvent::HoverLeave) {
        const bool on = in && widget->isEnabled();
        fade.stop();
        if (LaunchShow::reducedMotion()) {
            now = on;
            widget->update();
        } else {
            fade.setStartValue(now);
            fade.setEndValue(on ? 1.0 : 0.0);
            fade.setDuration(on ? 130 : 240);
            fade.start();
            if (on) {
                sweep.stop();
                sweep.start();
            }
        }
    }
    return QObject::eventFilter(watched, event);
}

qreal Hover::hop() const {
    return swept < 1 ? qSin(M_PI * qMin<qreal>(1, swept * 1.25)) : 0;
}

void Hover::paintSheen(QPainter& painter, const QRectF& area, int strength) const {
    if (swept <= 0 || swept >= 1)
        return;
    const qreal wide = qMax<qreal>(26, area.width() * 0.16), slant = area.height() * 0.5;
    const qreal x = area.left() - wide - slant + swept * (area.width() + 2 * wide + 2 * slant);
    QPainterPath band;
    band.moveTo(x + slant, area.top());
    band.lineTo(x + slant + wide, area.top());
    band.lineTo(x - slant + wide, area.bottom());
    band.lineTo(x - slant, area.bottom());
    band.closeSubpath();
    QLinearGradient light(x - slant / 2, 0, x + wide + slant / 2, 0);
    light.setColorAt(0, QColor(255, 255, 255, 0));
    light.setColorAt(0.5, QColor(255, 255, 255, int(strength * qSin(M_PI * swept))));
    light.setColorAt(1, QColor(255, 255, 255, 0));
    painter.save();
    painter.setClipRect(area, Qt::IntersectClip);
    painter.fillPath(band, light);
    painter.restore();
}
