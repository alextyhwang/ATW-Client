//
// Accent presets. See accent.h and docs/CLIENT_IDENTITY_DESIGN.md.
//

#include "accent.h"

#include <QCoreApplication>
#include <QDir>
#include <QFileInfo>
#include <QFileSystemWatcher>
#include <QRegularExpression>
#include <QTimer>

#include <cmath>

#include "config/accentsetting.h"

namespace AtwTheme {

namespace {
constexpr QRgb kBlue = 0xFF4779D8;   // the middle blue every Figma accent derives from

int indexOf(const QString& id) {
    const QVector<AccentPreset>& presets = accentPresets();
    for (int i = 0; i < presets.size(); ++i)
        if (presets[i].id == id)
            return i;
    return -1;
}

int& currentIndex() {
    static int index = qMax(0, indexOf(AccentSetting::current()));
    return index;
}
}

const QVector<AccentPreset>& accentPresets() {
    static const QVector<AccentPreset> presets{
        {QStringLiteral("blue"), QStringLiteral("Blue"), 0xFF76A5FF, 0xFF4779D8, 0xFF2F4876, 0xFF202F4A},
        {QStringLiteral("cyan"), QStringLiteral("Cyan"), 0xFF5FCBDD, 0xFF1D8AA3, 0xFF23545F, 0xFF17363D},
        {QStringLiteral("green"), QStringLiteral("Green"), 0xFF6FD488, 0xFF2C914B, 0xFF28563A, 0xFF193625},
        {QStringLiteral("gold"), QStringLiteral("Gold"), 0xFFEBC255, 0xFFA87710, 0xFF63491A, 0xFF3E2E11},
        {QStringLiteral("orange"), QStringLiteral("Orange"), 0xFFFFA468, 0xFFC8601F, 0xFF703F20, 0xFF472814},
        {QStringLiteral("red"), QStringLiteral("Red"), 0xFFFF7676, 0xFFD84747, 0xFF762F2F, 0xFF4A2020},
        {QStringLiteral("pink"), QStringLiteral("Pink"), 0xFFFF90C8, 0xFFCC4A8B, 0xFF712F52, 0xFF481E34},
        {QStringLiteral("purple"), QStringLiteral("Purple"), 0xFFB690FF, 0xFF8256D4, 0xFF493078, 0xFF2E1F4C}};
    return presets;
}

const AccentPreset& accent() {
    return accentPresets()[currentIndex()];
}

QColor tint(QRgb blue) {
    const QColor source(blue);
    if (currentIndex() == 0)
        return source;
    const QColor from(kBlue);
    const QColor to(accent().middle);
    qreal hue = source.hslHueF() - from.hslHueF() + to.hslHueF();
    hue -= std::floor(hue);
    return QColor::fromHslF(hue,
                            qBound<qreal>(0, source.hslSaturationF() * to.hslSaturationF() / from.hslSaturationF(), 1),
                            qBound<qreal>(0, source.lightnessF() * to.lightnessF() / from.lightnessF(), 1));
}

QString tintStyleSheet(QString css) {
    if (currentIndex() == 0)
        return css;
    // Selects by colour, not by a list, so a blue added later cannot be missed.
    // Greys have almost no saturation and #E7EDF9 text is too light to match.
    static const QRegularExpression hex(QStringLiteral("#[0-9A-Fa-f]{6}\\b"));
    QString result;
    int last = 0;
    auto matches = hex.globalMatch(css);
    while (matches.hasNext()) {
        const QRegularExpressionMatch match = matches.next();
        const QColor color(match.captured());
        const int hue = color.hslHue();
        result += css.mid(last, match.capturedStart() - last);
        result += hue >= 205 && hue <= 235 && color.hslSaturationF() > 0.12 && color.lightnessF() < 0.85
            ? tint(color.rgb()).name() : match.captured();
        last = match.capturedEnd();
    }
    result += css.mid(last);
    return result.replace(QStringLiteral("inputs/check-on.svg"),
                          QStringLiteral("inputs/check-on-%1.svg").arg(accent().id));
}

QPixmap appTile() {
    return QPixmap(QStringLiteral(":/res/branding/accents/%1.png").arg(accent().id));
}

QIcon appIcon() {
    // atw-launch is what runs behind the game and has the game's tile. The launcher itself has a dark one, so that nobody mixes them up.
    if (QCoreApplication::applicationName() == QLatin1String("atw-launch"))
        return QIcon(appTile());
    return QIcon(QStringLiteral(":/res/branding/accents/%1-launcher.png").arg(accent().id));
}

AccentController::AccentController(QObject* parent) : QObject(parent) {}

AccentController* AccentController::instance() {
    static AccentController* controller = new AccentController(QCoreApplication::instance());
    return controller;
}

void AccentController::preview(const QString& id) {
    const int index = indexOf(id);
    if (index < 0 || index == currentIndex())
        return;
    currentIndex() = index;
    emit changed();
}

bool AccentController::choose(const QString& id) {
    preview(id);
    return AccentSetting::save(id);
}

void AccentController::followFile() {
    if (watcher)
        return;
    // Atomic saves replace the file, which drops a file watch, so watch its
    // folder too and pick the file up again in reload().
    const QString folder = QFileInfo(AccentSetting::filePath()).absolutePath();
    QDir().mkpath(folder);
    watcher = new QFileSystemWatcher({folder}, this);
    QTimer* settle = new QTimer(this);
    settle->setSingleShot(true);
    settle->setInterval(120);
    connect(watcher, &QFileSystemWatcher::directoryChanged, settle, qOverload<>(&QTimer::start));
    connect(watcher, &QFileSystemWatcher::fileChanged, settle, qOverload<>(&QTimer::start));
    connect(settle, &QTimer::timeout, this, &AccentController::reload);
    if (QFileInfo::exists(AccentSetting::filePath()))
        watcher->addPath(AccentSetting::filePath());
}

void AccentController::reload() {
    const QString path = AccentSetting::filePath();
    if (QFileInfo::exists(path) && !watcher->files().contains(path))
        watcher->addPath(path);
    // An absent file means setup is still previewing; keep what is on screen.
    preview(AccentSetting::saved());
}

} // namespace AtwTheme
