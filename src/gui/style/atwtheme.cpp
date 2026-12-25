//
// ATW launcher/config visual system. See atwtheme.h and docs/UI_DESIGN.md.
//

#include "atwtheme.h"

#include "accent.h"

#include <QApplication>
#include <QFontDatabase>
#include <QHash>
#include <QGuiApplication>
#include <QLinearGradient>
#include <QPainter>
#include <QPainterPath>
#include <QPalette>
#include <QPixmap>
#include <QPixmapCache>
#include <QScreen>
#include <QStyleFactory>
#include <QSvgRenderer>
#include <QTimer>
#include <QWidget>

#include <cmath>
#include <cstring>
#include <QtMath>
#include <vector>

namespace AtwTheme {

namespace {

QString g_fontFamily = QStringLiteral("ATW Pixel");

QColor rgb(QRgb value) {
    return QColor(value);
}

QColor rgba(QRgb value, qreal alpha) {
    QColor color(value);
    color.setAlphaF(alpha);
    return color;
}

QColor accentGlow(qreal alpha) {
    QColor color = tint(Color::Glow);
    color.setAlphaF(alpha);
    return color;
}

QString glyphResource(Glyph glyph) {
    switch (glyph) {
    case Glyph::Launch:
        return QStringLiteral(":/res/ui/launch-button/label-launch.svg");
    case Glyph::Close:
        return QStringLiteral(":/res/ui/launch-button/label-close.svg");
    case Glyph::Atw:
        return QStringLiteral(":/res/ui/window/label-atw.svg");
    case Glyph::CloseCross:
        return QStringLiteral(":/res/ui/window/glyph-close.svg");
    }
    return QString();
}

QSvgRenderer* glyphRenderer(Glyph glyph) {
    // Renderers live for the process; created lazily after QGuiApplication.
    static QHash<int, QSvgRenderer*> renderers;
    const int key = static_cast<int>(glyph);
    auto it = renderers.find(key);
    if (it == renderers.end())
        it = renderers.insert(key, new QSvgRenderer(glyphResource(glyph)));
    return it.value();
}

// Gaussian CDF for the Figma inner-glow falloff (eroded mask blurred by sigma).
qreal normalCdf(qreal x) {
    return 0.5 * (1.0 + std::erf(x / std::sqrt(2.0)));
}

void boxBlurPass(std::vector<quint32>& src, std::vector<quint32>& dst, int width, int height, int radius,
                 bool horizontal) {
    const int lines = horizontal ? height : width;
    const int length = horizontal ? width : height;
    const int window = radius * 2 + 1;
    for (int line = 0; line < lines; ++line) {
        auto at = [&](int i) -> quint32& {
            const int clamped = qBound(0, i, length - 1);
            return horizontal ? src[size_t(line) * width + clamped] : src[size_t(clamped) * width + line];
        };
        quint32 sums[4] = {0, 0, 0, 0};
        for (int i = -radius; i <= radius; ++i) {
            const quint32 p = at(i);
            sums[0] += (p >> 24) & 0xFF;
            sums[1] += (p >> 16) & 0xFF;
            sums[2] += (p >> 8) & 0xFF;
            sums[3] += p & 0xFF;
        }
        for (int i = 0; i < length; ++i) {
            quint32& out = horizontal ? dst[size_t(line) * width + i] : dst[size_t(i) * width + line];
            out = ((sums[0] / window) << 24) | ((sums[1] / window) << 16) | ((sums[2] / window) << 8)
                | (sums[3] / window);
            const quint32 add = at(i + radius + 1);
            const quint32 sub = at(i - radius);
            sums[0] += ((add >> 24) & 0xFF) - ((sub >> 24) & 0xFF);
            sums[1] += ((add >> 16) & 0xFF) - ((sub >> 16) & 0xFF);
            sums[2] += ((add >> 8) & 0xFF) - ((sub >> 8) & 0xFF);
            sums[3] += (add & 0xFF) - (sub & 0xFF);
        }
    }
}

} // namespace

// ---- Surfaces --------------------------------------------------------------

Surface launchSurface() {
    const AccentPreset& a = accent();
    return {rgb(a.top), rgb(a.middle), 0.543269, rgb(a.bottom), rgb(a.edge), accentGlow(0.30)};
}

Surface closeSurface() {
    return {rgb(0xFF7676), rgb(0xD84747), 0.543269, rgb(0x762F2F), rgb(0x4A2020), rgba(0xFF8888, 0.30)};
}

Surface selectedTabSurface() {
    return {tint(0x44639D), QColor(), 0.5, tint(0x284780), tint(0x29354B), accentGlow(0.25)};
}

Surface tabSurface() {
    return {rgb(0x38383C), QColor(), 0.5, rgb(0x343435), rgb(Color::Edge), accentGlow(0.10)};
}

Surface plainSurface(qreal light) {
    auto lit = [light](QRgb color) { return mix(rgb(color), Qt::white, light); };
    return {lit(0x53555D), lit(0x3D3E45), 0.543269, lit(0x292A30), rgb(0x191A1F), QColor(0xD8, 0xE3, 0xFF, 0x21)};
}

// ---- Fonts ----------------------------------------------------------------

void ensureFonts() {
    static bool loaded = false;
    if (loaded)
        return;
    loaded = true;
    const int id = QFontDatabase::addApplicationFont(QStringLiteral(":/res/fonts/ATW-Pixel.ttf"));
    if (id < 0)
        return;
    for (const char* bold : {"", "-3", "-5"})
        QFontDatabase::addApplicationFont(QStringLiteral(":/res/fonts/ATW-Pixel-Bold%1.ttf").arg(QLatin1String(bold)));
    const QStringList families = QFontDatabase::applicationFontFamilies(id);
    if (!families.isEmpty())
        g_fontFamily = families.first();
}

QString fontFamily() {
    ensureFonts();
    return g_fontFamily;
}

// The letters themselves, for paths: a cell is an eighth of this.
QFont outlines(int pixelSize) {
    QFont result(fontFamily());
    result.setPixelSize(pixelSize);
    result.setWeight(QFont::Medium);
    return result;
}

static qreal points(qreal pixels) {
    const QScreen* screen = QGuiApplication::primaryScreen();
    return pixels * 72 / (screen ? screen->logicalDotsPerInchY() : 96);
}

QString fixedFontFamily() {
    return QFontDatabase::systemFont(QFontDatabase::FixedFont).family();
}

constexpr int kCells = 8;      // how many cells of the font make its size

// A cell of the font takes two real pixels or more, and always a whole number: at 125 % a word is a little smaller than the rest, not blurred.
qreal typeSize(qreal wanted) {
    const qreal ratio = qGuiApp ? qGuiApp->devicePixelRatio() : 1;
    return kCells * qMax(2., std::floor(wanted * ratio / kCells + 0.02)) / ratio;
}

// The bold is half a cell stronger. Where a cell has three or five real pixels that is no whole one, so these have a file of their own.
static QString boldFamily(qreal size) {
    const int cell = qRound(size * (qGuiApp ? qGuiApp->devicePixelRatio() : 1) / kCells);
    return cell == 3 || cell == 5 ? fontFamily() + QLatin1Char(' ') + QString::number(cell) : fontFamily();
}

QFont font(qreal wanted, bool bold) {
    const qreal size = typeSize(wanted);
    QFont result(bold ? boldFamily(size) : fontFamily());
    if (size == qRound(size))
        result.setPixelSize(qRound(size));
    else
        result.setPointSizeF(points(size));     // the only way to a part of a pixel
    result.setWeight(bold ? QFont::Bold : QFont::Medium);
    result.setHintingPreference(QFont::PreferFullHinting);     // or Qt begins letters between two pixels at 125 %
    // Grayscale antialiasing like the Figma render; subpixel (ClearType) fringes
    // colour the pixel glyphs on the translucent frameless window.
    result.setStyleStrategy(QFont::StyleStrategy(QFont::PreferAntialias | QFont::NoSubpixelAntialias));
    return result;
}

void shadowed(QPainter& painter, const QPointF& at, const QString& words, const QColor& color) {
    const QPointF below = at + QPointF(0, 2);
    if (!painter.font().bold()) {
        painter.setPen(QColor(0, 0, 0, 90));
        painter.drawText(below, words);
    } else if (!words.isEmpty()) {
        // Both layers are one picture in real pixels, or they would be darker where they lie over each other.
        painter.save();
        const QTransform there = painter.deviceTransform();
        const QFontMetricsF metrics(painter.font());
        const QRect area = there.mapRect(metrics.boundingRect(words).translated(below)).toAlignedRect().adjusted(-2, -2, 2, 6);
        QImage layer(area.size(), QImage::Format_ARGB32_Premultiplied);
        layer.fill(Qt::transparent);
        QPainter ink(&layer);
        ink.setPen(Qt::black);
        const int cell = qRound(QFontInfo(painter.font()).pixelSize() * there.m22() / kCells);
        for (int deeper = 0; deeper <= qMax(1, cell / 2); ++deeper) {
            ink.setTransform(there * QTransform::fromTranslate(-area.left(), -area.top() + deeper));
            ink.setFont(painter.font());
            ink.drawText(below, words);
        }
        ink.end();
        painter.setWorldTransform(QTransform());
        painter.setRenderHint(QPainter::SmoothPixmapTransform, false);
        painter.setOpacity(painter.opacity() * 90 / 255);
        painter.drawImage(painter.deviceTransform().inverted().mapRect(QRectF(area)), layer);
        painter.restore();
    }
    painter.setPen(color);
    painter.drawText(at, words);
}

// ---- Application theme -----------------------------------------------------

// The buttons in the accent's color.
static const char* const kAccentButtons = R"(QPushButton#primary {
    background-color: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #5B8DEE, stop:0.55 #4779D8, stop:1 #3A63B1);
    color: #E7EDF9;
    border-top-color: #76A5FF;
    border-bottom-color: #29354B;
}
QPushButton#primary:hover {
    background-color: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #6A98F3, stop:0.55 #5285E2, stop:1 #4069BA);
}
QPushButton#primary:disabled {
    background-color: #33415C;
    color: #7F8BA3;
    border-top-color: #3A4A68;
    border-bottom-color: #26304A;
}
QPushButton#quiet {
    background: transparent;
    border: none;
    color: #76A5FF;
    padding: 0px;
    min-height: 17px;
}
QPushButton#quiet:hover, QPushButton#quiet:focus {
    color: #E7EDF9;
}
)";

