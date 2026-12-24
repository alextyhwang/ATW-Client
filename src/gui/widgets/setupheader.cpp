#include "setupheader.h"

#include <QLabel>
#include <QPainter>
#include <QVBoxLayout>

#include "gui/style/accent.h"

namespace {
constexpr int kTile = 64;

// Has its place, and is painted by the header while the words change.
class Words : public QLabel {
public:
    bool quiet = false;

protected:
    void paintEvent(QPaintEvent* event) override {
        if (!quiet)
            QLabel::paintEvent(event);
    }
};
}

SetupHeader::SetupHeader(QWidget* parent) : QFrame(parent), change([this]() { update(words()); }) {
    setMinimumHeight(kHeight);
    title = new Words();
    title->setObjectName(QStringLiteral("setupTitle"));
    body = new Words();
    body->setObjectName(QStringLiteral("setupBody"));
    body->setWordWrap(true);
    QVBoxLayout* column = new QVBoxLayout(this);
    column->setContentsMargins(12 + kTile + 14, 10, 14, 10);
    column->setSpacing(4);
    column->addStretch();
    column->addWidget(title);
    column->addWidget(body);
    column->addStretch();
    connect(AtwTheme::AccentController::instance(), &AtwTheme::AccentController::changed, this, [this]() {
        tile = QPixmap();
        update();
    });
}

void SetupHeader::setText(const QString& heading, const QString& text) {
    if (heading == title->text() && text == body->text())
        return;
    const bool moves = isVisible() && !Motion::reduced();
    before = moves ? wordsNow() : QPixmap();
    title->setText(heading);
    body->setText(text);
    body->setVisible(!text.isEmpty());
    change.set(moves ? 0 : 1);
    if (!moves)
        return;
    layout()->activate();
    after = wordsNow();
    for (QLabel* label : {title, body})
        static_cast<Words*>(label)->quiet = true;
    change.to(1, Motion::kShort, Motion::Curve::Linear, [this]() {
        for (QLabel* label : {title, body})
            static_cast<Words*>(label)->quiet = false;
        before = after = QPixmap();
    });
}

QRect SetupHeader::words() const { return rect().adjusted(12 + kTile + 14, 0, 0, 0); }

// As they are on the screen, also halfway between two pages.
QPixmap SetupHeader::wordsNow() {
    const qreal dpr = devicePixelRatioF();
    const QRect place = words();
    QPixmap picture(place.size() * dpr);
    picture.setDevicePixelRatio(dpr);
    picture.fill(Qt::transparent);
    QPainter painter(&picture);
    painter.translate(-place.topLeft());
    if (change.moving())
        paintWords(painter);
    else
        for (QLabel* label : {title, body})
            if (!label->isHidden())
                label->render(&painter, label->pos(), QRegion(), QWidget::RenderFlags());
    return picture;
}

void SetupHeader::paintWords(QPainter& painter) {
    const qreal now = change.now();
    if (now < 0.4) {
        painter.setOpacity(1 - now / 0.4);
        painter.drawPixmap(words().topLeft(), before);
    } else {
        painter.setOpacity(Motion::easeOut((now - 0.4) / 0.6));
        painter.drawPixmap(words().topLeft(), after);
    }
    painter.setOpacity(1);
}

void SetupHeader::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    painter.fillRect(rect(), QColor(0x1B, 0x1B, 0x1E, 205));      // dark enough to read on every picture
    const qreal dpr = devicePixelRatioF();
    if (tile.isNull() || !qFuzzyCompare(tile.devicePixelRatio(), dpr)) {
        tile = AtwTheme::appTile().scaled(QSize(kTile, kTile) * dpr, Qt::KeepAspectRatio, Qt::SmoothTransformation);
        tile.setDevicePixelRatio(dpr);
    }
    painter.drawPixmap(12, 10, tile);
    if (change.moving())
        paintWords(painter);
}
