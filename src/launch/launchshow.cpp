//
// The launcher turning into the game. See launchshow.h.
//

#include "launchshow.h"

#include <QCloseEvent>
#include <QCursor>
#include <QDir>
#include <QFile>
#include <QGuiApplication>
#include <QJsonDocument>
#include <QJsonObject>
#include <QKeyEvent>
#include <QPainter>
#include <QPainterPath>
#include <QScreen>
#include <QTimer>

#include <algorithm>
#include <cmath>
#include <condition_variable>
#include <deque>
#include <mutex>
#include <thread>

#include "config/config.h"
#include "core/versions/gameversions.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/windowframe.h"
#include "launch/offlinelauncher.h"
#include "core/look/scenes.h"
#include "util/fs.h"
#include "util/gamewindow.h"
#include "util/linuxdesktop.h"
#include "util/macdesktop.h"
#include "util/uisounds.h"

#ifdef Q_OS_WIN
#include <windows.h>
#endif

namespace {
const char* const kFiles[] = {"pid", "stop", "go", "progress", "at", "drawn", "gone", "quit", "over", "doing", "film"};

// ---- Motion. Times are milliseconds, curves the ones in docs/UI_DESIGN.md. ----

double clamp(double v, double low = 0, double high = 1) { return std::max(low, std::min(high, v)); }
double mixed(double a, double b, double t) { return a + (b - a) * t; }

double bezier(double x1, double y1, double x2, double y2, double x) {
    if (x <= 0) return 0;
    if (x >= 1) return 1;
    auto at = [](double a, double b, double t) { return 3 * a * t * (1 - t) * (1 - t) + 3 * b * t * t * (1 - t) + t * t * t; };
    double low = 0, high = 1, t = x;
    for (int i = 0; i < 20; ++i) {
        (at(x1, x2, t) < x ? low : high) = t;
        t = (low + high) / 2;
    }
    return at(y1, y2, t);
}
double easeInOut(double x) { return bezier(.77, 0, .175, 1, x); }
double out(double t, double at, double length) { return LaunchShow::easeOut((t - at) / length); }
double inOut(double t, double at, double length) { return easeInOut((t - at) / length); }

QRectF mixed(const QRectF& a, const QRectF& b, double t) {
    return QRectF(mixed(a.x(), b.x(), t), mixed(a.y(), b.y(), t), mixed(a.width(), b.width(), t), mixed(a.height(), b.height(), t));
}

QRect snapped(const QRectF& r) {
    const int x = qRound(r.x()), y = qRound(r.y());
    return QRect(x, y, qRound(r.right()) - x, qRound(r.bottom()) - y);
}

// ---- Lettering: the squares of the LAUNCH artwork and of the game's title. ----

const char* const* letter(char c) {
    static const char* A[] = {"#######", "#######", "###.###", "###.###", "#######", "#######", "###.###", "###.###", "###.###", "###.###"};
    static const char* T[] = {"#######", "#######", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###..", "..###.."};
    static const char* W[] = {"###....###", "###....###", "###....###", "###.##.###", "###.##.###", "##########", "##########", "####..####", ".###..###.", ".###..###."};
    static const char* C[] = {"######", "######", "###...", "###...", "###...", "###...", "###...", "###...", "######", "######"};
    static const char* L[] = {"###...", "###...", "###...", "###...", "###...", "###...", "###...", "###...", "######", "######"};
    static const char* I[] = {"###", "###", "###", "###", "###", "###", "###", "###", "###", "###"};
    static const char* E[] = {"#######", "#######", "###....", "###....", "######.", "######.", "###....", "###....", "#######", "#######"};
    static const char* N[] = {"###..###", "###..###", "####.###", "####.###", "########", "########", "###.####", "###.####", "###..###", "###..###"};
    static const char* U[] = {"###.###", "###.###", "###.###", "###.###", "###.###", "###.###", "###.###", "###.###", "#######", "#######"};
    static const char* H[] = {"###.###", "###.###", "###.###", "###.###", "#######", "#######", "###.###", "###.###", "###.###", "###.###"};
    switch (c) {
    case 'A': return A; case 'T': return T; case 'W': return W; case 'C': return C; case 'L': return L;
    case 'I': return I; case 'E': return E; case 'N': return N; case 'U': return U; default: return H;
    }
}

constexpr int kRows = 10, kSquares = 61;    // of "ATW CLIENT"
constexpr float kGaps = 10.5f, kWord = 3.5f;

const QColor kOutline(0x15, 0x16, 0x1D), kWhiteEdge(0x6B, 0x73, 0x84), kPlain(0xE7, 0xED, 0xF9), kPlainEdge(0x32, 0x32, 0x3A);

QColor shade(double down, const QColor& top, const QColor& middle, const QColor& bottom) {
    return down < .55 ? AtwTheme::mix(top, middle, down / .55) : AtwTheme::mix(middle, bottom, (down - .55) / .45);
}

struct Inks { QColor face, edge, lit; };
Inks ink(bool accented, double down) {
    if (!accented)
        return {shade(down, QColor(0xFF, 0xFF, 0xFF), QColor(0xF1, 0xF4, 0xFA), QColor(0xC6, 0xCE, 0xDD)), kWhiteEdge, Qt::white};
    const AtwTheme::AccentPreset& a = AtwTheme::accent();
    const QColor top(a.top), middle(a.middle);
    return {shade(down, AtwTheme::mix(top, Qt::white, .17), AtwTheme::mix(top, middle, .45), middle), QColor(a.bottom),
            AtwTheme::mix(top, Qt::white, .6)};
}

// ---- The order background squares arrive in. Loading.java computes the same numbers. ----

double scatter(int column, int row) {
    quint32 h = quint32(column) * 73856093u ^ quint32(row) * 19349663u;
    h ^= h >> 13;
    h *= 1274126177u;
    h ^= h >> 16;
    return (h & 0x7FFFFFFF) / 2147483647.0;
}

float coverage(float at, float from, float to, float deviation) {
    auto normal = [](float z) { return .5f * std::erfc(-z / 1.41421356f); };
    return normal((at - from) / deviation) - normal((at - to) / deviation);
}

// When the launcher's picture has given way to the loading screen.
constexpr double kSceneStays = 520, kSceneGone = 1080;

double number(const char* name) {
    QFile file(LaunchShow::file(name));
    return file.open(QIODevice::ReadOnly) ? file.readAll().trimmed().toDouble() : 0;
}

#ifdef Q_OS_WIN
struct Search { DWORD pid; HWND found; };
BOOL CALLBACK findGame(HWND window, LPARAM data) {
    auto* search = reinterpret_cast<Search*>(data);
    DWORD pid = 0;
    GetWindowThreadProcessId(window, &pid);
    if (pid != search->pid || !IsWindowVisible(window) || !LaunchShow::isGame(quintptr(window)))
        return TRUE;
    search->found = window;
    return FALSE;
}
#endif
}

double LaunchShow::easeOut(double x) { return bezier(.23, 1, .32, 1, x); }

bool LaunchShow::supported() {
    return qgetenv("ATW_LAUNCH_SHOW") != "0";
}

bool LaunchShow::isGame(quintptr window) {
#ifdef Q_OS_WIN
    wchar_t name[16] = L"";
    GetClassNameW(HWND(window), name, 16);
    for (const wchar_t* known : {L"LWJGL", L"GLFW30", L"SDL_app"})
        if (!wcscmp(name, known))
            return true;
#else
    Q_UNUSED(window);
#endif
    return false;
}

bool LaunchShow::reducedMotion() {
#ifdef Q_OS_WIN
    BOOL on = TRUE;
    return SystemParametersInfoW(SPI_GETCLIENTAREAANIMATION, 0, &on, 0) && !on;
#elif defined(Q_OS_LINUX)
    return LinuxDesktop::reducedMotion();
#else
    return MacDesktop::reducedMotion();
#endif
}

QString LaunchShow::folder() {
    return FS::combinePaths(FS::getPackageRoot(), QStringLiteral("data/tmp/launch-show"));
}

QString LaunchShow::file(const char* name) { return folder() + QLatin1Char('/') + QLatin1String(name); }

bool LaunchShow::has(const char* name) { return QFile::exists(file(name)); }

void LaunchShow::put(const char* name, const QByteArray& text) {
    QDir().mkpath(folder());
    // Written beside it and moved over it, so nobody reads half of one. Not with QSaveFile: that waits until the disk has it, and beside a build
    // or a download the menu waited too.
    const QString to = file(name), from = to + QStringLiteral(".new");
    QFile out(from);
    if (!out.open(QIODevice::WriteOnly) || out.write(text) != text.size())
        return;
    out.close();
#ifdef Q_OS_WIN
    MoveFileExW(LPCWSTR(from.utf16()), LPCWSTR(to.utf16()), MOVEFILE_REPLACE_EXISTING);
#else
    ::rename(QFile::encodeName(from).constData(), QFile::encodeName(to).constData());
#endif
}

void LaunchShow::clear() {
    for (const char* name : kFiles)
        QFile::remove(file(name));
}

QRect LaunchShow::gameArea(const Config& config) {
    QScreen* screen = QGuiApplication::primaryScreen();
    const QRect whole = screen->geometry();
    const QDir gameFolder(GameVersions::gameDirectory(config));
    // Lunar's own copy of the options wins over Minecraft's.
    QFile lunar(gameFolder.filePath(QStringLiteral("optionsLC.txt"))), options(gameFolder.filePath(QStringLiteral("options.txt")));
    QString full;
    if (lunar.open(QIODevice::ReadOnly))
        full = QJsonDocument::fromJson(lunar.readAll()).object()[QStringLiteral("fullscreen")].toVariant().toString();
    if (full.isEmpty() && options.open(QIODevice::ReadOnly))
        for (const QByteArray& line : options.readAll().split('\n'))
            if (line.startsWith("fullscreen:"))
                full = QString::fromLatin1(line.mid(11).trimmed());
    if (full == QLatin1String("true"))
        return whole;
    // LWJGL centers the window. Its exact place is taken over once it exists.
#ifdef Q_OS_MACOS
    QRect area(QPoint(), OfflineLauncher::gameWindowSize(config));      // in points already
#else
    QRect area(QPoint(), (QSizeF(OfflineLauncher::gameWindowSize(config)) / screen->devicePixelRatio()).toSize());
#endif
    area.moveCenter(whole.center());
    return area;
}

LaunchShow::Origin LaunchShow::iconAtPointer() {
    QRect icon(0, 0, 48, 48);
    icon.moveCenter(QCursor::pos());
    return {icon, QRect(), QImage()};
}

LaunchShow::LaunchShow(const QRect& wanted, const Origin& start, const QString& gameVersion, QWidget* parent)
    : QWidget(parent), origin(start), gameVersion(gameVersion),
      seconds(gameVersion == QLatin1String(GameVersions::kClassic) ? QByteArray("seconds") : "seconds-" + gameVersion.toLatin1()) {
#ifdef Q_OS_LINUX
    layered = QGuiApplication::platformName().startsWith(QLatin1String("wayland"));
    // Under X11 no window manager may put it in a tile or under a panel.
    setWindowFlags(Qt::Window | Qt::FramelessWindowHint | (layered ? Qt::WindowFlags() : Qt::BypassWindowManagerHint | Qt::WindowStaysOnTopHint));
#else
    setWindowFlags(Qt::Window | Qt::FramelessWindowHint);
#endif
    setAttribute(layered ? Qt::WA_TranslucentBackground : Qt::WA_OpaquePaintEvent);
    setAttribute(Qt::WA_NoSystemBackground);
    setAttribute(Qt::WA_QuitOnClose, false);
    setWindowTitle(QStringLiteral("ATW Client"));
    setWindowIcon(AtwTheme::appIcon());
    AtwTheme::ensureFonts();

    QScreen* screen = QGuiApplication::primaryScreen();
    dpr = screen->devicePixelRatio();
    const QRect area = layered ? screen->geometry() : wanted;
    // A launcher on another monitor, or at a place nobody tells, starts from the middle of the game's.
    if (layered || QGuiApplication::screenAt(origin.frame.center()) != screen) {
        const QPoint shift = area.center() - origin.frame.center();
        origin.frame.translate(shift);
        origin.button.translate(shift);
    }
    const QRect all = area.united(origin.frame);
    setGeometry(all);
    auto real = [&](const QRect& r) {
        return QRectF((r.x() - all.x()) * dpr, (r.y() - all.y()) * dpr, r.width() * dpr, r.height() * dpr);
    };
    game = snapped(real(area));
    from = real(origin.frame);
    button = real(origin.button);
    icon = origin.button.isEmpty();
    calm = reducedMotion();
    s = std::max(.35f, std::min(game.width() / 1440.f, game.height() / 810.f));
    message = QStringLiteral("Starting Minecraft");
    usual = clamp(number(seconds), 6, 60);
    longStart = !has(seconds) && gameVersion != QLatin1String(GameVersions::kClassic);
    if (!has(seconds))
        usual = longStart ? 150 : 20;

    whole = std::max(usual + 1.5, number("whole-" + gameVersion.toLatin1()));
    if (!has("whole-" + gameVersion.toLatin1()))
        whole = usual * 1.35;
    if (!calm && !layered)
        route = FilmPlan::of(gameVersion);

    const QSize size = game.size();
    const float titleWidth = 400 * s, scale = s;
    const QString begin_ = route.valid() ? route.cover() : QString();
    AtwTheme::accent();
    pending = std::async(std::launch::async, [gameVersion, begin_, size, titleWidth, scale]() { return paintArt(gameVersion, begin_, size, titleWidth, scale); });
    plan();
#ifdef Q_OS_WIN
    // Qt would add the program's own name to the title.
    SetWindowTextW(HWND(winId()), L"ATW Client");
#endif
    timer = new QTimer(this);
    timer->setTimerType(Qt::PreciseTimer);
    connect(timer, &QTimer::timeout, this, &LaunchShow::step);
}

QVector<LaunchShow::Block> LaunchShow::lay(const char* text, float x, float y, float cell, float gap, float word) {
    QVector<Block> blocks;
    int index = 0;
    bool accented = text[1] == 'T';     // "ATW", then white
    for (const char* c = text; *c; ++c) {
        if (*c == ' ') {
            x += word - gap;
            accented = false;
            continue;
        }
        const char* const* rows = letter(*c);
        const int columns = int(qstrlen(rows[0]));
        for (int row = 0; row < kRows; ++row)
            for (int column = 0; column < columns; ++column)
                if (rows[row][column] == '#')
                    blocks.append({row, index, row * 20 + column, row == 0 || rows[row - 1][column] != '#',
                                   accented ? 'a' : *c, x + column * cell, y + row * cell, cell});
        x += columns * cell + gap;
        ++index;
    }
    return blocks;
}

// As Wordmark.java places it: whole-pixel squares, the gaps take up the rest.
QVector<LaunchShow::Block> LaunchShow::title(float centerX, float top, float width) {
    const float across = std::round(width);
    const int cell = std::max(1, int(across / (kSquares + 1.45f * kGaps) + .25f));
    const float gap = (across - kSquares * cell) / kGaps;
    return lay("ATW CLIENT", std::round(centerX - across / 2), std::round(top), cell, gap, kWord * gap);
}

LaunchShow::Art LaunchShow::paintArt(const QString& gameVersion, const QString& start, QSize size, float titleWidth, float s) {
    auto cover = [size](const QString& path) {
        QImage image = QImage(path).convertToFormat(QImage::Format_RGB32);
        if (image.isNull()) {
            image = QImage(size, QImage::Format_RGB32);
            image.fill(QColor(0x1A, 0x18, 0x22));
        }
        if (image.size() == size)
            return image;
        const QSize scaled = image.size().scaled(size, Qt::KeepAspectRatioByExpanding);
        image = image.scaled(scaled, Qt::IgnoreAspectRatio, Qt::SmoothTransformation);
        return image.copy((scaled.width() - size.width()) / 2, (scaled.height() - size.height()) / 2, size.width(), size.height());
    };
    Art art;
    art.home = cover(Scenes::file(gameVersion, Scenes::Kind::Home));
    art.loading = cover(start.isEmpty() ? Scenes::file(gameVersion, Scenes::Kind::Loading) : start);

    // The finished title with its soft shadow, as Wordmark.java bakes it.
    const float width = std::round(titleWidth);
    const int margin = int(std::ceil(30 * s)), cell = std::max(1, int(width / (kSquares + 1.45f * kGaps) + .25f));
    const int depth = qRound(cell * 2.25f), line = std::max(1, qRound(cell / 2.f)), tall = kRows * cell;
    const QVector<Block> blocks = title(margin + width / 2, margin, width);
    const QSize box(int(width) + 2 * margin, tall + depth + 2 * margin);
    QImage shadow(box, QImage::Format_ARGB32_Premultiplied);
    shadow.fill(Qt::transparent);
    auto square = [](const Block& b, int c) { return QRect(qRound(b.x), qRound(b.y), c, c); };
    {
        QPainter painter(&shadow);
        for (const Block& b : blocks)
            painter.fillRect(square(b, cell).adjusted(0, 0, 0, depth), QColor(0x0C, 0x0D, 0x18));
    }
    // Three box passes stand in for the game's Gaussian with a deviation of 9 design pixels.
    shadow = AtwTheme::blurred(shadow, std::max(1, qRound(9 * s)));
    art.title = QImage(box, QImage::Format_ARGB32_Premultiplied);
    art.title.fill(Qt::transparent);
    QPainter painter(&art.title);
    painter.setOpacity(.6);
    painter.drawImage(0, qRound(5 * s), shadow);
    painter.setOpacity(1);
    for (const Block& b : blocks)
        painter.fillRect(square(b, cell).adjusted(-line, -line, line, depth + line), kOutline);
    for (const Block& b : blocks)
        painter.fillRect(square(b, cell).adjusted(0, 0, 0, depth), ink(b.ink == 'a', 0).edge);
    for (const Block& b : blocks) {
        const QRect face = square(b, cell);
        for (int y = 0; y < cell; ++y)
            painter.fillRect(face.x(), face.y() + y, cell, 1, ink(b.ink == 'a', (b.row * cell + y) / double(tall - 1)).face);
        if (b.top)
            painter.fillRect(face.x(), face.y(), cell, line, ink(b.ink == 'a', 0).lit);
    }
    art.margin = margin;
    return art;
}

// Which square of the start becomes which square of the title. Letters both share keep
// theirs; the rest is built from the squares left over.
void LaunchShow::plan() {
    const float middle = game.x() + game.width() / 2.f, up = game.y() + game.height() / 2.f;
    target = title(middle, up + (307 - 405) * s, 400 * s);
    const float k = icon ? from.width() / 48 : button.width() / 322;
    source = icon ? lay("ATW", from.x() + 5.5f * k, from.y() + 14.8f * k, 1.384f * k, 1.98f * k, 0)
                  : lay("LAUNCH", button.x() + 52.2f * k, button.y() + 16.2f * k, 4.48f * k, 6.37f * k, 0);
    const char* text = icon ? "ATW" : "LAUNCH";
    for (Block& b : source)
        b.ink = text[b.letter];
    const char* names = "ATWCLIENT";
    QVector<int> rest;
    for (int i = 0; i < source.size(); ++i)
        if (!strchr(names, source[i].ink))
            rest.append(i);
    int used[128], next = 0;
    std::fill(used, used + 128, -1);
    quint32 seed = 7;
    auto random = [&seed]() { return (seed = quint32(quint64(seed) * 16807 % 2147483647)) / 2147483647.f; };
    for (const Block& b : target) {
        const char name = names[b.letter];
        int found = -1;
        if (used[int(name)] < 0 || used[int(name)] == b.letter)
            for (int i = 0; found < 0 && i < source.size(); ++i)
                if (source[i].ink == name && source[i].cell == b.cell)
                    found = i;
        if (found >= 0)
            used[int(name)] = b.letter;
        else
            found = rest.isEmpty() ? next++ * 7 % source.size() : rest[next++ * 7 % rest.size()];
        const float delay = random() * 70, height = (26 + random() * 46) * .9f * s;
        moves.append({found, delay, height});
    }

    const float size = 72 * s, cx = game.width() / 2.f, cy = game.height() / 2.f;
    const int across = int(std::ceil(cx / size)), down = int(std::ceil(cy / size));
    double most = 0;
    for (int row = -down; row < down; ++row)
        for (int column = -across; column < across; ++column) {
            const double order = std::hypot(column + .5, (row + .5) * 1.3) / 12 + scatter(column, row) * .42;
            const QPoint a(qRound(cx + column * size), qRound(cy + row * size));
            const QPoint b(qRound(cx + (column + 1) * size), qRound(cy + (row + 1) * size));
            tiles.append({QRect(a, QSize(b.x() - a.x(), b.y() - a.y())), float(order), false});
            most = std::max(most, order);
        }
    for (Tile& tile : tiles)
        tile.start = float(.06 + tile.start / most * .86);
}

void LaunchShow::open() {
    clock.start();
    lastWatch.start();
    shape = snapped(from);
    cut();
    // Layered from the start: switching it on for the fade could flash.
    if (!layered)
        setWindowOpacity(254 / 255.);
    layered ? showFullScreen() : show();
#ifdef Q_OS_MACOS
    MacDesktop::coverEverything(this);
#endif
    raise();
    activateWindow();
    timer->start(4);
}

// Only the picture is there, not the rest of the window.
void LaunchShow::cut() {
    if (!layered)
        setMask(QRegion(QRect(int(std::floor(shape.x() / dpr)), int(std::floor(shape.y() / dpr)), int(std::ceil(shape.width() / dpr)), int(std::ceil(shape.height() / dpr)))));
}

void LaunchShow::leave() {
    if (leaving.isValid())
        return;
    if (flying && !landed)
        land();
    leaving.start();
    UiSounds::endLoading();
    note("sound");
#ifdef Q_OS_WIN
    // Let the game have the keyboard as soon as it can be seen.
    DWORD owner = 0;
    GetWindowThreadProcessId(GetForegroundWindow(), &owner);
    if (gameWindow && owner == GetCurrentProcessId())
        SetForegroundWindow(HWND(gameWindow));
    note("foreground");
#else
    const qint64 front = GameWindow::activePid();
    if (gameWindow && (front == 0 || front == QCoreApplication::applicationPid()))
        GameWindow::activate(gameWindow);
#endif
}

void LaunchShow::keyPressEvent(QKeyEvent* event) {
    if (event->key() == Qt::Key_Escape)
        leave();
}

// Alt+F4 or "Close all windows": fade out like Escape, so whoever waits for finished() hears of it.
void LaunchShow::closeEvent(QCloseEvent* event) {
    event->ignore();
    leave();
}

QRectF LaunchShow::opening(double t) const {
    const double k = inOut(t, icon ? 60 : 200, calm ? 1 : icon ? 540 : 720);
    return mixed(from, QRectF(game), k);
}

struct LaunchShow::Writer {
    std::mutex lock;
    std::condition_variable more;
    std::deque<std::pair<QByteArray, QByteArray>> notes;
    bool stop = false;
    std::thread thread{[this] {
        std::unique_lock<std::mutex> hold(lock);
        for (;;) {
            more.wait(hold, [this] { return stop || !notes.empty(); });
            if (notes.empty())
                return;
            const auto next = std::move(notes.front());
            notes.pop_front();
            hold.unlock();
            put(next.first.constData(), next.second);
            hold.lock();
        }
    }};
    // Everything told is written before it ends.
    ~Writer() {
        {
            std::lock_guard<std::mutex> hold(lock);
            stop = true;
        }
        more.notify_one();
        thread.join();
    }
};

LaunchShow::~LaunchShow() = default;

void LaunchShow::tell(const char* name, const QByteArray& text) {
    if (!writer)
        writer = std::make_unique<Writer>();
    std::lock_guard<std::mutex> hold(writer->lock);
    // Only the newest number of a kind counts.
    auto& notes = writer->notes;
    notes.erase(std::remove_if(notes.begin(), notes.end(), [&](const auto& each) { return each.first == name; }), notes.end());
    notes.emplace_back(name, text);
    writer->more.notify_one();
}

void LaunchShow::note(const char* what) {
    const double took = sinceNote.isValid() ? sinceNote.nsecsElapsed() / 1e6 : 0;
    sinceNote.start();
    if (took > stood) {
        stood = took;
        stoodIn = what;
        stoodAt = clock.elapsed() / 1000.;
    }
}

void LaunchShow::step() {
    note("between steps");
    const double t = clock.elapsed();
    if (leaving.isValid()) {
        const double k = leaving.elapsed() / double(fadeMs);
        if (k >= 1) {
            timer->stop();
            hide();
            note("hide");
            tell("gone");
            note("tell gone");
            if (arrived) {      // for the next start's guess; nobody waits for it now
                tell(seconds, QByteArray::number(startSeconds, 'f', 1));
                tell("whole-" + gameVersion.toLatin1(), QByteArray::number(wholeSeconds, 'f', 1));
            }
            if (tried) {
                tell("film", film.report().toUtf8() + QStringLiteral("; menu drawn at %1 s, seen from %2 s; held up for %3 ms at most, by %4, until %5 s")
                    .arg(wholeSeconds, 0, 'f', 2).arg((clock.elapsed() - leaving.elapsed()) / 1000., 0, 'f', 2).arg(qRound(stood)).arg(QLatin1String(stoodIn)).arg(stoodAt, 0, 'f', 2).toUtf8());
                film.close();
            }
            emit finished();
            deleteLater();
            return;
        }
        if (layered) {
            solid = 1 - k;
            update();
        } else {
            setWindowOpacity((1 - k) * 254 / 255.);
        }
        note("opacity");
    }
    const QRect next = snapped(opening(t));
    const bool moved = next != shape;
    if (moved) {
        shape = next;
        cut();
    }
    if (lastWatch.elapsed() >= (gameWindow ? 30 : 60)) {
        lastWatch.restart();
        watch();
        note("watch");
    }
    if (!announced && t > 320) {
        announced = true;
        emit covered();
    }

    const double passed = lastStep.isValid() ? lastStep.elapsed() : 0;
    lastStep.start();
    if (taken) {
        // Once the game counts, move smoothly towards its number.
        progress += (told - progress) * (1 - std::exp(-passed / (ready ? 70. : 140.)));
        if (ready && progress > .996 && !leaving.isValid() && (!flying || film.arrived() || clock.elapsed() / 1000. - wholeSeconds > 1)) {     // the player never waits for the film
            progress = 1;
            arrived = true;
            if (flies())
                world = art.home;
            update();
            leave();
            return;
        }
    } else if (!leaving.isValid()) {
        // Before that, follow how long starting took last time and slow down if this takes longer.
        const double x = (t - 1000) / 1000 / usual;
        progress = std::max(progress, .8 * (x < .85 ? clamp(x) : .85 + .15 * (1 - std::exp((.85 - x) / .15))));
        if (progress - written > .002) {
            written = progress;
            tell("progress", QByteArray::number(progress, 'f', 4));
            note("tell progress");
        }
    }
    if (flies()) {
        fly(t);
        note("fly");
    } else {
        if (tried && !landed) {     // today's squares instead, also when it ends in the middle
            landed = true;
            flying = false;
            tell("film", film.report().toUtf8());
            film.close();
            update();
        }
        sing();
    }
    if (t < 1700 && !flying) {
        update();
        return;
    }
    if (timer->interval() < 16)
        timer->start(16);
    if (flying)
        return;
    if (progress - shownProgress < .0005 && !moved)
        return;
    QRegion dirty;
    for (const Tile& tile : tiles)
        if (!flies() && !tile.done && progress > tile.start)
            dirty += tile.rect.translated(game.topLeft());
    const float left = game.x() + game.width() / 2.f - 292 * s, up = game.y() + game.height() / 2.f + (428 - 405) * s;
    dirty += QRectF(left, up, 584 * s, 80 * s).toAlignedRect();
    shownProgress = progress;
    QRegion logical;
    for (const QRect& r : dirty)
        logical += QRectF(r.x() / dpr, r.y() / dpr, r.width() / dpr, r.height() / dpr).toAlignedRect();
    update(logical);
}

// ---- The flight ----

// How many seconds the game still needs, from how long it took last time and what it tells now.
double LaunchShow::remaining(double t) const {
    const double after = std::max(1., whole - usual);       // its own loading, once it tells how far it is
    if (ready)
        return 0;
    if (!taken)
        return std::max(after, whole - t / 1000);
    return std::max(.4, after * (1 - told) / std::max(.05, 1 - takenAt));
}

void LaunchShow::fly(double t) {
    if (!tried && !art.home.isNull()) {
        tried = true;
        film.open(route, quintptr(winId()), game, art.home);
        return;
    }
    // Once the letters have landed the picture that filled the window begins to move.
    if (!flying && t > 1330 && film.ready() && !leaving.isValid()) {
        lay(true);
        film.show();
        flying = true;
    }
    if (!flying)
        return;
    if (!lastGuess.isValid() || lastGuess.elapsed() > 200) {
        lastGuess.start();
        film.expect(remaining(t), taken);
    }
    if (ready)
        film.hurry();
    lay(false);
}

// Title and version do not change, so only the bar and its words are drawn again.
void LaunchShow::lay(bool all) {
    if (!all && (std::abs(progress - shownProgress) < .0004 || (lastLay.isValid() && lastLay.elapsed() < 30)))
        return;
    lastLay.start();
    shownProgress = progress;
    const double t = 1e6;
    const float middle = game.x() + game.width() / 2.f, up = game.y() + game.height() / 2.f - 405 * s;
    auto part = [&](int layer, const QRectF& where, const std::function<void(QPainter&)>& paint) {
        const QRect area = where.toAlignedRect().intersected(game);
        QImage image(area.size(), QImage::Format_ARGB32_Premultiplied);
        image.fill(Qt::transparent);
        QPainter painter(&image);
        painter.translate(-area.topLeft());
        paint(painter);
        painter.end();
        film.overlay(layer, image, area.topLeft() - game.topLeft());
    };
    part(0, QRectF(middle - 296 * s, up + 426 * s, 592 * s, 78 * s), [&](QPainter& painter) { paintLoading(painter, t); paintBar(painter, t); });
    if (!all)
        return;
    part(1, QRectF(middle - 250 * s, up + 270 * s, 500 * s, 150 * s), [&](QPainter& painter) { paintTitle(painter, 1); });
    part(2, QRectF(game.x() + 20 * s, game.y() + game.height() - 70 * s, 360 * s, 44 * s), [&](QPainter& painter) { paintFooter(painter, t); });
}

// Back to this window's own picture, the same one after a flight that arrived.
void LaunchShow::land() {
    landed = true;
    if (film.arrived())
        world = art.home;
    note("before landing");
    repaint();
    note("repaint");
    film.hide();
    note("film hide");
}

// A note for the squares that arrived since the last one, from where they are.
void LaunchShow::sing() {
    if (leaving.isValid() || (lastNote.isValid() && lastNote.elapsed() < 175))
        return;
    float side = 0;
    int count = 0;
    for (Tile& tile : tiles) {
        if (tile.heard || progress <= tile.start)
            continue;
        tile.heard = true;
        side += tile.rect.center().x() / float(game.width()) * 2 - 1;
        ++count;
    }
    if (!count)
        return;
    lastNote.start();
    UiSounds::playSquare(float(clamp(side / count * 1.8, -1, 1)));
}

void LaunchShow::watch() {
    if (leaving.isValid())
        return;
    // The newer versions may need minutes when their mods have changed. If they end, someone says so.
    const bool classic = gameVersion == QLatin1String(GameVersions::kClassic);
    if (has("stop") || clock.elapsed() > (classic ? 150000 : 600000) || (!classic && has("quit")))
        return leave();
    if (!gameWindow)    // read again: a failed start is repeated once
        gamePid = qint64(number("pid"));
#ifdef Q_OS_WIN
    if (gameWindow && !IsWindow(HWND(gameWindow)))
        gameWindow = 0;
    if (gamePid && !gameWindow) {
        Search search{DWORD(gamePid), nullptr};
        EnumWindows(findGame, LPARAM(&search));
        gameWindow = quintptr(search.found);
        if (gameWindow && !taken) {
            message = QStringLiteral("Loading the game");
            shownProgress = -1;
        } else {
            AllowSetForegroundWindow(DWORD(gamePid));
        }
    }
#else
    if (gameWindow && !GameWindow::exists(gameWindow))
        gameWindow = 0;
    if (gamePid && !gameWindow) {
        gameWindow = GameWindow::find(gamePid);
        if (gameWindow) {
            const qint64 front = GameWindow::activePid();
            if (front == 0 || front == QCoreApplication::applicationPid())
                GameWindow::activate(gameWindow);
            if (!taken) {
                message = QStringLiteral("Loading the game");
                shownProgress = -1;
            }
        }
    }
#endif
    note("find window");
    if (!gameWindow && !taken) {
        QFile doing(file("doing"));
        QString words = doing.open(QIODevice::ReadOnly) ? QString::fromUtf8(doing.readAll()) : QString();
        if (words.isEmpty())
            words = longStart ? QStringLiteral("First start, this takes a few minutes")
                : !classic && clock.elapsed() > 60000 ? QStringLiteral("Still starting, this can take minutes") : QStringLiteral("Starting Minecraft");
        if (words != message) {
            message = words;
            shownProgress = -1;
        }
    }
#ifdef Q_OS_WIN
    if (gameWindow) {
        // A window of the size we drew for: sit exactly on its picture.
        RECT inside{};
        POINT corner{};
        GetClientRect(HWND(gameWindow), &inside);
        ClientToScreen(HWND(gameWindow), &corner);
        const QPoint mine = mapToGlobal(QPoint()) * dpr + game.topLeft();
        if (clock.elapsed() > 1700 && QSize(inside.right, inside.bottom) == game.size() && QPoint(corner.x, corner.y) != mine) {
            // Up to 1.16.5 GLFW opens its window in a corner and the game centers it much later. It
            // comes here instead; only one that stays elsewhere is followed.
            RECT outside{};
            if (!classic && !brought.isValid() && GetWindowRect(HWND(gameWindow), &outside)) {
                brought.start();
                SetWindowPos(HWND(gameWindow), nullptr, outside.left + mine.x() - corner.x, outside.top + mine.y() - corner.y, 0, 0,
                             SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE | SWP_ASYNCWINDOWPOS);
            } else if (classic || brought.elapsed() > 20000) {
                move(pos() + (QPointF(corner.x, corner.y) - mine).toPoint() / dpr);
            }
        }
    }
#else
    if (gameWindow && !layered && clock.elapsed() > 1700)
        follow(GameWindow::area(gameWindow));
#endif
    note("place");
    keepOrder();
    note("order");
    QFile at(file("at"));
    if (at.open(QIODevice::ReadOnly)) {
        const QByteArray line = at.readAll();
        const double done = line.left(line.indexOf(' ')).toDouble();
        if (done > 0) {
            if (!taken) {
                startSeconds = clock.elapsed() / 1000.;
                takenAt = done;
            }
            taken = true;
            told = std::max(told, done);
            const QString words = QString::fromUtf8(line.mid(line.indexOf(' ') + 1)).trimmed();
            if (!words.isEmpty() && words != message) {
                message = words;
                shownProgress = -1;
            }
        }
    }
    // The letters land first, however fast the game is.
    if (!ready && clock.elapsed() > 1700 && has("drawn")) {
        if (!taken)     // a game that drew no loading screen of its own
            startSeconds = clock.elapsed() / 1000.;
        wholeSeconds = clock.elapsed() / 1000.;
        ready = taken = true;
        told = 1;
    }
}

// Linux and the Mac: the window manager decides where the game's window is, and in a tiling one how large. This goes where it is; over one of
// another size the game's own loading screen takes over as soon as there is one. A full-screen game starts small and grows later.
void LaunchShow::follow(const QRect& inside) {
    if (inside.isEmpty() || game.size() == (QSizeF(QGuiApplication::primaryScreen()->size()) * dpr).toSize())
        return;
    if (inside.size() != game.size()) {
        if (taken)
            leave();
        return;
    }
    const QPointF mine = QPointF(mapToGlobal(QPoint())) * dpr + game.topLeft();
    if (inside.topLeft() != mine.toPoint())
        move(pos() + ((inside.topLeft() - mine) / dpr).toPoint());
}

// Above the game while the player waits for it, below whatever they switched to.
void LaunchShow::keepOrder() {
#ifdef Q_OS_WIN
    if (!gameWindow)
        return;
    const HWND self = HWND(winId()), front = GetForegroundWindow();
    DWORD owner = 0;
    if (front)
        GetWindowThreadProcessId(front, &owner);
    if (!front || owner == GetCurrentProcessId() || owner == DWORD(gamePid)) {
        elsewhere.invalidate();
        SetWindowPos(self, HWND_TOPMOST, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
        return;
    }
    // The game swaps its window for a full-screen one, which can put another in front for a moment.
    if (!elsewhere.isValid())
        elsewhere.start();
    if (elsewhere.elapsed() > 300 && GetWindowLongW(self, GWL_EXSTYLE) & WS_EX_TOPMOST)
        SetWindowPos(self, front, 0, 0, 0, 0, SWP_NOMOVE | SWP_NOSIZE | SWP_NOACTIVATE);
#else
    if (!gameWindow || layered || leaving.isValid())
        return;
    const qint64 front = GameWindow::activePid();
    if (front == 0 || front == gamePid || front == QCoreApplication::applicationPid()) {
        elsewhere.invalidate();
        if (!isVisible()) {
            show();
#ifdef Q_OS_MACOS
            MacDesktop::coverEverything(this);
#endif
        }
        raise();
        return;
    }
    // Nothing goes below a window the window manager does not know, or one above everything as on the Mac, so it is gone while the player does something else.
    if (!elsewhere.isValid())
        elsewhere.start();
    if (elsewhere.elapsed() > 300 && isVisible())
        hide();
#endif
}

// ---- Drawing, in real pixels ----

void LaunchShow::paintEvent(QPaintEvent* event) {
    QPainter painter(this);
    painter.scale(1 / dpr, 1 / dpr);
    if (layered) {
        painter.setCompositionMode(QPainter::CompositionMode_Clear);
        painter.fillRect(QRectF(0, 0, width() * dpr, height() * dpr), Qt::transparent);
        painter.setCompositionMode(QPainter::CompositionMode_SourceOver);
        painter.setClipRect(shape);
    }
    const double t = clock.isValid() ? clock.elapsed() : 0;
    if (art.home.isNull() && (t > 100 || pending.wait_for(std::chrono::seconds(0)) == std::future_status::ready)) {
        art = pending.get();
        world = art.loading;
    }
    paintLauncher(painter, t);
    if (!art.home.isNull() && t > (icon ? 60 : 150)) {
        QRegion dirty;
        for (const QRect& r : event->region())
            dirty += QRectF(r.x() * dpr, r.y() * dpr, r.width() * dpr, r.height() * dpr).toAlignedRect().translated(-game.topLeft());
        paintWorld(painter, t, dirty);
        paintLoading(painter, t);
    }
    paintBlocks(painter, t);
    if (layered && solid < 1) {
        painter.setCompositionMode(QPainter::CompositionMode_DestinationIn);
        painter.fillRect(shape, QColor(0, 0, 0, qRound(255 * solid)));
    }
}

// The launcher's own rows fade out from the bottom up while its window grows. The picture in its header
// grows down over them and with the window, so it ends as the menu's.
void LaunchShow::paintLauncher(QPainter& painter, double t) {
    if (t > kSceneGone)
        return;
    const QImage& picture = art.home.isNull() ? origin.scene : flies() ? art.loading : art.home;
    painter.setRenderHint(QPainter::SmoothPixmapTransform);
    if (icon) {
        painter.fillRect(shape, QColor(0x25, 0x25, 0x26));
        if (!picture.isNull())
            WindowFrame::paintScene(painter, picture, shape, 0, 0);
        return;
    }
    const float k = float(from.width() / origin.frame.width());
    const QRectF frame = from;
    if (!origin.scene.isNull()) {
        const double down = inOut(t, 170, calm ? 1 : 520), high = WindowFrame::kSceneHeight * k + frame.y() - shape.y();
        // The soft edge leaves at the bottom as the picture fills the window.
        const double fade = WindowFrame::kSceneFade * k * (1 - down * down * down);
        painter.fillRect(shape, QColor(0x34, 0x34, 0x35));
        WindowFrame::paintScene(painter, picture, QRectF(shape.x(), shape.y(), shape.width(), mixed(high, shape.height(), down)), fade, 1 - out(t, 110, 300));
    } else {
        painter.fillRect(shape, QColor(0x34, 0x34, 0x35));
        painter.fillRect(QRectF(shape.x(), shape.y(), shape.width(), frame.y() + 160 * k - shape.y()), QColor(0x25, 0x25, 0x26));
    }
    if (origin.panel.isNull() || t > 330)
        return;
    const double pixels = origin.panel.width() / frame.width();
    const float bands[][2] = {{280, float(frame.height() / k)}, {198, 280}, {0, 100}};
    for (int i = 0; i < 3; ++i) {
        const double gone = out(t, 110 + i * 40, 200), down = calm ? 0 : 14 * gone * k;
        const QRectF band(0, bands[i][0] * k, frame.width(), (bands[i][1] - bands[i][0]) * k);
        painter.setOpacity(1 - gone);
        painter.drawImage(band.translated(frame.topLeft() + QPointF(0, down)), origin.panel,
                          QRectF(0, band.y() * pixels, origin.panel.width(), band.height() * pixels));
    }
    painter.setOpacity(1);
}

void LaunchShow::paintWorld(QPainter& painter, double t, const QRegion& dirty) {
    // Over a picture the loading screen fades in late, so the picture is seen growing.
    const bool plain = origin.scene.isNull() && !icon;
    const double solid = plain ? out(t, 150, 140) : 1, scene = plain ? out(t, 260, 420) : inOut(t, icon ? 200 : kSceneStays, calm ? 200 : kSceneGone - kSceneStays);
    {
        QPainter baked(&world);
        for (Tile& tile : tiles)
            if (!flies() && !tile.done && progress >= tile.start + .075f) {
                baked.drawImage(tile.rect.topLeft(), art.home, tile.rect);
                tile.done = true;
            }
    }
    if (scene < 1) {
        if (plain) {
            painter.setOpacity(solid);
            painter.fillRect(shape, QColor(0x25, 0x25, 0x26));
        }
        painter.setOpacity(solid * scene);
    }
    for (const QRect& r : dirty)
        painter.drawImage(r.translated(game.topLeft()), world, r);
    painter.setOpacity(1);
    painter.setRenderHint(QPainter::SmoothPixmapTransform);
    for (const Tile& tile : tiles) {
        const double a = clamp((progress - tile.start) / .075);
        if (flies() || tile.done || a <= 0)
            continue;
        const double e = LaunchShow::easeOut(a), scale = calm ? 1 : mixed(.8, 1, e);
        QRectF place(0, 0, tile.rect.width() * scale, tile.rect.height() * scale);
        place.moveCenter(QRectF(tile.rect).center() + game.topLeft());
        painter.setOpacity(e);
        painter.drawImage(place, art.home, QRectF(tile.rect));
    }
    painter.setOpacity(1);
}

// The same track, words and footer as Loading.java.
void LaunchShow::paintLoading(QPainter& painter, double t) {
    const float middle = game.x() + game.width() / 2.f, up = game.y() + game.height() / 2.f - 405 * s, left = middle - 290 * s;
    auto fill = [&](float x, float y, float w, float h, const QColor& color) { painter.fillRect(snapped(QRectF(x, y, w, h)), color); };
    const float track = float(out(t, icon ? 1000 : 760, 240));
    if (track > 0) {
        painter.setOpacity(track);
        fill(left, up + 471 * s, 580 * s, 28 * s, QColor(255, 255, 255, 0x20));
        fill(left, up + 469 * s, 580 * s, 28 * s, QColor(0x12, 0x12, 0x16));
        painter.setOpacity(1);
        const float size = 21 * s;
        const QString percent = QString::number(qRound(progress * 100)) + QLatin1Char('%');
        words(painter, message, size, left, up + 433.8f * s, track);
        words(painter, percent, size, left + 580 * s - wordsWidth(percent, size), up + 433.8f * s, track);
    }
    paintFooter(painter, t);
}

void LaunchShow::paintFooter(QPainter& painter, double t) {
    words(painter, QStringLiteral("Minecraft ") + gameVersion, 20 * s, game.x() + 32 * s, game.y() + game.height() - 57.5f * s, float(out(t, 800, 260)));
}

// One blue object throughout: the button (or icon), then the bar.
void LaunchShow::paintBlocks(QPainter& painter, double t) {
    const float middle = game.x() + game.width() / 2.f, up = game.y() + game.height() / 2.f - 405 * s;
    const QRectF bar(middle - 285 * s, up + 474 * s, std::max(16. * s, 570. * s * progress), 15 * s);
    const float k = icon ? float(from.width() / 48) : float(button.width() / 322);
    const double grown = inOut(t, icon ? 760 : 330, calm ? 1 : icon ? 460 : 620);
    QRectF face = icon ? QRectF(from.x(), from.y(), 48 * k, 45 * k) : QRectF(button.x(), button.y(), button.width(), button.height() - 6 * k);
    float edge = icon ? 3 * k : 6 * k;
    const QRectF small = face, large(middle - 76.5 * s, up + 328.5 * s, 153 * s, 142.2 * s);
    if (icon) {
        const double big = inOut(t, 60, calm ? 1 : 540);
        face = mixed(small, large, big);
        edge = float(mixed(edge, 10.8 * s, big));
    }
    if (!icon && grown <= 0)
        AtwTheme::paintSurface(painter, face, AtwTheme::launchSurface(), edge);
    else
        raised(painter, mixed(face, bar, grown), float(mixed(edge, 3 * s, grown)), float(mixed(7 * k, 5 * s, grown)),
               float(mixed(4 * k, 2 * s, grown)), float(mixed(.30, .26, grown)), 1);
    // The version named along the bottom of the button goes first, before the button changes its shape.
    if (!icon && t < 240 && !origin.strip.isNull()) {
        const double height = origin.strip.height() * face.width() / origin.strip.width();
        painter.setOpacity(1 - out(t, 40, 200));
        painter.drawImage(QRectF(face.x(), face.bottom() - height, face.width(), height), origin.strip);
        painter.setOpacity(1);
    }

    const double start = icon ? 620 : 150;
    if (icon && t < start) {
        const double scale = face.width() / small.width();
        for (int pass = 0; pass < 2; ++pass)
            for (const Block& b : source) {
                const QRectF square(face.x() + (b.x - small.x()) * scale, face.y() + (b.y - small.y()) * scale, b.c * scale,
                                    b.c * scale + (pass ? 0 : 1.5 * k * scale));
                painter.fillRect(snapped(square), pass ? kPlain : kPlainEdge);
            }
        return;
    }
    const double landed = calm ? out(t, start + 1, 200) : out(t, start + 8 * 46 + 70 + 470, 140);
    if (landed < 1) {
        const double scale = icon ? large.width() / small.width() : 1;
        paintFlying(painter, icon ? large : small, small, scale, k, s, [&](int i) {
            return calm ? (t > start ? 1 : 0) : inOut(t, start + target[i].letter * 46 + moves[i].delay, 470);
        });
    }
    if (landed > 0 && !art.title.isNull()) {
        paintTitle(painter, landed);
    }
}

void LaunchShow::paintTitle(QPainter& painter, double opacity) {
    const float middle = game.x() + game.width() / 2.f, up = game.y() + game.height() / 2.f - 405 * s;
    painter.setOpacity(opacity);
    painter.drawImage(QPointF(std::round(middle - std::round(400 * s) / 2) - art.margin, std::round(up + 307 * s) - art.margin), art.title);
    painter.setOpacity(1);
}

// What the button has become once the letters have left it.
void LaunchShow::paintBar(QPainter& painter, double) {
    const float middle = game.x() + game.width() / 2.f, up = game.y() + game.height() / 2.f - 405 * s;
    raised(painter, QRectF(middle - 285 * s, up + 474 * s, std::max(16. * s, 570. * s * progress), 15 * s), 3 * s, 5 * s, 2 * s, .26f, 1);
}

// Every square of the title somewhere between the start artwork (0) and its place (1).
void LaunchShow::paintFlying(QPainter& painter, const QRectF& base, const QRectF& small, double scale, float k, float s,
                             const std::function<double(int)>& along) {
    struct Flying { QRectF square; float depth, line; QColor face, edge, lit; float shine; };
    QVector<Flying> flying;
    flying.reserve(target.size());
    const int cell = int(target.first().c), depth = qRound(cell * 2.25f), line = std::max(1, qRound(cell / 2.f));
    for (int i = 0; i < target.size(); ++i) {
        const Block& to = target[i];
        const Block& a = source[moves[i].from];
        const double go = along(i);
        const double x = base.x() + (a.x - small.x()) * scale, y = base.y() + (a.y - small.y()) * scale;
        const double arc = calm ? 0 : moves[i].height * std::sin(3.14159265 * go), size = mixed(a.c * scale, to.c, go), late = clamp((go - .7) / .3);
        const Inks colors = ink(to.ink == 'a', (to.row + .5) / kRows);
        flying.append({QRectF(mixed(x, to.x, go), mixed(y, to.y, go) - arc, size + .2, size + .2), float(mixed(6 * k, depth, late)),
                       float(line * late), AtwTheme::mix(kPlain, colors.face, clamp(go * 1.2)), AtwTheme::mix(kPlainEdge, colors.edge, late),
                       colors.lit, to.top ? float(late) : 0});
    }
    Q_UNUSED(s);
    for (const Flying& f : flying)
        if (f.line > .3f)
            painter.fillRect(snapped(f.square.adjusted(-f.line, -f.line, f.line, f.depth + f.line)), kOutline);
    for (const Flying& f : flying)
        painter.fillRect(snapped(f.square.adjusted(0, 0, 0, f.depth)), f.edge);
    for (const Flying& f : flying) {
        painter.fillRect(snapped(f.square), f.face);
        if (f.shine > 0) {
            QRect top = snapped(f.square);
            top.setHeight(line);
            painter.fillRect(top, AtwTheme::mix(f.face, f.lit, f.shine));
        }
    }
}

// Type.java's snapping: whole steps of the 8 per em the face is drawn on, when close.
static float typeSize(float wanted) {
    const float whole = std::max(1.f, std::round(wanted / 8)) * 8;
    return std::abs(whole - wanted) / wanted <= .035f ? whole : std::round(wanted * 4) / 4;
}

// Outlines from a large size, because the font engine rounds small ones to whole pixels.
static QPainterPath outline(const QString& text) {
    QPainterPath path;
    path.setFillRule(Qt::WindingFill);
    path.addText(0, 0, AtwTheme::font(800), text);
    return path;
}

float LaunchShow::wordsWidth(const QString& text, float size) const {
    return float(QFontMetricsF(AtwTheme::font(800)).horizontalAdvance(text) * typeSize(size) / 800);
}

void LaunchShow::words(QPainter& painter, const QString& text, float wanted, float x, float y, float opacity) const {
    if (opacity <= 0)
        return;
    const float size = typeSize(wanted);
    const QPainterPath path = outline(text);
    painter.save();
    painter.setRenderHint(QPainter::Antialiasing);
    painter.setOpacity(opacity);
    painter.translate(std::round(x), std::round(y) + std::round(size * .75f));
    for (int pass = 0; pass < 2; ++pass) {
        painter.save();
        painter.translate(0, pass ? 0 : std::max(1.f, std::round(3 * s)));
        painter.scale(size / 800, size / 800);
        painter.fillPath(path, pass ? QColor(Qt::white) : QColor(0x17, 0x17, 0x21, 0xCC));
        painter.restore();
    }
    painter.restore();
}

// Surface.java's raised face: three-stop gradient, soft inner glow and a hard edge below.
void LaunchShow::raised(QPainter& painter, QRectF face, float edge, float blur, float spread, float glow, float opacity) const {
    const QRect r = snapped(face);
    if (r.width() < 1 || r.height() < 1)
        return;
    const AtwTheme::AccentPreset& a = AtwTheme::accent();
    const QColor top(a.top), middle(a.middle), bottom(a.bottom);
    const QColor shine = a.id == QLatin1String("blue") ? QColor(0xCE, 0xDF, 0xFF) : AtwTheme::mix(top, Qt::white, .6);
    const float deviation = std::max(.5f, blur / 2);
    QVector<float> across(r.width());
    for (int x = 0; x < r.width(); ++x)
        across[x] = coverage(x + .5f, spread, r.width() - spread, deviation);
    QImage image(r.size(), QImage::Format_RGB32);
    for (int y = 0; y < r.height(); ++y) {
        const float at = (y + .5f) / r.height(), down = coverage(y + .5f, spread, r.height() - spread, deviation);
        const QColor base = at < .543269f ? AtwTheme::mix(top, middle, at / .543269) : AtwTheme::mix(middle, bottom, (at - .543269) / .456731);
        QRgb* line = reinterpret_cast<QRgb*>(image.scanLine(y));
        const int red = base.red(), green = base.green(), blue = base.blue();
        for (int x = 0; x < r.width(); ++x) {
            const float g = glow * (1 - across[x] * down);
            line[x] = qRgb(int(red + (shine.red() - red) * g + .5f), int(green + (shine.green() - green) * g + .5f), int(blue + (shine.blue() - blue) * g + .5f));
        }
    }
    painter.setOpacity(opacity);
    painter.fillRect(r.x(), r.bottom() + 1, r.width(), std::max(1, qRound(edge)), QColor(a.edge));
    painter.drawImage(r.topLeft(), image);
    painter.setOpacity(1);
}
