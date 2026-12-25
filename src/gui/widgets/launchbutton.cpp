//
// LAUNCH hero button. See launchbutton.h.
//

#include "launchbutton.h"

#include <QEvent>
#include <QFocusEvent>
#include <QPainter>
#include <QtMath>
#include <QVariantAnimation>

#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/fetchbutton.h"
#include "gui/widgets/hover.h"
#include "core/versions/versiongroups.h"

using namespace AtwTheme;

namespace {
constexpr qreal kFaceWidth = Metrics::LaunchWidth;
constexpr qreal kFaceHeight = Metrics::LaunchFaceHeight;
constexpr qreal kWordHeight = Metrics::LaunchWordHeight;
constexpr qreal kStripHeight = Metrics::LaunchStripHeight;
constexpr qreal kEdge = Metrics::LaunchEdge;
constexpr qreal kPressDepth = 4;
constexpr qreal kFetchWidth = 38, kArrowRoom = 34;      // of the strip's right end: the download, then the arrow that opens the versions

AtwTheme::Surface quieten(AtwTheme::Surface s, qreal pulse) {
    const QColor slate = tint(0x3A4760);
    s.top = mix(s.top, slate, 0.45);
    s.middle = mix(s.middle, slate, 0.45);
    s.bottom = mix(s.bottom, slate, 0.35);
    s.glow.setAlphaF(0.12 + 0.26 * pulse);
    return s;
}
}

// Repaints through its parent, which paints it.
VersionStrip::VersionStrip(LaunchButton* parent) : QAbstractButton(parent) {
    setObjectName(QStringLiteral("versionStrip"));
    setAttribute(Qt::WA_Hover);
    setFocusPolicy(Qt::StrongFocus);
    setCursor(Qt::PointingHandCursor);
    setToolTip(QStringLiteral("Choose the Minecraft version"));
}

bool VersionStrip::event(QEvent* event) {
    const bool handled = QAbstractButton::event(event);
    if (event->type() == QEvent::FocusIn) {
        const Qt::FocusReason why = static_cast<QFocusEvent*>(event)->reason();
        keyboardFocus = why == Qt::TabFocusReason || why == Qt::BacktabFocusReason;
    }
    switch (event->type()) {
    case QEvent::HoverEnter:
    case QEvent::HoverLeave:
    case QEvent::FocusIn:
    case QEvent::FocusOut:
    case QEvent::MouseButtonPress:
    case QEvent::MouseButtonRelease:
    case QEvent::EnabledChange:
        parentWidget()->update();
        break;
    default:
        break;
    }
    return handled;
}

LaunchButton::LaunchButton(QWidget* parent) : QAbstractButton(parent), hover(new Hover(this)) {
    setObjectName(QStringLiteral("launchButton"));
    setAttribute(Qt::WA_Hover);
    setFocusPolicy(Qt::StrongFocus);
    setCursor(Qt::PointingHandCursor);
    setSizePolicy(QSizePolicy::Fixed, QSizePolicy::Fixed);
    setText(QStringLiteral("Launch"));

    busyAnimation = new QVariantAnimation(this);
    busyAnimation->setStartValue(0.0);
    busyAnimation->setKeyValueAt(0.5, 1.0);
    busyAnimation->setEndValue(0.0);
    busyAnimation->setDuration(1600);
    busyAnimation->setEasingCurve(QEasingCurve::InOutSine);
    busyAnimation->setLoopCount(-1);
    connect(busyAnimation, &QVariantAnimation::valueChanged, this, [this](const QVariant& value) {
        pulse = value.toReal();
        update();
    });

    strip = new VersionStrip(this);
    connect(strip, &QAbstractButton::clicked, this, &LaunchButton::versionClicked);
    fetch = new FetchButton(this);
}

void LaunchButton::setVersion(const QString& name, const QString& words) {
    if (version != name)
        picture = QPixmap(QStringLiteral(":/res/version-icons/%1.png").arg(GameVersions::groupOf(name)));
    version = name;
    remark = words;
    strip->setAccessibleName(QStringLiteral("Minecraft version, ") + name);
    update();
}

void LaunchButton::setProgress(qreal done, const QString& words) {
    progress = done;
    progressWords = words;
    update();
}

void LaunchButton::setPanelOpen(bool open) {
    panelOpen = open;
    update();
}

QRect LaunchButton::stripRect() const {
    const QRectF now = buttonRect();
    const qreal size = now.width() / kFaceWidth;
    return QRectF(now.left(), now.top() + kWordHeight * size, now.width(), kStripHeight * size).toRect();
}

QRectF LaunchButton::restRect() const {
    return QRectF(qRound((width() - kFaceWidth) / 2), Metrics::LaunchRoomAbove, kFaceWidth, kFaceHeight + kEdge);
}

