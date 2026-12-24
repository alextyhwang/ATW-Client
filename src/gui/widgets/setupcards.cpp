#include "setupcards.h"

#include <QFocusEvent>
#include <QHBoxLayout>
#include <QLabel>
#include <QMouseEvent>
#include <QPainter>
#include <QVBoxLayout>

#include "core/look/scenes.h"
#include "core/versions/versiongroups.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/pixeltoggle.h"
#include "gui/widgets/versionpanel.h"
#include "gui/widgets/windowframe.h"
#include "launch/launchshow.h"

using namespace AtwTheme;

namespace {
constexpr int kBarHeight = 28, kBarBelow = 12;

void shadowed(QPainter& painter, const QPointF& at, const QString& words, const QColor& color) {
    painter.setPen(QColor(0, 0, 0, 90));
    painter.drawText(at + QPointF(0, 2), words);
    painter.setPen(color);
    painter.drawText(at, words);
}

void cells(QPainter& painter, const char* const* rows, int count, const QPointF& at, qreal cell, const QHash<char, QColor>& colors) {
    for (int y = 0; y < count; ++y)
        for (int x = 0; rows[y][x]; ++x)
            if (rows[y][x] != '.')
                painter.fillRect(QRectF(at.x() + x * cell, at.y() + y * cell, cell, cell), colors.value(rows[y][x]));
}

const char* const kMoon[] = {"...oooo.....", "..ooo.......", ".ooo........", ".oo.........", "ooo.........", "ooo.........",
                             "ooo.........", "ooo........o", ".ooo......oo", ".oooo...ooo.", "..oooooooo..", "....oooo...."};
const char* const kLion[] = {"..mmmmmmmm..", ".mmmmmmmmmm.", "mmmffffffmmm", "mmffffffffmm", "mmfeffffefmm", "mmffffffffmm",
                             "mmfffnnfffmm", "mmmffnnffmmm", "mmmfffffffmm", ".mmmffffmmm.", "..mmmmmmmm..", "...mmmmmm..."};
const char* const kChest[] = {"............", ".wwwwwwwwww.", "wbbbbbbbbbbw", "wbbbbbbbbbbw", "wbbbbiibbbbw", "wwwwwiiwwwww",
                              "wbbbbiibbbbw", "wbbbbbbbbbbw", "wbbbbbbbbbbw", "wbbbbbbbbbbw", ".wwwwwwwwww.", "............"};
}

// ---- Steps ----

StepBlocks::StepBlocks(QWidget* parent) : QWidget(parent) {
    setFixedHeight(6);
}

void StepBlocks::setStep(int now, int all) {
    step = now;
    steps = all;
    setFixedWidth(steps * 26 + (steps - 1) * 5);
    setAccessibleName(QStringLiteral("Step %1 of %2").arg(step + 1).arg(steps));
    update();
}

void StepBlocks::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    for (int i = 0; i < steps; ++i)
        painter.fillRect(QRect(i * 31, 0, 26, 6), i <= step ? QColor(accent().middle) : QColor(0x46, 0x46, 0x4B));
}

// ---- What was found ----

ProgramLogo::ProgramLogo(FoundGames::Kind kind, const QString& name, const QImage& logo, QWidget* parent) : QWidget(parent), kind(kind), name(name), logo(logo) {
    setAccessibleName(name);
    setFixedSize(116, 112);
}

