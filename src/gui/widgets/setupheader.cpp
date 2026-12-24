#include "setupheader.h"

#include <QLabel>
#include <QPainter>
#include <QVBoxLayout>

#include "gui/style/accent.h"

namespace {
constexpr int kTile = 64;
}

SetupHeader::SetupHeader(QWidget* parent) : QFrame(parent) {
    setMinimumHeight(kHeight);
    title = new QLabel();
    title->setObjectName(QStringLiteral("setupTitle"));
    body = new QLabel();
    body->setObjectName(QStringLiteral("setupBody"));
    body->setWordWrap(true);
    QVBoxLayout* words = new QVBoxLayout(this);
    words->setContentsMargins(12 + kTile + 14, 10, 14, 10);
    words->setSpacing(4);
    words->addStretch();
    words->addWidget(title);
    words->addWidget(body);
    words->addStretch();
    connect(AtwTheme::AccentController::instance(), &AtwTheme::AccentController::changed, this, QOverload<>::of(&QWidget::update));
}

void SetupHeader::setText(const QString& heading, const QString& text) {
    title->setText(heading);
    body->setText(text);
    body->setVisible(!text.isEmpty());
}

void SetupHeader::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    painter.fillRect(rect(), QColor(0x1B, 0x1B, 0x1E, 205));      // dark enough to read on every picture
    const qreal dpr = devicePixelRatioF();
    QPixmap tile = AtwTheme::appTile().scaled(QSize(kTile, kTile) * dpr, Qt::KeepAspectRatio, Qt::SmoothTransformation);
    tile.setDevicePixelRatio(dpr);
    painter.drawPixmap(12, 10, tile);
}
