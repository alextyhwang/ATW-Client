//
// Accent swatches. See accentpicker.h.
//

#include "accentpicker.h"

#include <QButtonGroup>
#include <QFocusEvent>
#include <QGridLayout>
#include <QPainter>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"

using namespace AtwTheme;

namespace {
constexpr int kRing = 4;   // room for the selection outline
}

AccentSwatch::AccentSwatch(int preset, bool large, QWidget* parent)
    : QAbstractButton(parent), preset(preset), large(large) {
    const QString name = accentPresets()[preset].name;
    setCheckable(true);
    setAttribute(Qt::WA_Hover);
    setCursor(Qt::PointingHandCursor);
    setFocusPolicy(Qt::StrongFocus);
    setText(name);
    setToolTip(name);
    setAccessibleName(name);
    setSizePolicy(large ? QSizePolicy::Expanding : QSizePolicy::Fixed, QSizePolicy::Fixed);
}

QSize AccentSwatch::sizeHint() const {
    return large ? QSize(110, 72) : QSize(32, 28);
}

void AccentSwatch::focusInEvent(QFocusEvent* event) {
    keyboardFocus = event->reason() != Qt::MouseFocusReason;
    QAbstractButton::focusInEvent(event);
}

void AccentSwatch::focusOutEvent(QFocusEvent* event) {
    keyboardFocus = false;
    QAbstractButton::focusOutEvent(event);
}

void AccentSwatch::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    painter.setRenderHint(QPainter::Antialiasing, false);
    const AccentPreset& color = accentPresets()[preset];
    const qreal edge = large ? 5 : 3;
    const qreal depth = isDown() ? edge - 1 : 0;
    const QRectF face(kRing, kRing + depth, width() - 2 * kRing, height() - 2 * kRing - edge);
    Surface surface{QColor(color.top), QColor(color.middle), 0.543269, QColor(color.bottom), QColor(color.edge),
                    QColor(255, 255, 255, underMouse() ? 80 : 40)};
    if (large)
        paintSurface(painter, face, surface, edge - depth);
    else {
        // The inner glow would cover the whole small face.
        surface.glow = Qt::transparent;
        paintSurface(painter, face, surface, edge - depth);
    }
    if (isChecked() && large) {
        // Check mark on a 7 x 5 pixel grid, with the hard shadow used by labels.
        const qreal cell = 4;
        const QPointF origin(qRound(face.center().x() - 3.5 * cell), qRound(face.center().y() - 2.5 * cell));
        for (const auto& pass : {qMakePair(3.0, QColor(0x32, 0x32, 0x3A)), qMakePair(0.0, QColor(Qt::white))})
            for (const QPoint& p : {QPoint(0, 2), QPoint(1, 3), QPoint(2, 4), QPoint(3, 3), QPoint(4, 2), QPoint(5, 1), QPoint(6, 0)})
                painter.fillRect(QRectF(origin.x() + p.x() * cell, origin.y() + (p.y() - 1) * cell + pass.first, cell, 2 * cell), pass.second);
    }
    if (isChecked() || (keyboardFocus && hasFocus())) {
        const int pen = large ? 3 : 2;
        painter.setPen(QPen(isChecked() ? QColor(Qt::white) : QColor(Color::Label), pen, Qt::SolidLine, Qt::SquareCap, Qt::MiterJoin));
        painter.setBrush(Qt::NoBrush);
        painter.drawRect(QRectF(rect()).adjusted(pen / 2.0, pen / 2.0, -pen / 2.0, -pen / 2.0));
    }
}

AccentPicker::AccentPicker(Layout layout, QWidget* parent) : QWidget(parent) {
    setAccessibleName(QStringLiteral("Accent color"));
    const bool large = layout == Layout::Grid;
    const int columns = large ? 4 : accentPresets().size();
    QGridLayout* grid = new QGridLayout(this);
    grid->setContentsMargins(0, 0, 0, 0);
    grid->setSpacing(large ? 10 : 2);
    QButtonGroup* group = new QButtonGroup(this);
    for (int i = 0; i < accentPresets().size(); ++i) {
        AccentSwatch* swatch = new AccentSwatch(i, large, this);
        group->addButton(swatch, i);
        grid->addWidget(swatch, i / columns, i % columns);
        swatches.append(swatch);
    }
    connect(group, &QButtonGroup::idClicked, this, [this](int id) { emit picked(accentPresets()[id].id); });
    connect(AccentController::instance(), &AccentController::changed, this, &AccentPicker::sync);
    sync();
}

void AccentPicker::sync() {
    for (int i = 0; i < swatches.size(); ++i)
        if (accentPresets()[i].id == accent().id)
            swatches[i]->setChecked(true);
}
