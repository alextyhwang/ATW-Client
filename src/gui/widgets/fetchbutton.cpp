#include "fetchbutton.h"

#include <QFocusEvent>
#include <QMouseEvent>
#include <QPainter>

#include "core/versions/versionstore.h"
#include "gui/widgets/versionpanel.h"

namespace {
// Squares of 2 px, so everything lies on whole pixels.
void paintSquares(QPainter& painter, const QPointF& at, const char* const* rows, int height, const QColor& color) {
    for (int y = 0; y < height; ++y)
        for (int x = 0; rows[y][x]; ++x)
            if (rows[y][x] == '#')
                painter.fillRect(QRectF(at.x() + 2 * x, at.y() + 2 * y, 2, 2), color);
}
}

FetchButton::FetchButton(QWidget* parent) : QAbstractButton(parent) {
    setAttribute(Qt::WA_Hover);
    setFocusPolicy(Qt::StrongFocus);
    setCursor(Qt::PointingHandCursor);
    hide();
}

void FetchButton::tell(const VersionStore& store, const QString& about) {
    const VersionStore::State state = store.state(about);
    const bool comes = state == VersionStore::State::Loading || state == VersionStore::State::Waiting;
    version = about;
    coming = comes;
    setVisible(state != VersionStore::State::Ready);
    setAccessibleName((comes ? QStringLiteral("Stop downloading Minecraft ") : QStringLiteral("Download Minecraft ")) + about);
    const QString size = VersionPanel::size(store.missingBytes(about));
    setToolTip(comes ? QStringLiteral("Stop") : size.isEmpty() ? QStringLiteral("Download") : QStringLiteral("Download ") + size);
    parentWidget()->update();
}

void FetchButton::act(VersionStore& store) const {
    coming ? store.cancel(version) : store.install(version);
}

void FetchButton::paint(QPainter& painter, const QRectF& part, const QColor& color, const QColor& lit) const {
    if (isHidden())
        return;
    const bool over = isEnabled() && (underMouse() || isDown());
    painter.fillRect(part, QColor(255, 255, 255, isDown() ? 14 : over ? 34 : 10));
    painter.fillRect(QRectF(part.left() - 2, part.top(), 2, part.height()), QColor(0, 0, 0, 70));
    static const char* const arrow[] = {"...##...", "...##...", ".######.", "..####..", "...##...", "#......#", "########"};
    static const char* const cross[] = {"#....#", "##..##", ".####.", "..##..", ".####.", "##..##", "#....#"};
    const QSizeF size(coming ? 12 : 16, 14);
    const QPointF at(qRound(part.center().x() - size.width() / 2), qRound(part.center().y() - size.height() / 2) + (isDown() ? 1 : 0));
    paintSquares(painter, at + QPointF(0, 2), coming ? cross : arrow, 7, QColor(0, 0, 0, 80));
    paintSquares(painter, at, coming ? cross : arrow, 7, over ? lit : color);
    if (keyboardFocus && hasFocus()) {
        painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 150), 2));
        painter.setBrush(Qt::NoBrush);
        painter.drawRect(part.adjusted(3, 3, -3, -3));
    }
}

bool FetchButton::event(QEvent* event) {
    const bool handled = QAbstractButton::event(event);
    switch (event->type()) {
    case QEvent::FocusIn: {
        const Qt::FocusReason why = static_cast<QFocusEvent*>(event)->reason();
        keyboardFocus = why == Qt::TabFocusReason || why == Qt::BacktabFocusReason;
        parentWidget()->update();
        break;
    }
    case QEvent::HoverEnter:
    case QEvent::HoverLeave:
    case QEvent::FocusOut:
    case QEvent::MouseButtonPress:
    case QEvent::MouseButtonRelease:
    case QEvent::KeyPress:
    case QEvent::KeyRelease:
    case QEvent::EnabledChange:
        parentWidget()->update();
        break;
    default:
        break;
    }
    return handled;
}

void FetchButton::mouseDoubleClickEvent(QMouseEvent* event) {
    event->accept();
}