static void applyAccentToApplication(QApplication& app);

void installApplicationTheme(QApplication& app) {
    app.setStyle(QStyleFactory::create(QStringLiteral("Fusion")));
    ensureFonts();
    app.setFont(font());

    QPalette palette;
    palette.setColor(QPalette::Window, rgb(Color::Frame));
    palette.setColor(QPalette::WindowText, rgb(Color::Label));
    palette.setColor(QPalette::Base, rgb(Color::Body));
    palette.setColor(QPalette::AlternateBase, rgb(0x38383C));
    palette.setColor(QPalette::Text, rgb(Color::Value));
    palette.setColor(QPalette::PlaceholderText, rgb(Color::InactiveText));
    palette.setColor(QPalette::Button, rgb(Color::Body));
    palette.setColor(QPalette::ButtonText, rgb(Color::Value));
    palette.setColor(QPalette::BrightText, rgb(Color::ActiveText));
    palette.setColor(QPalette::HighlightedText, rgb(Color::ActiveText));
    palette.setColor(QPalette::ToolTipBase, rgb(Color::Frame));
    palette.setColor(QPalette::ToolTipText, rgb(Color::Value));
    palette.setColor(QPalette::Light, rgb(0x45454B));
    palette.setColor(QPalette::Midlight, rgb(0x3C3C41));
    palette.setColor(QPalette::Mid, rgb(Color::Edge));
    palette.setColor(QPalette::Dark, rgb(0x202021));
    palette.setColor(QPalette::Shadow, rgb(0x141415));
    for (QPalette::ColorRole role : {QPalette::WindowText, QPalette::Text, QPalette::ButtonText})
        palette.setColor(QPalette::Disabled, role, rgb(Color::InactiveText));
    app.setPalette(palette);
    applyAccentToApplication(app);
    QTimer* later = new QTimer(&app);
    later->setObjectName(QStringLiteral("accentLater"));
    later->setSingleShot(true);
    later->setInterval(450);
    QObject::connect(later, &QTimer::timeout, &app, [&app]() { applyAccentToApplication(app); });
    QObject::connect(AccentController::instance(), &AccentController::changed, &app, [later]() {
        // A new style sheet for the program goes through every widget there is, which takes a tenth of a second on a fast computer.
        // So what is seen changes now, and the rest when the hand is at rest.
        const QString sheet = tintStyleSheet(QLatin1String(kAccentButtons));
        for (QWidget* widget : QApplication::allWidgets()) {
            if (!widget->isVisible())
                continue;
            if (widget->objectName() == QLatin1String("primary") || widget->objectName() == QLatin1String("quiet")) {
                widget->setStyleSheet(sheet);
                widget->setProperty("accentAhead", true);
            }
            widget->update();
        }
        later->start();
    });
    AccentController::instance()->followFile();
}

