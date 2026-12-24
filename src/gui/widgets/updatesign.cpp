#include "updatesign.h"

#include <QFontMetricsF>
#include <QPainter>

#include <cmath>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/hover.h"

using namespace AtwTheme;

namespace {
constexpr int kTall = 34, kEdge = 3, kRoom = 8;
// Three breaths of light, and it is over.
constexpr qreal kBreath = 1.6, kBreaths = 3;
const char* const kArrow[] = {"...#...", "..###..", ".#####.", "#######", "..###..", "..###..", "..###.."};
const QString kWord = QStringLiteral("Update");

qreal wide() { return 40 + QFontMetricsF(AtwTheme::font(16)).horizontalAdvance(kWord) + 14; }
}

UpdateSign::UpdateSign(QWidget* parent) : QAbstractButton(parent), hover(new Hover(this)), light([this]() { update(); }) {
    setObjectName(QStringLiteral("updateSign"));
    setAttribute(Qt::WA_Hover);
    setCursor(Qt::PointingHandCursor);
    setFocusPolicy(Qt::TabFocus);
    setText(kWord);
    setFixedSize(sizeHint());
    connect(AccentController::instance(), &AccentController::changed, this, [this]() {
        halo = {};
        update();
    });
    hide();
}

QSize UpdateSign::sizeHint() const { return QSize(qCeil(wide()) + 2 * kRoom, kTall + 2 * kRoom); }

QRect UpdateSign::face() const { return QRect(kRoom, kRoom, width() - 2 * kRoom, kTall); }

void UpdateSign::offer(const QString& number) {
    version = number;
    setToolTip(QStringLiteral("ATW Client ") + number);
    setAccessibleName(QStringLiteral("Update to ") + number);
    if (isVisible())
        return;
    show();
    light.set(0);
    light.to(kBreath * kBreaths, int(kBreath * kBreaths * 1000), Motion::Curve::Linear);
}

void UpdateSign::take() {
    light.set(0);
    hide();
}

void UpdateSign::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    const QRectF whole = face();
    const qreal t = light.now(), breath = light.moving() ? std::pow(std::sin(3.14159265 * t / kBreath), 2) : 0;
    const qreal around = 0.34 + 0.56 * breath;
    if (halo.isNull() || halo.devicePixelRatio() != devicePixelRatioF()) {
        const qreal dpr = devicePixelRatioF();
        QImage image(size() * dpr, QImage::Format_ARGB32_Premultiplied);
        image.setDevicePixelRatio(dpr);
        image.fill(Qt::transparent);
        {
            QPainter soft(&image);
            soft.fillRect(whole.adjusted(-1, -1, 1, 1), QColor(accent().top));
        }
        halo = QPixmap::fromImage(blurred(image, qMax(1, qRound(3 * dpr))));
        halo.setDevicePixelRatio(dpr);
    }
    painter.setOpacity(around);
    painter.drawPixmap(0, 0, halo);
    painter.setOpacity(1);

    const qreal sink = isDown() ? 2 : 0;
    hover->grow(painter, whole, kRoom - 2);
    const QRectF top(whole.left(), whole.top() + sink, whole.width(), kTall - kEdge);
    paintSurface(painter, top, launchSurface(), kEdge - sink);
    if (breath > 0)
        painter.fillRect(top, QColor(255, 255, 255, int(46 * breath)));
    const QColor ink(Color::ActiveText), shadow(0x17, 0x17, 0x1F, 0xA0);
    const QPointF corner(top.left() + 13, qRound(top.center().y() - 7));
    // The arrow hops with the light.
    const qreal hop = -2 * qRound(breath);
    for (int pass = 0; pass < 2; ++pass)
        for (int row = 0; row < 7; ++row)
            for (int column = 0; column < 7; ++column)
                if (kArrow[row][column] == '#')
                    painter.fillRect(QRectF(corner.x() + 2 * column, corner.y() + hop + 2 * row + (pass ? 0 : 2), 2, 2), pass ? ink : shadow);
    painter.setFont(AtwTheme::font(16));
    const QRectF words(top.left() + 36, top.top(), top.width() - 36, top.height());
    painter.setPen(shadow);
    painter.drawText(words.translated(0, 3), Qt::AlignVCenter | Qt::AlignLeft, kWord);
    painter.setPen(ink);
    painter.drawText(words.translated(0, 1), Qt::AlignVCenter | Qt::AlignLeft, kWord);
    if (hasFocus()) {
        painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 170), 2));
        painter.setBrush(Qt::NoBrush);
        painter.drawRect(top.adjusted(3, 3, -3, -3));
    }
}