void ProgramLogo::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    constexpr int size = 72;
    const QRectF place((width() - size) / 2, 0, size, size);
    if (!logo.isNull()) {
        const qreal dpr = devicePixelRatioF();
        QImage scaled = logo.scaled(QSize(size, size) * dpr, Qt::KeepAspectRatio, Qt::SmoothTransformation);
        scaled.setDevicePixelRatio(dpr);
        painter.drawImage(QPointF(place.center().x() - scaled.width() / dpr / 2, place.center().y() - scaled.height() / dpr / 2), scaled);
    } else if (kind == FoundGames::Kind::Minecraft) {
        painter.drawPixmap(place, QPixmap(QStringLiteral(":/res/version-icons/1.8.png")), QRectF(0, 0, 24, 24));
    } else if (kind == FoundGames::Kind::Lunar) {
        cells(painter, kMoon, 12, place.topLeft(), 6, {{'o', QColor(0xE7, 0xED, 0xF9)}});
    } else if (kind == FoundGames::Kind::Badlion) {
        cells(painter, kLion, 12, place.topLeft(), 6, {{'m', QColor(0x9C, 0x5A, 0x22)}, {'f', QColor(0xE2, 0xA9, 0x55)}, {'e', QColor(0x26, 0x1A, 0x10)}, {'n', QColor(0x5A, 0x33, 0x18)}});
    } else {
        cells(painter, kChest, 12, place.topLeft(), 6, {{'w', QColor(0x5E, 0x42, 0x22)}, {'b', QColor(0xA8, 0x77, 0x36)}, {'i', QColor(0xC9, 0xCB, 0xD1)}});
    }
    painter.setFont(AtwTheme::font(18));
    const QFontMetricsF metrics(painter.font());
    const QString words = metrics.elidedText(name, Qt::ElideRight, width());
    shadowed(painter, {qreal(qRound((width() - metrics.horizontalAdvance(words)) / 2)), 100}, words, QColor(Color::ActiveText));
}

ImportRow::ImportRow(const QString& title, bool on, QWidget* parent) : QWidget(parent) {
    setCursor(Qt::PointingHandCursor);
    setFixedHeight(54);
    QLabel* name = new QLabel(title);
    name->setObjectName(QStringLiteral("modName"));
    detail = new QLabel();
    detail->setObjectName(QStringLiteral("fieldValue"));
    toggle = new PixelToggle();
    toggle->setChecked(on);
    toggle->setAccessibleName(title);
    QVBoxLayout* words = new QVBoxLayout();
    words->setSpacing(1);
    words->addStretch();
    words->addWidget(name);
    words->addWidget(detail);
    words->addStretch();
    QHBoxLayout* row = new QHBoxLayout(this);
    row->setContentsMargins(14, 0, 14, 0);
    row->addLayout(words, 1);
    row->addWidget(toggle);
    connect(toggle, &QAbstractButton::toggled, this, &ImportRow::switched);
}

void ImportRow::setDetail(const QString& text) {
    detail->setText(text);
    toggle->setAccessibleDescription(text);
}

bool ImportRow::isOn() const {
    return toggle->isChecked();
}

void ImportRow::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    painter.fillRect(rect(), QColor(0x2E, 0x2E, 0x30));
}

void ImportRow::mouseReleaseEvent(QMouseEvent* event) {
    if (event->button() == Qt::LeftButton && rect().contains(event->position().toPoint()))
        toggle->click();
}

// ---- Cards ----

ChoiceCard::ChoiceCard(int faceHeight, QWidget* parent) : QAbstractButton(parent), faceHeight(faceHeight) {
    setAttribute(Qt::WA_Hover);
    setCheckable(true);
    setFocusPolicy(Qt::StrongFocus);
    setCursor(Qt::PointingHandCursor);
    setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Fixed);
    setFixedHeight(faceHeight + kEdge + 2 * kRoomAbove);
}

QRectF ChoiceCard::paintFace(QPainter& painter, bool lit) {
    const qreal depth = isDown() ? 2 : 0;
    const QRectF face(kRoom, kRoomAbove + depth, width() - 2 * kRoom, faceHeight);
    hover.grow(painter, face, kRoom);
    paintSurface(painter, face, lit ? selectedTabSurface() : tabSurface(), kEdge - depth);
    return face;
}

void ChoiceCard::paintFocus(QPainter& painter, const QRectF& face) {
    if (!keyboardFocus || !hasFocus())
        return;
    painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 170), 2));
    painter.setBrush(Qt::NoBrush);
    painter.drawRect(face.adjusted(4, 4, -4, -4));
}