void settleAccent() {
    QTimer* later = qApp->findChild<QTimer*>(QStringLiteral("accentLater"), Qt::FindDirectChildrenOnly);
    if (!later || !later->isActive())
        return;
    later->stop();
    applyAccentToApplication(*qApp);
}

static void applyAccentToApplication(QApplication& app) {
    for (QWidget* widget : QApplication::allWidgets())
        if (widget->property("accentAhead").toBool()) {
            widget->setProperty("accentAhead", QVariant());
            widget->setStyleSheet({});
        }
    QPalette palette = app.palette();
    palette.setColor(QPalette::Highlight, tint(Color::Accent));
    palette.setColor(QPalette::Link, tint(0x76A5FF));
    app.setPalette(palette);
    app.setStyleSheet(applicationStyleSheet());
    QApplication::setWindowIcon(appIcon());
    for (QWidget* widget : QApplication::allWidgets())
        widget->update();
}

QString wholeWords(const QString& words, const QFontMetricsF& metrics, qreal room) {
    room += 2;      // the gap after the last letter
    QStringList left = words.split(QLatin1Char(' '));
    auto small = [&]() { return QStringList{QStringLiteral("of"), QStringLiteral("&"), QStringLiteral("to"), QStringLiteral("and")}.contains(left.last()); };
    while (left.size() > 1 && metrics.horizontalAdvance(left.join(QLatin1Char(' '))) > room)
        do
            left.removeLast();
        while (left.size() > 1 && small());
    QString result = left.join(QLatin1Char(' '));
    if (result.endsWith(QLatin1Char(',')))
        result.chop(1);
    return metrics.elidedText(result, Qt::ElideRight, room);
}