QRect LaunchButton::buttonRect() const {
    return (currentMode == Mode::Busy ? restRect() : hover->grown(restRect(), Metrics::LaunchRoom)).toRect();
}

void LaunchButton::resizeEvent(QResizeEvent* event) {
    QAbstractButton::resizeEvent(event);
    strip->setGeometry(QRect(int(restRect().left()), int(restRect().top() + kWordHeight), int(kFaceWidth), int(kStripHeight)));
    // As high as the lower edge too, so that it is easy to hit.
    fetch->setGeometry(strip->geometry().right() + 1 - int(kArrowRoom + kFetchWidth), strip->y(), int(kFetchWidth), int(kStripHeight + kEdge));
}

QSize LaunchButton::sizeHint() const {
    return QSize(int(kFaceWidth) + 2 * Metrics::LaunchRoom, int(kFaceHeight + kEdge) + 2 * Metrics::LaunchRoomAbove);
}

QSize LaunchButton::minimumSizeHint() const {
    return sizeHint();
}

void LaunchButton::setMode(Mode mode) {
    if (mode == currentMode)
        return;
    currentMode = mode;
    switch (mode) {
    case Mode::Launch:
        setText(QStringLiteral("Launch"));
        setToolTip({});
        setCursor(Qt::PointingHandCursor);
        busyAnimation->stop();
        break;
    case Mode::Close:
        setText(QStringLiteral("Close"));
        setToolTip(QStringLiteral("End the running game"));
        setCursor(Qt::PointingHandCursor);
        busyAnimation->stop();
        break;
    case Mode::Busy:
        setText(QStringLiteral("Running"));
        setToolTip(QStringLiteral("Close the game to launch again"));
        setCursor(Qt::ArrowCursor);
        busyAnimation->start();
        break;
    }
    // The version belongs to the running game now.
    strip->setEnabled(mode == Mode::Launch);
    fetch->setEnabled(mode == Mode::Launch);
    update();
}

void LaunchButton::focusInEvent(QFocusEvent* event) {
    keyboardFocus = event->reason() == Qt::TabFocusReason || event->reason() == Qt::BacktabFocusReason
        || event->reason() == Qt::ShortcutFocusReason;
    QAbstractButton::focusInEvent(event);
}

void LaunchButton::focusOutEvent(QFocusEvent* event) {
    keyboardFocus = false;
    QAbstractButton::focusOutEvent(event);
}

QImage LaunchButton::softShadow(qreal dpr) {
    // Figma's second text shadow: 0 8px 8px rgba(0,0,0,0.15).
    const int mode = currentMode == Mode::Close ? 1 : 0;
    if (!cachedShadow.isNull() && cachedShadowMode == mode && qFuzzyCompare(cachedShadowDpr, dpr))
        return cachedShadow;
    const int pad = 12;
    QImage mask(qCeil((kFaceWidth + 2 * pad) * dpr), qCeil((kWordHeight + 2 * pad) * dpr),
                QImage::Format_ARGB32_Premultiplied);
    mask.fill(Qt::transparent);
    mask.setDevicePixelRatio(dpr);
    {
        QPainter painter(&mask);
        paintGlyph(painter, mode ? Glyph::Close : Glyph::Launch, QRectF(pad, pad, kFaceWidth, kWordHeight),
                   QColor(0, 0, 0, int(255 * 0.15)));
    }
    cachedShadow = blurred(mask, qMax(1, qRound(3 * dpr)));
    cachedShadowMode = mode;
    cachedShadowDpr = dpr;
    return cachedShadow;
}