void ChoiceCard::paintCheck(QPainter& painter, const QRectF& face, bool on) {
    const QRectF box(face.right() - 36, face.center().y() - 12, 24, 24);
    painter.fillRect(box, on ? QColor(accent().middle) : QColor(0, 0, 0, 110));
    painter.setPen(QPen(on ? QColor(255, 255, 255, 150) : QColor(255, 255, 255, 70), 2));
    painter.setBrush(Qt::NoBrush);
    painter.drawRect(box.adjusted(1, 1, -1, -1));
    if (on)
        for (const QPoint& p : {QPoint(0, 2), QPoint(1, 3), QPoint(2, 4), QPoint(3, 3), QPoint(4, 2), QPoint(5, 1), QPoint(6, 0)})
            painter.fillRect(QRectF(box.left() + 5 + 2 * p.x(), box.top() + 5 + 2 * p.y(), 2, 4), Qt::white);
}

void ChoiceCard::focusInEvent(QFocusEvent* event) {
    keyboardFocus = event->reason() == Qt::TabFocusReason || event->reason() == Qt::BacktabFocusReason;
    QAbstractButton::focusInEvent(event);
}

void ChoiceCard::focusOutEvent(QFocusEvent* event) {
    keyboardFocus = false;
    QAbstractButton::focusOutEvent(event);
}

void ChoiceCard::keyPressEvent(QKeyEvent* event) {
    // Enter goes on to the next page, as everywhere in setup.
    if (event->key() == Qt::Key_Return || event->key() == Qt::Key_Enter)
        return event->ignore();
    QAbstractButton::keyPressEvent(event);
}

VersionCard::VersionCard(const QString& group, QWidget* parent) : ChoiceCard(56, parent) {
    icon = QPixmap(QStringLiteral(":/res/version-icons/%1.png").arg(group)).scaled(48, 48);
}

void VersionCard::setVersion(const QString& version, const QString& text) {
    words = text;
    setAccessibleName(QStringLiteral("Minecraft %1, %2").arg(version, text));
    if (version != id) {
        id = version;
        VersionPanel::readScene(Scenes::file(version, Scenes::Kind::Home), this, [this, version](const QImage& image) {
            if (version == id)
                scene = image;
            update();
        });
    }
    update();
}

void VersionCard::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    const bool on = isChecked();
    const QRectF face = paintFace(painter, on);
    if (!scene.isNull()) {
        painter.setRenderHint(QPainter::SmoothPixmapTransform);
        WindowFrame::paintScene(painter, scene, face, 0, 0);
        const QColor side = on ? tint(0x1B3468) : QColor(14, 15, 20);
        QLinearGradient dark(face.topLeft(), face.topRight());
        dark.setColorAt(0, QColor(side.red(), side.green(), side.blue(), on ? 195 : 215));
        dark.setColorAt(1, QColor(side.red(), side.green(), side.blue(), on ? 45 : 140));
        painter.fillRect(face, dark);
        painter.fillRect(QRectF(face.left(), face.top(), face.width(), 1), QColor(255, 255, 255, 50));
    }
    if (on) {
        painter.setPen(QPen(tint(0x76A5FF), 2));
        painter.setBrush(Qt::NoBrush);
        painter.drawRect(face.adjusted(1, 1, -1, -1));
    }
    painter.setOpacity(on ? 1 : 0.8);
    painter.drawPixmap(face.topLeft() + QPointF(9, 4), icon);
    painter.setOpacity(1);
    painter.setFont(AtwTheme::font(24));
    shadowed(painter, {face.left() + 68, face.top() + 27}, id, on ? QColor(Color::ActiveText) : QColor(0xC4, 0xC6, 0xCE));
    painter.setFont(AtwTheme::font(16));
    const QFontMetricsF metrics(painter.font());
    shadowed(painter, {face.left() + 68, face.top() + 46}, metrics.elidedText(words, Qt::ElideRight, face.width() - 68 - 44), QColor(0xC4, 0xC6, 0xCE));
    paintCheck(painter, face, on);
    paintFocus(painter, face);
}

PackCard::PackCard(const QString& title, const QString& words, QWidget* parent) : ChoiceCard(58, parent), title(title), words(words) {
    setAccessibleName(title);
}

void PackCard::setPicture(const QPixmap& now) {
    picture = now;
    update();
}

void PackCard::setWords(const QString& now) {
    words = now;
    update();
}