static QString inPoints(qreal size) { return QString::number(points(typeSize(size)), 'f', 3) + QStringLiteral("pt"); }

QString applicationStyleSheet() {
    // Figma tokens: #252526 frame/cards, #343435 body/inputs, #2C2C2C 3D edges,
    // #929292 labels, #BFBFBF values, #6C6C6C input text, #4779D8 accent.
    static const QString css = QStringLiteral(R"(
QWidget {
    color: #929292;
    font-family: "%2";
    font-weight: 500;
    font-size: %4;
}
QToolTip {
    background-color: #252526;
    color: #BFBFBF;
    border: 1px solid #3F3F42;
    padding: 4px 6px;
}
QDialog, QMessageBox {
    background-color: #252526;
}
QMessageBox QLabel {
    color: #BFBFBF;
}
QLabel {
    color: #929292;
    background: transparent;
}
QLabel#fieldValue {
    color: #BFBFBF;
}
QLabel#setupTitle {
    color: #E7EDF9;
    font-size: %6;
}
QLabel#setupBody {
    color: #BFBFBF;
}
QLabel#modName {
    color: #E7EDF9;
    font-family: "%7";
    font-weight: 700;
}
QLabel#modText {
    color: #BFBFBF;
}
QScrollArea#modAbout, QWidget#modAboutPage {
    background: transparent;
}
QLabel#modNotice {
    color: #E8B65C;
}
QLabel#emptyTitle {
    color: #929292;
}
QLabel#emptyBody, QLabel#listHint {
    color: #6C6C6C;
}
QLabel#toast {
    background-color: #252526;
    color: #BFBFBF;
    padding: 2px 10px 1px 9px;
    border-left: 3px solid #4779D8;
}
QLabel#toast[tone="error"] {
    color: #F9E7E7;
    border-left-color: #D84747;
}
QFrame#card, QFrame#tray {
    background-color: #252526;
    border: none;
}
QScrollArea#pageScroll, QScrollArea#pageScroll > QWidget#qt_scrollarea_viewport,
QStackedWidget#pageStack {
    background: transparent;
    border: none;
}
QLineEdit, QPlainTextEdit, QTextEdit {
    background-color: #343435;
    color: #8C8C92;
    border: none;
    border-radius: 0px;
    selection-background-color: #4779D8;
    selection-color: #E7EDF9;
}
QLineEdit {
    padding: 3px 3px 0px 3px;
}
QPlainTextEdit {
    padding: 0px 0px 0px 1px;
}
QLineEdit:hover, QPlainTextEdit:hover {
    color: #A4A4AA;
}
QLineEdit:read-only:hover {
    color: #BFBFBF;
}
QLineEdit:focus, QPlainTextEdit:focus, QTextEdit:focus {
    color: #BFBFBF;
}
QLineEdit:disabled, QPlainTextEdit:disabled {
    color: #626267;
}
QPlainTextEdit#logView {
    background-color: #1E1E1F;
    color: #BFBFBF;
    font-family: "%1";
    font-size: 12px;
    padding: 4px;
}
QPushButton {
    background-color: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #3D3D42, stop:1 #343435);
    background-clip: padding;
    color: #BFBFBF;
    border: none;
    border-top: 1px solid #47474D;
    border-bottom: 3px solid #2C2C2C;
    padding: 0px 10px;
    min-height: 20px;
}
QPushButton:hover {
    background-color: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #46464C, stop:1 #3B3B3E);
    color: #E7EDF9;
}
QPushButton:pressed {
    border-top: 3px solid transparent;
    border-bottom: 1px solid #2C2C2C;
}
QPushButton:focus {
    border-top-color: #5487E4;
}
QPushButton:disabled {
    background-color: #303031;
    color: #5C5C60;
    border-top-color: #333335;
    border-bottom-color: #2A2A2B;
}
%3AccountWidget QPushButton {
    min-height: 17px;
    padding: 0px 8px;
}
AccountWidget QLabel {
    padding-top: 4px;
    qproperty-indent: 0;
}
SetupDialog {
    background: transparent;
}
QLabel#setupStatus {
    color: #929292;
}
SetupView QPushButton#primary[tall="true"], SetupDialog QPushButton#primary[tall="true"] {
    min-height: 48px;
}
QLabel#signInBig {
    color: #E7EDF9;
    font-size: %5;
}
QLabel#signInName {
    color: #E7EDF9;
    font-size: %5;
}
QLineEdit#value {
    background-color: transparent;
    color: #BFBFBF;
    border-bottom: 2px solid transparent;
    padding: 0px 4px 0px 4px;
}
QLineEdit#value:hover {
    background-color: #2B2B2E;
    border-bottom-color: #45454B;
    color: #E7EDF9;
}
QLineEdit#value:focus {
    background-color: #1B1B1E;
    border-bottom-color: #4779D8;
    color: #E7EDF9;
}
QLineEdit#password, QLineEdit#password:focus, QLineEdit#password:hover {
    background-color: #1B1B1E;
    color: #E7EDF9;
    border-bottom: 3px solid #343435;
}
QLineEdit#password:focus {
    border-bottom-color: #4779D8;
}
QLineEdit#password[wrong="true"], QLineEdit#password[wrong="true"]:focus {
    border-bottom-color: #D84747;
}
QLabel#found {
    color: #E7EDF9;
}
QToolButton#reveal {
    background: transparent;
    border: none;
    color: #8A8A90;
}
QToolButton#reveal:hover {
    color: #E7EDF9;
}
SetupView QPushButton#quiet {
    min-height: 20px;
}
SetupView QPushButton, SetupDialog QPushButton {
    min-height: 32px;
    padding: 0px 16px;
}
QScrollBar:vertical {
    background: #2C2C2C;
    width: 9px;
    margin: 0px;
    border: none;
}
QScrollBar::handle:vertical {
    background: #4A4A4E;
    border: none;
    border-bottom: 3px solid #3B3B3F;
    min-height: 28px;
}
QScrollBar:vertical:disabled, QScrollBar::handle:vertical:disabled {
    background: transparent;
    border: none;
}
QScrollBar:horizontal {
    background: #2C2C2C;
    height: 9px;
    margin: 0px;
    border: none;
}
QScrollBar::handle:horizontal {
    background: #4A4A4E;
    border: none;
    border-right: 3px solid #3B3B3F;
    min-width: 28px;
}
QScrollBar::handle:hover {
    background: #5C5C60;
}
QScrollBar::handle:pressed {
    background: #4779D8;
    border-color: #33599F;
}
QScrollBar::add-line, QScrollBar::sub-line {
    width: 0px;
    height: 0px;
    border: none;
    background: none;
}
QScrollBar::add-page, QScrollBar::sub-page {
    background: none;
}
QAbstractScrollArea::corner {
    background: #2C2C2C;
    border: none;
}
QAbstractItemView {
    background-color: #343435;
    alternate-background-color: #38383C;
    color: #BFBFBF;
    border: none;
    selection-background-color: #284780;
    selection-color: #E7EDF9;
}
QAbstractItemView::item {
    padding: 0px 4px;
    border: none;
}
QListWidget::item {
    padding: 3px 6px;
}
QAbstractItemView::item:hover {
    background-color: #3E3E43;
}
QAbstractItemView::item:selected {
    background-color: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #44639D, stop:1 #284780);
    color: #E7EDF9;
}
QAbstractItemView::indicator {
    width: 15px;
    height: 15px;
}
QAbstractItemView::indicator:unchecked {
    image: url(:/res/ui/inputs/check-off.svg);
}
QAbstractItemView::indicator:checked {
    image: url(:/res/ui/inputs/check-on.svg);
}
QHeaderView {
    background-color: #2C2C2C;
    border: none;
}
QHeaderView::section {
    background-color: #2C2C2C;
    color: #929292;
    border: none;
    padding: 2px 6px;
}
QTableView {
    gridline-color: #2C2C2C;
}
QTableCornerButton::section {
    background-color: #2C2C2C;
    border: none;
}
QTabWidget#subTabs::pane {
    border: none;
    background: transparent;
    top: 0px;
}
QTabWidget#subTabs::tab-bar {
    left: 0px;
}
QTabWidget#subTabs > QTabBar {
    background: transparent;
}
QTabWidget#subTabs > QTabBar::tab {
    background-color: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #38383C, stop:1 #343435);
    color: #5C5C60;
    border: none;
    border-bottom: 3px solid #2C2C2C;
    padding: 3px 14px 1px 14px;
    margin: 0px 6px 9px 0px;
    min-width: 48px;
    min-height: 20px;
}
QTabWidget#subTabs > QTabBar::tab:hover:!selected {
    color: #929292;
}
QTabWidget#subTabs > QTabBar::tab:selected {
    background-color: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #44639D, stop:1 #284780);
    color: #E7EDF9;
    border-bottom-color: #29354B;
}
QComboBox {
    background-color: #343435;
    color: #BFBFBF;
    border: none;
    border-bottom: 3px solid #2C2C2C;
    padding: 1px 6px 0px 6px;
    min-height: 17px;
}
QComboBox:hover {
    background-color: #3A3A3D;
}
QComboBox::drop-down {
    border: none;
    width: 22px;
}
QComboBox::down-arrow {
    image: url(:/res/ui/inputs/chevron-down.svg);
    width: 9px;
    height: 6px;
}
QComboBox QAbstractItemView {
    background-color: #343435;
    color: #BFBFBF;
    selection-background-color: #284780;
    border: 1px solid #2C2C2C;
}
QMenu {
    background-color: #252526;
    color: #BFBFBF;
    border: 1px solid #3F3F42;
    padding: 4px 0px;
}
QMenu::item {
    padding: 4px 18px;
}
QMenu::item:selected {
    background-color: #284780;
    color: #E7EDF9;
}
QMenu::item:disabled {
    color: #5C5C60;
}
QMenu::separator {
    height: 1px;
    background: #343435;
    margin: 4px 8px;
}
)");
    // %2: platform themes assign item views/headers their own fonts, which
    // QApplication::setFont does not override; the stylesheet does. The weight
    // is the font's own; with another one it would be made bold.
    return tintStyleSheet(css.arg(fixedFontFamily(), fontFamily(), QLatin1String(kAccentButtons), inPoints(kTextSize), inPoints(kTitleSize), inPoints(kHeadSize), boldFamily(typeSize(kTextSize))));
}