void LaunchButton::paintEvent(QPaintEvent*) {
    QPainter painter(this);
    const bool running = currentMode == Mode::Close;
    const bool busy = currentMode == Mode::Busy;
    const bool pressed = isDown() && !busy;
    const qreal depth = pressed ? kPressDepth : (busy ? 2 : 0);

    const qreal left = restRect().left(), top = restRect().top() + depth;
    const QRectF face(left, top, kFaceWidth, kFaceHeight), word(left, top, kFaceWidth, kWordHeight);
    if (!busy)
        hover->grow(painter, restRect(), Metrics::LaunchRoom);

    Surface surface = running ? closeSurface() : launchSurface();
    if (busy)
        surface = quieten(surface, pulse);
    else if (pressed)
        surface.glow.setAlphaF(0.22);              // pressed in: dimmer inner glow
    paintSurface(painter, face, surface, kEdge - depth);

    const Glyph glyph = running ? Glyph::Close : Glyph::Launch;
    const QColor textColor = running ? QColor(0xF9, 0xE7, 0xE7) : QColor(0xE7, 0xED, 0xF9);
    const QColor hardShadow = running ? QColor(0x3A, 0x32, 0x32) : QColor(0x32, 0x32, 0x3A);

    painter.save();
    painter.setClipRect(face);
    if (!busy) {
        const qreal dpr = devicePixelRatioF();
        painter.drawImage(QPointF(word.left() - 12, word.top() - 12 + 8), softShadow(dpr));
    }
    paintGlyph(painter, glyph, word.translated(0, 6), busy ? mix(hardShadow, tint(0x2E3648), 0.5) : hardShadow);
    paintGlyph(painter, glyph, word, busy ? mix(textColor, tint(0x9DAECF), 0.55) : textColor);
    painter.restore();
    paintStrip(painter, QRectF(left, top + kWordHeight, kFaceWidth, kStripHeight));

    if (!isEnabled() && !busy)
        painter.fillRect(QRectF(face.left(), face.top(), kFaceWidth, kFaceHeight + kEdge - depth),
                         QColor(0x25, 0x25, 0x26, 140));

    if (keyboardFocus && hasFocus()) {
        painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 150), 2));
        painter.setBrush(Qt::NoBrush);
        painter.drawRect(word.adjusted(4, 4, -4, -2));
    }
}

void LaunchButton::paintStrip(QPainter& painter, const QRectF& area) {
    const bool running = currentMode == Mode::Close, busy = currentMode == Mode::Busy, loading = progress >= 0;
    const bool lit = strip->isEnabled() && (strip->underMouse() || strip->isDown() || panelOpen);
    // Cut into the face: darker, with a shadow above and the face's own light on its upper lip.
    const QColor ground = running ? QColor(0x4A, 0x20, 0x20) : tint(0x1D3666);
    painter.fillRect(area, QColor(ground.red(), ground.green(), ground.blue(), lit ? 120 : 165));
    painter.fillRect(QRectF(area.left(), area.top(), area.width(), 2), QColor(0, 0, 0, 60));
    if (loading) {
        const QColor bar = tint(0x76A5FF);
        const qreal length = qRound(area.width() * qBound<qreal>(0, progress, 1));
        painter.fillRect(QRectF(area.left(), area.top() + 2, length, area.height() - 2), QColor(bar.red(), bar.green(), bar.blue(), 70));
        painter.fillRect(QRectF(area.left(), area.bottom() - 3, length, 3), bar);
    }

    const QColor bright(Color::ActiveText), dim = mix(bright, ground, 0.38);
    painter.save();
    painter.setOpacity(busy ? 0.6 : 1);
    if (!picture.isNull())
        painter.drawPixmap(QPointF(area.left() + 12, area.top() + 2), picture);
    painter.setFont(AtwTheme::font());
    const QFontMetricsF metrics(painter.font());
    const qreal base = area.top() + qRound((area.height() + metrics.ascent()) / 2) - 1;
    auto write = [&](qreal x, const QString& words, const QColor& color) {
        painter.setPen(QColor(0, 0, 0, 90));
        painter.drawText(QPointF(x, base + 2), words);
        painter.setPen(color);
        painter.drawText(QPointF(x, base), words);
        return x + metrics.horizontalAdvance(words);
    };
    const qreal right = area.right() - kArrowRoom - (fetch->isHidden() ? 0 : kFetchWidth + 8);
    painter.setFont(AtwTheme::font(kTextSize, true));
    const qreal after = area.left() + 44 + QFontMetricsF(painter.font()).horizontalAdvance(version) + 8;
    write(area.left() + 44, version, bright);
    painter.setFont(AtwTheme::font());
    // The bar already shows that something comes, so the number alone will do.
    const bool narrow = loading && metrics.horizontalAdvance(progressWords) > right - after;
    write(after, wholeWords(narrow ? progressWords.section(QLatin1Char(' '), -1) : loading ? progressWords : remark, metrics, right - after), loading ? bright : dim);
    fetch->paint(painter, QRectF(area.right() - kArrowRoom - kFetchWidth, area.top() + 2, kFetchWidth, area.height() - 2), dim, bright);
    painter.restore();

    if (strip->isEnabled()) {
        // Arrow of 2 px squares.
        const qreal x = area.right() - 26, y = area.top() + 11;
        for (int i = 0; i < 7; ++i) {
            const int fall = 3 - qAbs(3 - i);
            painter.fillRect(QRectF(x + 2 * i, y + 2 * (panelOpen ? 3 - fall : fall), 2, 3), lit ? bright : dim);
        }
    }
    if (strip->hasFocus() && strip->keyboardFocus) {
        painter.setPen(QPen(QColor(0xE7, 0xED, 0xF9, 150), 2));
        painter.setBrush(Qt::NoBrush);
        painter.drawRect(area.adjusted(3, 3, -3, -3));
    }
}
