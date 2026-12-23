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
#include "gui/widgets/hover.h"

using namespace AtwTheme;

namespace {
constexpr qreal kTile = 34;      // Figma tile 34.43-34.83 px, snapped for crisp edges
constexpr qreal kEdge = 3;       // under the raised buttons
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

TitleButton::TitleButton(Kind kind, QWidget* parent) : QAbstractButton(parent), kind(kind), hover(new Hover(this)) {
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

void TitleButton::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    painter.setRenderHint(QPainter::Antialiasing, false);
    // Raised like the account button beside them, and both with a sign on the same grid of 5 x 5 squares.
    const bool close = kind == Kind::Close;
    const qreal warm = isDown() ? 1 : hover->value();
    const qreal inset = (width() - kTile) / 2, sink = isDown() ? 2 : 0;
    const QRectF tile(inset, inset + sink, kTile, kTile - kEdge);
    Surface surface = isChecked() ? launchSurface() : plainSurface(close ? 0 : 0.14 * warm);
    if (close && warm > 0) {
        const Surface red = closeSurface();
        surface = {mix(surface.top, red.top, warm), mix(surface.middle, red.middle, warm), red.middleAt, mix(surface.bottom, red.bottom, warm),
                   mix(surface.edge, red.edge, warm), surface.glow};
    }
    paintSurface(painter, tile, surface, kEdge - sink);
    hover->paintSheen(painter, tile, 60);
    const QColor ink = isChecked() || hasFocus() ? QColor(Color::ActiveText) : mix(QColor(0xD2D5DC), QColor(Color::ActiveText), warm);
    static const char* const cross[] = {"#...#", ".#.#.", "..#..", ".#.#.", "#...#"};
    static const char* const lines[] = {"#####", ".....", "###..", ".....", "#####"};
    constexpr int cell = 3;
    const QPointF corner(qRound(tile.center().x() - 2.5 * cell), qRound(tile.center().y() - 2.5 * cell));
    for (int pass = 0; pass < 2; ++pass)        // its shadow, then the sign
        for (int row = 0; row < 5; ++row)
            for (int column = 0; column < 5; ++column)
                if ((close ? cross : lines)[row][column] == '#')
                    painter.fillRect(QRectF(corner.x() + column * cell, corner.y() + row * cell + (pass ? 0 : 2), cell, cell), pass ? ink : QColor(0x17, 0x17, 0x1F, 0xBA));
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