// ---- Painting --------------------------------------------------------------

QColor mix(const QColor& a, const QColor& b, qreal t) {
    t = qBound<qreal>(0, t, 1);
    return QColor::fromRgbF(a.redF() + (b.redF() - a.redF()) * t,
                            a.greenF() + (b.greenF() - a.greenF()) * t,
                            a.blueF() + (b.blueF() - a.blueF()) * t,
                            a.alphaF() + (b.alphaF() - a.alphaF()) * t);
}

void paintInnerGlow(QPainter& painter, const QRectF& rect, const QColor& glow, qreal spread, qreal blur) {
    if (glow.alpha() == 0 || rect.width() < 2 || rect.height() < 2)
        return;
    painter.save();
    painter.setRenderHint(QPainter::Antialiasing, false);
    const qreal baseAlpha = glow.alphaF();
    const int rings = int(std::ceil(spread + 3 * blur));
    for (int k = 0; k < rings; ++k) {
        const qreal w = rect.width() - 2 * k;
        const qreal h = rect.height() - 2 * k;
        if (w <= 0 || h <= 0)
            break;
        const qreal alpha = baseAlpha * (1.0 - normalCdf((k + 0.5 - spread) / blur));
        if (alpha < 0.004)
            break;
        QColor color = glow;
        color.setAlphaF(alpha);
        const qreal l = rect.left() + k;
        const qreal t = rect.top() + k;
        painter.fillRect(QRectF(l, t, w, 1), color);
        if (h > 1)
            painter.fillRect(QRectF(l, t + h - 1, w, 1), color);
        if (h > 2) {
            painter.fillRect(QRectF(l, t + 1, 1, h - 2), color);
            if (w > 1)
                painter.fillRect(QRectF(l + w - 1, t + 1, 1, h - 2), color);
        }
    }
    painter.restore();
}

