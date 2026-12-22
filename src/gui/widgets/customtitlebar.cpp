//
// Frameless title row. See customtitlebar.h.
//

#include "customtitlebar.h"

#include <QEvent>
#include <QHBoxLayout>
#include <QMouseEvent>
#include <QPainter>
#include <QPainterPath>
#include <QWindow>

#include "buildconfig.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"

using namespace AtwTheme;

namespace {
constexpr qreal kTile = 34;      // Figma tile 34.43-34.83 px, snapped for crisp edges
constexpr qreal kNotch = 2;      // stepped pixel corners
}

bool startWindowMove(QWidget* widget) {
    QWindow* handle = widget->window()->windowHandle();
    return handle && handle->startSystemMove();
}

// ---- Badge -----------------------------------------------------------------

TitleBadge::TitleBadge(QWidget* parent) : QWidget(parent) {
    setFixedSize(sizeHint());
    setAttribute(Qt::WA_TransparentForMouseEvents);   // dragging passes through
    setAccessibleName(QStringLiteral("ATW Client v") + BuildConfig::VERSION);
}

void TitleBadge::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    painter.setRenderHint(QPainter::SmoothPixmapTransform);
    // Scale in device pixels first; one large step would blur the lettering.
    const qreal dpr = devicePixelRatioF();
    QPixmap tile = appTile().scaled(qRound(kTile * dpr), qRound(kTile * dpr), Qt::KeepAspectRatio, Qt::SmoothTransformation);
    tile.setDevicePixelRatio(dpr);
    painter.drawPixmap(QPointF(0, 0), tile);
    painter.setFont(AtwTheme::font(16));
    painter.setPen(QColor(Color::Value));
    painter.drawText(QRectF(kTile + 10, 2, width() - kTile - 10, height()), Qt::AlignVCenter | Qt::AlignLeft,
                     QStringLiteral("ATW Client"));
}

// ---- Tiles -----------------------------------------------------------------

TitleButton::TitleButton(Kind kind, QWidget* parent) : QAbstractButton(parent), kind(kind) {
    const QString name = kind == Kind::Logs ? QStringLiteral("Logs") : QStringLiteral("Close");
    setObjectName(kind == Kind::Logs ? QStringLiteral("logsButton") : QStringLiteral("closeButton"));
    setCheckable(kind == Kind::Logs);
    setFixedSize(sizeHint());
    setAttribute(Qt::WA_Hover);
    setCursor(Qt::PointingHandCursor);
    setFocusPolicy(Qt::TabFocus);
    setText(name);
    setToolTip(name);
    setAccessibleName(name);
}

bool TitleButton::event(QEvent* event) {
    if (event->type() == QEvent::HoverEnter || event->type() == QEvent::HoverLeave) {
        hovered = event->type() == QEvent::HoverEnter;
        update();
    }
    return QAbstractButton::event(event);
}

void TitleButton::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    painter.setRenderHint(QPainter::Antialiasing, false);
    const qreal inset = (width() - kTile) / 2;
    const QRectF tile(inset, inset, kTile, kTile);
    QColor fill(Color::Body);
    QColor cross(Color::Frame);
    if (kind == Kind::Logs) {
        // Lines of text on the same tile; in the accent color while the logs are open.
        const bool lit = hovered || isDown();
        const QColor ink = isChecked() || lit ? QColor(Color::ActiveText) : hasFocus() ? QColor(Color::Value) : QColor(Color::Label);
        fill = isChecked() ? tint(lit ? Color::AccentLight : Color::Accent) : lit ? QColor(0x46464C) : fill;
        painter.fillPath(notchedRect(tile, kNotch), fill);
        const int widths[] = {15, 9, 15, 12};
        for (int i = 0; i < 4; ++i)
            painter.fillRect(QRectF(tile.left() + 9, tile.top() + 9 + i * 5, widths[i], 2), ink);
        return;
    }
    if (isDown()) {
        fill = QColor(0x8F, 0x37, 0x37);
        cross = QColor(0xF9, 0xE7, 0xE7);
    } else if (hovered) {
        fill = QColor(Color::Danger);
        cross = QColor(0xF9, 0xE7, 0xE7);
    } else if (hasFocus()) {
        cross = QColor(Color::Label);
    }
    painter.fillPath(notchedRect(tile, kNotch), fill);
    const qreal glyph = 21;   // 7 x 7 pixel grid at 3 px per cell
    const QRectF target(qRound(tile.center().x() - glyph / 2), qRound(tile.center().y() - glyph / 2), glyph, glyph);
    paintGlyph(painter, Glyph::CloseCross, target, cross);
}

// ---- Title row -------------------------------------------------------------

CustomTitleBar::CustomTitleBar(QWidget* parent) : QWidget(parent) {
    setObjectName(QStringLiteral("titleBar"));
    setFixedHeight(Metrics::TitleRowHeight);

    badge = new TitleBadge(this);
    logsButton = new TitleButton(TitleButton::Kind::Logs, this);
    logsButton->hide();
    closeButton = new TitleButton(TitleButton::Kind::Close, this);
    connect(closeButton, &QAbstractButton::clicked, this, [this]() {
        if (QWidget* w = window())
            w->close();
    });

    QHBoxLayout* layout = new QHBoxLayout(this);
    layout->setContentsMargins(0, 0, 0, 0);
    layout->setSpacing(0);
    layout->addWidget(badge, 0, Qt::AlignVCenter);
    layout->addStretch();
    layout->addWidget(logsButton, 0, Qt::AlignVCenter);
    layout->addSpacing(4);
    layout->addWidget(closeButton, 0, Qt::AlignVCenter);
}

void CustomTitleBar::setAccount(QWidget* plate) {
    account = plate;
    QHBoxLayout* row = static_cast<QHBoxLayout*>(layout());
    row->insertWidget(1, plate, 0, Qt::AlignVCenter);
    badge->hide();
}

void CustomTitleBar::showAccount(bool on) {
    account->setVisible(on);
    badge->setVisible(!on);
}

void CustomTitleBar::mousePressEvent(QMouseEvent* event) {
    if (event->button() != Qt::LeftButton)
        return QWidget::mousePressEvent(event);
    manualDrag = !startWindowMove(this);
    if (manualDrag)
        dragOffset = event->globalPosition().toPoint() - window()->frameGeometry().topLeft();
    event->accept();
}

void CustomTitleBar::mouseMoveEvent(QMouseEvent* event) {
    if (manualDrag && (event->buttons() & Qt::LeftButton)) {
        window()->move(event->globalPosition().toPoint() - dragOffset);
        event->accept();
        return;
    }
    QWidget::mouseMoveEvent(event);
}

void CustomTitleBar::mouseReleaseEvent(QMouseEvent* event) {
    manualDrag = false;
    QWidget::mouseReleaseEvent(event);
}
