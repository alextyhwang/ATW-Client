#include "segmentswitch.h"

#include <QFocusEvent>
#include <QFontMetrics>
#include <QKeyEvent>
#include <QMouseEvent>
#include <QPainter>
#include <QVariantAnimation>

#include "gui/style/atwtheme.h"
#include "launch/launchshow.h"

using namespace AtwTheme;

namespace {
constexpr int kType = 16;
constexpr int kHeight = 30;
constexpr int kInset = 3;
constexpr int kEdge = 3;
constexpr int kSlideMs = 150;
}

SegmentSwitch::SegmentSwitch(const QStringList& names, QWidget* parent)
    : QWidget(parent), names(names), still(LaunchShow::reducedMotion()) {
    setMouseTracking(true);
    setFocusPolicy(Qt::TabFocus);
    setCursor(Qt::PointingHandCursor);
    setSizePolicy(QSizePolicy::Preferred, QSizePolicy::Fixed);
    slide = new QVariantAnimation(this);
    slide->setDuration(kSlideMs);
    slide->setEasingCurve(QEasingCurve::OutCubic);
    connect(slide, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) {
        at = value.toReal();
        update();
    });
}

QSize SegmentSwitch::sizeHint() const {
    const QFontMetrics metrics(AtwTheme::font(kType));
    int widest = 0;
    for (const QString& name : names)
        widest = qMax(widest, metrics.horizontalAdvance(name));
    return {int(names.size()) * (widest + 24) + 2 * kInset, kHeight};
}

qreal SegmentSwitch::partWidth() const {
    return (width() - 2 * kInset) / qreal(names.size());
}

void SegmentSwitch::setCurrent(int index) {
    if (index == chosen || index < 0 || index >= names.size())
        return;
    chosen = index;
    slide->stop();
    if (still || !isVisible()) {
        at = index;
        update();
        return;
    }
    // From wherever it is, so a quick second click turns it around smoothly.
    slide->setStartValue(at);
    slide->setEndValue(qreal(index));
    slide->start();
}

void SegmentSwitch::pick(int index) {
    if (index < 0 || index >= names.size() || index == chosen)
        return;
    setCurrent(index);
    emit picked(index);
}

void SegmentSwitch::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    painter.setFont(AtwTheme::font(kType));
    const QFontMetricsF metrics(painter.font());
    painter.fillRect(rect(), QColor(0x17171A));
    painter.fillRect(QRect(0, height() - 1, width(), 1), QColor(0x323236));
    const qreal part = partWidth(), faceHeight = height() - 2 * kInset - kEdge;
    const bool on = isEnabled();
    paintSurface(painter, QRectF(qRound(kInset + part * at), kInset, qRound(part), faceHeight), on ? selectedTabSurface() : tabSurface(), kEdge);
    for (int i = 0; i < names.size(); ++i) {
        const QPointF baseline(kInset + part * i + (part - metrics.horizontalAdvance(names[i])) / 2,
                               kInset + (faceHeight + metrics.ascent()) / 2);
        painter.setPen(QColor(0, 0, 0, 90));
        painter.drawText(baseline + QPointF(0, 2), names[i]);
        painter.setPen(QColor(!on ? Color::InactiveText : i == chosen || i == hot ? Color::ActiveText : Color::Label));
        painter.drawText(baseline, names[i]);
    }
    if (keyboard && hasFocus()) {
        painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 140), 1));
        painter.drawRect(rect().adjusted(0, 0, -1, -1));
    }
}

void SegmentSwitch::mousePressEvent(QMouseEvent* event) {
    if (event->button() == Qt::LeftButton)
        pick(int((event->position().x() - kInset) / partWidth()));
}

void SegmentSwitch::mouseMoveEvent(QMouseEvent* event) {
    const int now = int((event->position().x() - kInset) / partWidth());
    if (now != hot) {
        hot = now;
        update();
    }
}

void SegmentSwitch::leaveEvent(QEvent*) {
    hot = -1;
    update();
}

void SegmentSwitch::keyPressEvent(QKeyEvent* event) {
    if (event->key() == Qt::Key_Left)
        pick(chosen - 1);
    else if (event->key() == Qt::Key_Right)
        pick(chosen + 1);
    else
        QWidget::keyPressEvent(event);
}

void SegmentSwitch::focusInEvent(QFocusEvent* event) {
    // Focus also comes here by itself when the button that had it is turned off.
    keyboard = window()->testAttribute(Qt::WA_KeyboardFocusChange);
    QWidget::focusInEvent(event);
    update();
}

void SegmentSwitch::focusOutEvent(QFocusEvent* event) {
    QWidget::focusOutEvent(event);
    update();
}

void SegmentSwitch::changeEvent(QEvent* event) {
    if (event->type() == QEvent::EnabledChange)
        update();
    QWidget::changeEvent(event);
}