void paintSurface(QPainter& painter, const QRectF& face, const Surface& surface, qreal edgeHeight) {
    painter.save();
    painter.setRenderHint(QPainter::Antialiasing, false);
    painter.setPen(Qt::NoPen);
    if (edgeHeight > 0)
        painter.fillRect(QRectF(face.left(), face.bottom(), face.width(), edgeHeight), surface.edge);
    QLinearGradient gradient(face.topLeft(), face.bottomLeft());
    gradient.setColorAt(0, surface.top);
    if (surface.middle.isValid())
        gradient.setColorAt(surface.middleAt, surface.middle);
    gradient.setColorAt(1, surface.bottom);
    painter.fillRect(face, gradient);
    paintInnerGlow(painter, face, surface.glow);
    painter.restore();
}

void paintThumb(QPainter& painter, const QPointF& topLeft, bool hovered, bool pressed, bool enabled, qreal lit) {
    // Figma thumb (30 x 21): base, 3 px bevel, inner row and two grip columns.
    QColor base = tint(Color::Accent);
    QColor light = tint(Color::AccentLight);
    QColor mid = tint(Color::AccentMid);
    QColor dark = tint(Color::AccentDark);
    QColor deep = tint(Color::AccentDeep);
    if (enabled && lit < 1) {
        // The grays of the game's switch, see Surface.toggle in weave-mods/atw-rebrand.
        base = mix(rgb(0x4A4B53), base, lit);
        light = mix(rgb(0x5E6069), light, lit);
        mid = mix(rgb(0x3D3E45), mid, lit);
        dark = mix(rgb(0x2B2C32), dark, lit);
        deep = mix(rgb(0x212227), deep, lit);
    }
    if (!enabled) {
        base = rgb(0x4A4A4E);
        light = rgb(0x55555A);
        mid = rgb(0x515156);
        dark = rgb(0x3A3A3E);
        deep = rgb(0x333336);
    } else if (pressed) {
        for (QColor* c : {&base, &light, &mid, &dark, &deep})
            *c = mix(*c, Qt::black, 0.12);
    } else if (hovered) {
        for (QColor* c : {&base, &light, &mid, &dark, &deep})
            *c = mix(*c, Qt::white, 0.10);
    }
    painter.save();
    painter.setRenderHint(QPainter::Antialiasing, false);
    painter.translate(topLeft);
    painter.fillRect(QRectF(0, 0, 30, 21), base);
    painter.fillRect(QRectF(0, 18, 30, 3), dark);
    painter.fillRect(QRectF(0, 0, 30, 3), light);
    painter.fillRect(QRectF(27, 0, 3, 18), light);
    painter.fillRect(QRectF(0, 0, 3, 18), light);
    painter.fillRect(QRectF(0, 15, 30, 3), mid);
    for (qreal x : {18.0, 24.0}) {
        painter.fillRect(QRectF(x, 3, 3, 12), dark);
        painter.fillRect(QRectF(x, 9, 3, 6), deep);
    }
    painter.restore();
}