void PackCard::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    const bool on = isChecked();
    const QRectF face = paintFace(painter, on), frame(face.left() + 6, face.top() + 5, 48, 48);
    painter.fillRect(frame, QColor(0x18, 0x18, 0x1A));
    if (!picture.isNull()) {
        // Large pictures are drawn smooth, pixel art stays sharp.
        painter.setRenderHint(QPainter::SmoothPixmapTransform, picture.width() > 64);
        painter.drawPixmap(frame, picture, QRectF(picture.rect()));
    }
    const qreal left = face.left() + 66, room = face.width() - 66 - 48;
    painter.setFont(AtwTheme::font(18));
    shadowed(painter, {left, face.top() + 26}, QFontMetricsF(painter.font()).elidedText(title, Qt::ElideRight, room), QColor(on ? Color::ActiveText : 0xD2D3D8));
    painter.setFont(AtwTheme::font(16));
    shadowed(painter, {left, face.top() + 46}, QFontMetricsF(painter.font()).elidedText(words, Qt::ElideRight, room), on ? mix(QColor(Color::ActiveText), tint(0x284780), 0.15) : QColor(0x96, 0x96, 0x9C));
    paintCheck(painter, face, on);
    paintFocus(painter, face);
}

// ---- A download ----

DownloadBar::DownloadBar(QWidget* parent) : QWidget(parent) {
    setFixedHeight(0);
    fold.setDuration(220);
    fold.setEasingCurve(QEasingCurve::OutCubic);
    connect(&fold, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) { setFixedHeight(value.toInt()); });
    // The store tells its progress in steps; the picture moves on smoothly.
    glide.setDuration(350);
    connect(&glide, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) {
        shown = value.toReal();
        update();
    });
}

void DownloadBar::open(bool wanted) {
    if (wanted == wide)
        return;
    wide = wanted;
    const int height = wide ? kBarHeight + kBarBelow : 0;
    fold.stop();
    if (!window()->isVisible() || LaunchShow::reducedMotion())
        return setFixedHeight(height);
    fold.setStartValue(this->height());
    fold.setEndValue(height);
    fold.start();
}

void DownloadBar::rest() {
    open(false);
}

void DownloadBar::tell(const QString& now, qreal done, const QString& text, const QString& next) {
    words = text;
    after = next;
    setAccessibleName(QStringLiteral("Minecraft %1, %2").arg(now, text));
    if (now != version) {
        version = now;
        glide.stop();
        shown = done;
        VersionPanel::readScene(Scenes::file(now, Scenes::Kind::Home), this, [this, now](const QImage& image) {
            if (now == version)
                scene = image;
            update();
        });
    } else if (LaunchShow::reducedMotion()) {
        shown = done;
    } else if (!qFuzzyCompare(1 + glide.endValue().toReal(), 1 + done)) {
        glide.stop();
        glide.setStartValue(shown);
        glide.setEndValue(done);
        glide.start();
    }
    open(true);
    update();
}

void DownloadBar::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    const QRectF face(0, 0, width(), kBarHeight);
    painter.fillRect(face, QColor(0x2E, 0x2E, 0x30));
    const qreal wide = qRound(face.width() * qBound<qreal>(0, shown, 1));
    if (!scene.isNull()) {
        painter.save();
        painter.setClipRect(QRectF(0, 0, wide, face.height()));
        painter.setRenderHint(QPainter::SmoothPixmapTransform);
        WindowFrame::paintScene(painter, scene, face, 0, 0);
        painter.fillRect(face, QColor(14, 15, 20, 120));
        painter.restore();
    }
    if (wide < face.width())
        painter.fillRect(QRectF(qMax<qreal>(0, wide - 2), 0, 2, face.height()), tint(0x9DBEFF));
    painter.setFont(AtwTheme::font(16));
    const QFontMetricsF metrics(painter.font());
    const QString name = QStringLiteral("Minecraft ") + version;
    shadowed(painter, {12, 19}, name, QColor(Color::ActiveText));
    if (!after.isEmpty())
        shadowed(painter, {12 + metrics.horizontalAdvance(name) + 10, 19}, after, QColor(0xA8, 0xAA, 0xB4));
    shadowed(painter, {face.width() - 12 - metrics.horizontalAdvance(words), 19}, words, QColor(Color::ActiveText));
}