QPainterPath notchedRect(const QRectF& r, qreal n) {
    QPainterPath path;
    path.moveTo(r.left() + n, r.top());
    path.lineTo(r.right() - n, r.top());
    path.lineTo(r.right() - n, r.top() + n);
    path.lineTo(r.right(), r.top() + n);
    path.lineTo(r.right(), r.bottom() - n);
    path.lineTo(r.right() - n, r.bottom() - n);
    path.lineTo(r.right() - n, r.bottom());
    path.lineTo(r.left() + n, r.bottom());
    path.lineTo(r.left() + n, r.bottom() - n);
    path.lineTo(r.left(), r.bottom() - n);
    path.lineTo(r.left(), r.top() + n);
    path.lineTo(r.left() + n, r.top() + n);
    path.closeSubpath();
    return path;
}

QSizeF glyphSize(Glyph glyph) {
    return glyphRenderer(glyph)->viewBoxF().size();
}

void paintGlyph(QPainter& painter, Glyph glyph, const QRectF& target, const QColor& color) {
    QSvgRenderer* renderer = glyphRenderer(glyph);
    if (!renderer->isValid() || target.isEmpty())
        return;
    const QSizeF natural = renderer->viewBoxF().size();
    const qreal scale = qMin(target.width() / natural.width(), target.height() / natural.height());
    const QSizeF size = natural * scale;
    const QRectF drawRect(target.center() - QPointF(size.width() / 2, size.height() / 2), size);
    const qreal dpr = painter.device() ? painter.device()->devicePixelRatioF() : 1.0;
    const QSize pixels(qCeil(size.width() * dpr), qCeil(size.height() * dpr));
    const QString key = QStringLiteral("atw-glyph:%1:%2x%3:%4")
                            .arg(static_cast<int>(glyph)).arg(pixels.width()).arg(pixels.height())
                            .arg(color.rgba(), 8, 16, QLatin1Char('0'));
    QPixmap pixmap;
    if (!QPixmapCache::find(key, &pixmap)) {
        QImage image(pixels, QImage::Format_ARGB32_Premultiplied);
        image.fill(Qt::transparent);
        QPainter imagePainter(&image);
        imagePainter.setRenderHint(QPainter::Antialiasing);
        renderer->render(&imagePainter, QRectF(QPointF(0, 0), QSizeF(pixels)));
        imagePainter.setCompositionMode(QPainter::CompositionMode_SourceIn);
        imagePainter.fillRect(image.rect(), color);
        imagePainter.end();
        pixmap = QPixmap::fromImage(image);
        pixmap.setDevicePixelRatio(dpr);
        QPixmapCache::insert(key, pixmap);
    }
    painter.drawPixmap(drawRect.topLeft(), pixmap);
}

QImage blurred(const QImage& image, int radius) {
    if (radius <= 0 || image.isNull())
        return image;
    QImage source = image.convertToFormat(QImage::Format_ARGB32_Premultiplied);
    const int width = source.width();
    const int height = source.height();
    std::vector<quint32> a(size_t(width) * height);
    std::vector<quint32> b(size_t(width) * height);
    for (int y = 0; y < height; ++y)
        std::memcpy(&a[size_t(y) * width], source.constScanLine(y), size_t(width) * 4);
    // Three box passes approximate a Gaussian of sigma ~= radius.
    for (int pass = 0; pass < 3; ++pass) {
        boxBlurPass(a, b, width, height, radius, true);
        boxBlurPass(b, a, width, height, radius, false);
    }
    QImage result(width, height, QImage::Format_ARGB32_Premultiplied);
    for (int y = 0; y < height; ++y)
        std::memcpy(result.scanLine(y), &a[size_t(y) * width], size_t(width) * 4);
    result.setDevicePixelRatio(image.devicePixelRatio());
    return result;
}

} // namespace AtwTheme
