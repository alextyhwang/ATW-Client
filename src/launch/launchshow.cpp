//
// The launcher turning into the game. See launchshow.h.
//

#include "launchshow.h"

#include <QCloseEvent>
#include <QCursor>
#include <QDir>
#include <QFile>
#include <QGuiApplication>
#include <QHash>
#include <QJsonDocument>
#include <QJsonObject>
#include <QKeyEvent>
#include <QPainter>
#include <QPainterPath>
#include <QLinearGradient>
#include <QScreen>
#include <QTimer>
#include <QVersionNumber>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <condition_variable>
#include <mutex>
#include <thread>
#include <utility>

#include "config/accentsetting.h"
#include "config/config.h"
#include "core/versions/gameversions.h"
#include "gui/style/accent.h"
#include "gui/style/atwtheme.h"
#include "gui/widgets/windowframe.h"
#include "launch/offlinelauncher.h"
#include "launch/preparation.h"
#include "core/look/scenes.h"
#include "util/fs.h"
#include "util/gamewindow.h"
#include "util/linuxdesktop.h"
#include "util/macdesktop.h"
#include "util/uisounds.h"

#ifdef Q_OS_WIN
#include <windows.h>
#else
#include <cerrno>
#include <csignal>
#endif

namespace {
const char* const kFiles[] = {"pid", "stop", "go", "progress", "at", "drawn", "gone", "quit", "over", "doing", "why", "line", "film", "online", "join", "joining", "space", "front"};

// ---- Motion. Times are milliseconds, curves the ones in docs/MOTION.md. ----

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
    // The numbers of a version.
    static const char* numbers[][10] = {
        {"#######", "#######", "###.###", "###.###", "###.###", "###.###", "###.###", "###.###", "#######", "#######"},
        {"####", "####", ".###", ".###", ".###", ".###", ".###", ".###", ".###", ".###"},
        {"#######", "#######", "....###", "....###", "#######", "#######", "###....", "###....", "#######", "#######"},
        {"#######", "#######", "....###", "....###", ".######", ".######", "....###", "....###", "#######", "#######"},
        {"###.###", "###.###", "###.###", "###.###", "#######", "#######", "....###", "....###", "....###", "....###"},
        {"#######", "#######", "###....", "###....", "#######", "#######", "....###", "....###", "#######", "#######"},
        {"#######", "#######", "###....", "###....", "#######", "#######", "###.###", "###.###", "#######", "#######"},
        {"#######", "#######", "....###", "....###", "....###", "....###", "....###", "....###", "....###", "....###"},
        {"#######", "#######", "###.###", "###.###", "#######", "#######", "###.###", "###.###", "#######", "#######"},
        {"#######", "#######", "###.###", "###.###", "#######", "#######", "....###", "....###", "#######", "#######"}};
    static const char* v[] = {".......", ".......", ".......", "###.###", "###.###", "###.###", "###.###", ".#####.", ".#####.", "..###.."};   // of "v10"
    static const char* dot[] = {"...", "...", "...", "...", "...", "...", "...", "###", "###", "###"};
    if (c >= '0' && c <= '9')
        return numbers[c - '0'];
    if (c == '.')
        return dot;
    switch (c) {
    case 'A': return A; case 'T': return T; case 'W': return W; case 'C': return C; case 'L': return L;
    case 'I': return I; case 'E': return E; case 'N': return N; case 'U': return U; case 'v': return v; default: return H;
    }
}

constexpr int kSquares = 61;    // of "ATW CLIENT"

// The one spacing of the mark, as in Wordmark.java, in GUI pixels for a square of this many: it is only ever scaled as a whole.
int markGap(int square) { return qRound(square * 4 / 3.f); }
int markWord(int square) { return qRound(square * 14 / 3.f); }
int markWidth(int square) { return kSquares * square + 7 * markGap(square) + markWord(square); }
int markDepth(int square) { return qRound(square * 2.25f); }
int markLine(int square) { return std::max(1, qRound(square / 2.f)); }

// How large the game's pages are, and where its loading screen has its parts, in design pixels: Room.java has the same numbers.
constexpr int kLeast = 2, kMost = 12, kMark = 3, kLetters = 16;
constexpr float kName = 307, kWords = 439, kTrack = 469, kTrackWide = 580, kBarHigh = 16;

const QColor kOutline(0x15, 0x16, 0x1D), kWhiteEdge(0x6B, 0x73, 0x84), kPlain(0xE7, 0xED, 0xF9), kPlainEdge(0x32, 0x32, 0x3A);

QColor shade(double down, const QColor& top, const QColor& middle, const QColor& bottom) {
    return down < .55 ? AtwTheme::mix(top, middle, down / .55) : AtwTheme::mix(middle, bottom, (down - .55) / .45);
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
constexpr double kLanded = 1450;       // all letters and the bar are at their places
constexpr double kSceneStays = 520, kSceneGone = 1080;
// How long the game's window has to keep another size than ours.
constexpr int kSettled = 700;
// The words. They fade out and in, nothing takes their place before they could be read, and a short start sees one line all the time.
constexpr int kGoes = 160, kComes = 240, kRead = 2500, kTurnsOver = 12000;
// No new line when the menu comes in fewer seconds than that.
constexpr double kNoMore = 6;
// What takes longer than that is explained, without and with earlier starts to compare with: so many seconds, and so many times as long as usual.
constexpr double kLongStart = 25, kSlowStart = 15, kSlower = 1.8;
// A reason that stays gets a line about ATW below it.
constexpr int kStays = 4000;
// The bar: from when it fills, how it gets faster towards its end, what the camera still needs once the menu is there, and what a version may take that is prepared now.
constexpr double kBarStarts = 1000, kFaster = .8, kLands = 2, kPreparing = 60;
// How long the way from the menu into the world may take, unseen.
constexpr int kJoinLimit = 20000, kWorldFade = 400;
// How long the game may take to answer a yes when its menu is there. It looks at least ten times a second.
constexpr int kAnswer = 1000;
#ifdef Q_OS_MACOS
// How long the game may take to get its icon in the Dock. It looks every 50 ms.
constexpr int kIcon = 160;
// How long it may take to fill the screen once it has the keyboard.
constexpr int kFills = 2500;
#endif
// A film that arrives by itself needs at most four seconds. The squares over a film that could not go on.
constexpr double kFilmStuck = 5.5, kSquaresAlone = 900;
const char* const kOffer = "Press Space to join Hypixel", * const kWillJoin = "Will join Hypixel", * const kCancel = "Space to cancel", * const kJoining = "Joining Hypixel";

double number(const char* name) {
    QFile file(LaunchShow::file(name));
    return file.open(QIODevice::ReadOnly) ? file.readAll().trimmed().toDouble() : 0;
}

// Whether that program still runs.
bool runs(qint64 pid) {
#ifdef Q_OS_WIN
    const HANDLE process = OpenProcess(SYNCHRONIZE, FALSE, DWORD(pid));
    const bool running = process && WaitForSingleObject(process, 0) == WAIT_TIMEOUT;
    if (process)
        CloseHandle(process);
    return running;
#else
    return pid > 0 && (::kill(pid_t(pid), 0) == 0 || errno == EPERM);
#endif
}

// Space is down, whichever window has the keyboard. The Mac says that to nobody; there the game counts (Show.listen). Elsewhere it reads its keys only between two steps of its loading, sometimes seconds apart.
bool spaceHeld() {
#ifdef ATW_TESTING
    if (qEnvironmentVariableIsSet("ATW_TEST_SPACE"))
        return QFile::exists(qEnvironmentVariable("ATW_TEST_SPACE"));
#endif
#ifdef Q_OS_WIN
    return GetAsyncKeyState(VK_SPACE) < 0;
#elif defined(Q_OS_LINUX)
    return GameWindow::spaceDown();
#else
    return false;
#endif
}

// The game has the keyboard, so this window hears of no key.
bool gameInFront(qint64 pid) {
#ifdef ATW_TESTING
    if (qEnvironmentVariableIsSet("ATW_TEST_SPACE")) {
        QFile where(qEnvironmentVariable("ATW_TEST_SPACE"));
        return where.open(QIODevice::ReadOnly) && where.readAll() == "game";
    }
#endif
    if (!pid)
        return false;
#ifdef Q_OS_WIN
    DWORD owner = 0;
    GetWindowThreadProcessId(GetForegroundWindow(), &owner);
    return owner == DWORD(pid);
#else
#ifdef Q_OS_LINUX
    // The window of 1.8.9 does not say its process.
    const quintptr window = GameWindow::active();
    return window && window == GameWindow::find(pid);
#else
    return GameWindow::activePid() == pid;
#endif
#endif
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

// The files the three programs leave for each other, read and written beside the window's thread: a virus scanner or a busy disk can hold
// one for half a second, and the picture has to go on. On the Mac the list of all windows, which takes up to 30 ms, is asked for here too.
class LaunchShow::Desk {
public:
    struct Signs {
        qint64 pid = 0;
        bool stop = false, quit = false, drawn = false, online = false, joining = false;
        QByteArray at, seen;    // seen: what drawn says
        QString doing, why;
        int spaces = 0;
        quintptr window = 0;
        bool under = false;     // on the Mac: this window lies under the game's
        QRect area;
    };

    Desk() : worker([this]() { work(); }) {}
    ~Desk() {
        {
            std::lock_guard<std::mutex> lock(mutex);
            over = true;
        }
        wake.notify_one();
        worker.join();
    }
    Signs signs() {
        std::lock_guard<std::mutex> lock(mutex);
        return now;
    }
    // Only the last text of a file counts.
    void write(const QByteArray& name, const QByteArray& text) {
        std::lock_guard<std::mutex> lock(mutex);
        texts[name] = text;
    }
#ifdef Q_OS_MACOS
    std::atomic<quintptr> own{0};
#endif
    // For the next starts.
    void remember(bool joins) {
        std::lock_guard<std::mutex> lock(mutex);
        choice = joins ? 1 : 0;
    }

private:
    static QByteArray read(const char* name) {
        QFile in(file(name));
        return in.open(QIODevice::ReadOnly) ? in.readAll() : QByteArray();
    }
    void work() {
        std::unique_lock<std::mutex> lock(mutex);
        while (true) {
            const QHash<QByteArray, QByteArray> out = std::exchange(texts, {});
            const int chosen = std::exchange(choice, -1);
            const bool last = over;
            lock.unlock();
            for (auto text = out.begin(); text != out.end(); ++text)
                put(text.key().constData(), text.value());
            if (chosen >= 0)
                AccentSetting::saveJoinsHypixel(chosen);
            if (last)
                return;
            Signs next;
            next.pid = read("pid").trimmed().toLongLong();
            next.at = read("at");
            next.doing = QString::fromUtf8(read("doing"));
            next.why = QString::fromUtf8(read("why"));
            next.stop = has("stop");
            next.quit = has("quit");
            next.drawn = has("drawn");
            next.online = has("online");
            next.joining = has("joining");
            next.spaces = read("space").toInt();
            if (next.joining && next.drawn)
                next.seen = read("drawn").trimmed();
#ifdef Q_OS_MACOS
            if (!GameWindow::shown(window)) {
                const quintptr other = next.pid ? GameWindow::find(next.pid) : 0;
                window = other || !GameWindow::exists(window) ? other : window;
            }
            next.window = window;
            next.area = window ? GameWindow::area(window) : QRect();
            next.under = window && own && MacDesktop::above(window, own);
#endif
            lock.lock();
            now = next;
            wake.wait_for(lock, std::chrono::milliseconds(30), [this]() { return over; });
        }
    }

    std::mutex mutex;
    std::condition_variable wake;
    bool over = false;
    Signs now;
    QHash<QByteArray, QByteArray> texts;
    int choice = -1;        // to be saved: 1 or 0
#ifdef Q_OS_MACOS
    quintptr window = 0;
#endif
    std::thread worker;     // last: it uses the others
};

// Java loads thousands of classes on every core meanwhile. The picture needs little of one, but at once, or it stands still and Windows
// counts its window as not responding. The Mac gives a program's first thread that by itself, and Linux does not let anybody ask.
static void firstInLine(bool on) {
#ifdef Q_OS_WIN
    SetThreadPriority(GetCurrentThread(), on ? THREAD_PRIORITY_HIGHEST : THREAD_PRIORITY_NORMAL);
#else
    Q_UNUSED(on)
#endif
}

LaunchShow::~LaunchShow() {
    firstInLine(false);
#ifdef Q_OS_MACOS
    MacDesktop::stayAwake(false);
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
#ifdef ATW_TESTING
    if (qEnvironmentVariableIsSet("ATW_TEST_CALM"))
        return true;
#endif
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

// The file that says how long this version took last time.
static QByteArray secondsFile(const QString& gameVersion) {
    return gameVersion == QLatin1String(GameVersions::kClassic) ? QByteArray("seconds") : "seconds-" + gameVersion.toLatin1();
}

bool LaunchShow::neverStarted(const QString& gameVersion) { return !has(secondsFile(gameVersion)); }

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
#ifdef Q_OS_WIN
    // LWJGL 2 puts the corner of the window's frame where the picture's would be, so the picture lies that much lower. The newer ones center the picture.
    if (config.gameVersion == QLatin1String(GameVersions::kClassic)) {
        using ForDpi = BOOL(WINAPI*)(LPRECT, DWORD, BOOL, DWORD, UINT);
        const auto forDpi = reinterpret_cast<ForDpi>(reinterpret_cast<void*>(GetProcAddress(GetModuleHandleW(L"user32.dll"), "AdjustWindowRectExForDpi")));
        const qreal dpr = screen->devicePixelRatio();
        RECT frame{0, 0, 0, 0};
        if (forDpi && forDpi(&frame, WS_OVERLAPPEDWINDOW, FALSE, 0, UINT(qRound(96 * dpr))))
            area.translate((QPointF(-frame.left, -frame.top) / dpr).toPoint());
    }
#endif
    return area;
}

LaunchShow::Origin LaunchShow::iconAtPointer() {
    QRect icon(0, 0, 48, 48);
    icon.moveCenter(QCursor::pos());
    return {icon, QRect(), QImage()};
}

LaunchShow::LaunchShow(const QRect& wanted, const Origin& start, const QString& gameVersion, QWidget* parent)
    : QWidget(parent), origin(start), gameVersion(gameVersion),
      seconds(secondsFile(gameVersion)), guess(FilmPlan::guess(gameVersion)) {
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
#ifdef Q_OS_MACOS
    s = cell(game.width(), game.height(), float(dpr)) / 2.f;
#else
    s = cell(game.width(), game.height(), 1) / 2.f;     // the game's window is told its size in pixels here
#endif
    // A version that was prepared after its download starts as fast the first time.
    longStart = !has(seconds) && gameVersion != QLatin1String(GameVersions::kClassic) && Preparation::wanted(GameVersions::find(gameVersion));
    // Beside the window's thread, like all files. The words are not seen before the bar is.
    coming = std::async(std::launch::async, [gameVersion]() {
        QFile before(file("lines"));
        return StartLines::Turn(StartLines::of(gameVersion, FS::getPackageRoot()), before.open(QIODevice::ReadOnly) ? before.readAll() : QByteArray());
    });
    joinUsual = has("joined-" + gameVersion.toLatin1()) ? clamp(number("joined-" + gameVersion.toLatin1()), .5, 15) : joinUsual;
    joinedLast = gameVersion == QLatin1String(GameVersions::kClassic) && AccentSetting::joinsHypixel();
    if (!calm && !layered)
        route = FilmPlan::of(gameVersion);

    const QSize size = game.size();
    const int unit = int(2 * s);
    const QString begin_ = route.valid() ? route.cover() : QString();
    AtwTheme::accent();
    pending = std::async(std::launch::async, [gameVersion, begin_, size, unit]() { return paintArt(gameVersion, begin_, size, unit); });
    plan();
#ifdef Q_OS_WIN
    // Qt would add the program's own name to the title.
    SetWindowTextW(HWND(winId()), L"ATW Client");
#endif
    desk = std::make_unique<Desk>();
    timer = new QTimer(this);
    timer->setTimerType(Qt::PreciseTimer);
    connect(timer, &QTimer::timeout, this, &LaunchShow::step);
}

LaunchShow::Inks LaunchShow::ink(bool accented, double down) {
    if (!accented)
        return {shade(down, QColor(0xFF, 0xFF, 0xFF), QColor(0xF1, 0xF4, 0xFA), QColor(0xC6, 0xCE, 0xDD)), kWhiteEdge, Qt::white};
    const AtwTheme::AccentPreset& a = AtwTheme::accent();
    const QColor top(a.top), middle(a.middle);
    return {shade(down, AtwTheme::mix(top, Qt::white, .17), AtwTheme::mix(top, middle, .45), middle), QColor(a.bottom),
            AtwTheme::mix(top, Qt::white, .6)};
}

float LaunchShow::across(const char* text, float cell, float gap, float word) {
    float x = 0;
    for (const char* c = text; *c; ++c)
        x += *c == ' ' ? word - gap : qstrlen(letter(*c)[0]) * cell + gap;
    return x - gap;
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

// As Wordmark.java places it.
QVector<LaunchShow::Block> LaunchShow::title(float centerX, float top, int square, int unit) {
    return lay("ATW CLIENT", std::round(centerX - markWidth(square) * unit / 2.f), std::round(top), square * unit, markGap(square) * unit, markWord(square) * unit);
}

int LaunchShow::markFor(float width) {
    int square = 1;
    while (markWidth(square + 1) <= width)
        ++square;
    return square;
}

// Real pixels for one GUI pixel, as Room.cell has it: few sizes, and on a screen with more pixels for a point two points where that leaves enough room.
int LaunchShow::cell(int wide, int tall, float scale) {
    const int calm = std::max(kLeast, std::min(kMost, std::min(wide / 600, tall / 333)));
    for (int cell = std::min(kMost, qRound(kLeast * scale)); cell > calm; --cell)
        if (wide >= cell * 540 && tall >= cell * 320)
            return cell;
    return calm;
}

LaunchShow::Art LaunchShow::paintArt(const QString& gameVersion, const QString& start, QSize size, int unit) {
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

    art.title = wordmark(kMark, unit, unit / 2.f, art.margin);
    return art;
}

// As Wordmark.java bakes it.
QImage LaunchShow::wordmark(int square, int unit, float s, int& margin) {
    margin = int(std::ceil(30 * s));
    const int cell = square * unit, width = markWidth(square) * unit;
    const int depth = markDepth(square) * unit, line = markLine(square) * unit, tall = kRows * cell;
    const QVector<Block> blocks = title(margin + width / 2.f, margin, square, unit);
    const QSize box(width + 2 * margin, tall + depth + 2 * margin);
    QImage shadow(box, QImage::Format_ARGB32_Premultiplied);
    shadow.fill(Qt::transparent);
    auto place = [](const Block& b, int c) { return QRect(qRound(b.x), qRound(b.y), c, c); };
    {
        QPainter painter(&shadow);
        for (const Block& b : blocks)
            painter.fillRect(place(b, cell).adjusted(0, 0, 0, depth), QColor(0x0C, 0x0D, 0x18));
    }
    // Three box passes stand in for the game's Gaussian with a deviation of 9 design pixels.
    shadow = AtwTheme::blurred(shadow, std::max(1, qRound(9 * s)));
    QImage picture(box, QImage::Format_ARGB32_Premultiplied);
    picture.fill(Qt::transparent);
    QPainter painter(&picture);
    painter.setOpacity(.6);
    painter.drawImage(0, qRound(4 * s), shadow);
    painter.setOpacity(1);
    for (const Block& b : blocks)
        painter.fillRect(place(b, cell).adjusted(-line, -line, line, depth + line), kOutline);
    for (const Block& b : blocks)
        painter.fillRect(place(b, cell).adjusted(0, 0, 0, depth), ink(b.ink == 'a', 0).edge);
    for (const Block& b : blocks) {
        const QRect face = place(b, cell);
        for (int y = 0; y < cell; ++y)
            painter.fillRect(face.x(), face.y() + y, cell, 1, ink(b.ink == 'a', (b.row * cell + y) / unit * unit / double(tall - unit)).face);
        if (b.top)
            painter.fillRect(face.x(), face.y(), cell, line, ink(b.ink == 'a', 0).lit);
    }
    painter.end();
    return picture;
}

// Which square of the start becomes which square of the title. Letters both share keep
// theirs; the rest is built from the squares left over.
void LaunchShow::plan() {
    const float middle = this->middle(), up = center();
    target = title(middle, up + (kName - 405) * s, kMark, int(2 * s));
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
    firstInLine(true);
#ifdef Q_OS_MACOS
    MacDesktop::stayAwake(true);
#endif
    clock.start();
    lastWatch.start();
    shape = snapped(from);
    cut();
    // Layered from the start: switching it on for the fade could flash.
    if (!layered)
        setWindowOpacity(254 / 255.);
    appear();
    raise();
    activateWindow();
    timer->start(4);
}

bool LaunchShow::fills() const { return game.size() == (QSizeF(QGuiApplication::primaryScreen()->size()) * dpr).toSize(); }

void LaunchShow::appear() {
#ifdef Q_OS_MACOS
    // Before it is shown: macOS lets a window grow into its place otherwise. And after, because Qt may set a level of its own.
    MacDesktop::ordinary(this, fills());
    // As the game's window has them, or all colors change where the menu takes over: since 26.2 Minecraft asks for sRGB, before that it takes the screen's.
    if (QVersionNumber::fromString(gameVersion) >= QVersionNumber(26, 2))
        MacDesktop::standardColors(this);
#endif
    layered ? showFullScreen() : show();
#ifdef Q_OS_MACOS
    MacDesktop::ordinary(this, fills());
    desk->own = MacDesktop::number(this);
#endif
}

// ---- The words ----

double LaunchShow::Words::seen() const {
    if (!since.isValid())
        return 0;
    return goes ? 1 - out(since.elapsed(), 0, kGoes) : out(since.elapsed(), 0, kComes);
}

bool LaunchShow::Words::moves() const { return since.isValid() && (goes || since.elapsed() < kComes + 40); }

void LaunchShow::Words::say(const QString& words, bool atOnce) {
    if (words == (goes ? next : text))
        return;
    if (goes) {
        next = words;
    } else if (atOnce || text.isEmpty()) {
        text = words;
        if (!since.isValid() || !atOnce)
            since.start();
    } else {
        next = words;
        goes = true;
        since.start();
    }
}

void LaunchShow::Words::step() {
    if (!goes || since.elapsed() < kGoes)
        return;
    text = next;
    goes = false;
    since.start();
}

// One that this window has room for.
QString LaunchShow::nextLine() {
    for (int i = 0; i < 30; ++i) {
        line = turn.next();
        if (wordsWidth(line.text, typeSize()) <= trackWide() * s)
            return line.text;
    }
    line = {};
    return {};
}

// Above the bar stands one line about ATW, or why this start takes long. In a long one there is something to read below it as well, where 1.8.9 offers Hypixel.
void LaunchShow::speak() {
    if (coming.valid() && coming.wait_for(std::chrono::seconds(0)) == std::future_status::ready) {
        turn = coming.get();
        nextLine();
    }
    above.step();
    below.step();
    const double t = clock.elapsed();
    // Long enough on the screen to be read: the next starts have others first.
    const Words& place = line.text == above.text ? above : below;
    if (!line.id.isEmpty() && place.text == line.text && !place.goes && place.since.elapsed() > kRead && t > kBarStarts + kRead)
        turn.shown(line.id);
    // The camera arrives now, and nothing else changes.
    if (ready || joining || coming.valid())
        return;
    if (!line.id.isEmpty() && place.text == line.text && !place.goes && place.since.elapsed() > kTurnsOver && toGo(t) > kNoMore)
        nextLine();
    const double usual = guess.usual();
    QString reason = why;
    if (reason.isEmpty() && longStart)
        reason = QLatin1String(StartLines::kFirst);
    if (reason.isEmpty() && usual > 0 ? t / 1000 > std::max(kSlowStart, kSlower * usual) : reason.isEmpty() && t / 1000 > kLongStart)
        reason = QLatin1String(usual > 0 ? StartLines::kSlow : StartLines::kLong);
    const QString first = reason.isEmpty() ? line.text : reason;
    if (first != (above.goes ? above.next : above.text)) {
        // The numbers of a download only count on.
        const bool counts = !reason.isEmpty() && !explained.isEmpty() && reason.section(QLatin1Char(','), 0, 0) == explained.section(QLatin1Char(','), 0, 0);
        if (counts || above.text.isEmpty() || t < kBarStarts || above.since.elapsed() > kRead) {
            above.say(first, counts || t < kBarStarts);
            if (!counts)
                reasoned.start();
            explained = reason;
            desk->write("line", first.toUtf8());
        }
    }
    const bool room = !explained.isEmpty() && !offered.isValid() && (longStart || reasoned.elapsed() > kStays) && t > kBarStarts + kStays / 2;
    if (const QString second = room ? line.text : QString(); below.since.isValid() || !second.isEmpty())
        below.say(second);
}

// Only the picture is there, not the rest of the window.
void LaunchShow::cut() {
#ifdef Q_OS_MACOS
    // A mask costs a pass of its own for every picture of the film.
    if (shape.contains(QRect(QPoint(), (QSizeF(size()) * dpr).toSize())))
        return clearMask();
#endif
    if (!layered)
        setMask(QRegion(QRect(int(std::floor(shape.x() / dpr)), int(std::floor(shape.y() / dpr)), int(std::ceil(shape.width() / dpr)), int(std::ceil(shape.height() / dpr)))));
}

void LaunchShow::leave() {
    if (leaving.isValid())
        return;
    if (flying && !landed)
        land();
    // Without this window nobody would know why a server comes instead of the menu.
    if (joins && !joining)
        desk->write("join", "0");
    // Only now: it waits for the disk, and until here the game has to hear of the next press at once.
    if (pressed && joins != joinedLast)
        desk->remember(joins);
    leaving.start();
    UiSounds::endLoading();
    note("sound");
    giveKeyboard();
}

void LaunchShow::giveKeyboard() {
#ifdef Q_OS_WIN
    // Let the game have the keyboard as soon as it can be seen.
    DWORD owner = 0;
    GetWindowThreadProcessId(GetForegroundWindow(), &owner);
    if (gameWindow && owner == GetCurrentProcessId())
        SetForegroundWindow(HWND(gameWindow));
    note("foreground");
#else
    const qint64 front = GameWindow::activePid();
    if (!gameWindow || (front != 0 && front != QCoreApplication::applicationPid()))
        return;
#ifdef Q_OS_MACOS
    if (handing.isValid())
        return;
    handing.start();                    // keepOrder goes on with it
    given = false;
    desk->write("front", {});
    MacDesktop::hold(this, true);
#else
    GameWindow::activate(gameWindow);
#endif
#endif
}

void LaunchShow::keyPressEvent(QKeyEvent* event) {
    if (event->key() == Qt::Key_Escape)
        leave();
    else if (event->key() == Qt::Key_Space && !event->isAutoRepeat())
        toggleJoin();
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
#ifdef Q_OS_MACOS
            // Left early, with Esc: the game may not have the keyboard yet.
            if (handing.isValid() && !given && GameWindow::activePid() == QCoreApplication::applicationPid())
                GameWindow::activate(gameWindow);
#endif
            timer->stop();
            hide();
            note("hide");
            put("gone");
            note("put gone");
            if (turn.changed())
                desk->write("lines", turn.save());
            if (arrived) {      // for the next start's guess; nobody waits for it now
                desk->write(seconds, QByteArray::number(startSeconds, 'f', 1));
                desk->write("whole-" + gameVersion.toLatin1(), QByteArray::number(wholeSeconds, 'f', 1));
                desk->write("start-" + gameVersion.toLatin1(), guess.save(wholeSeconds));
                if (joining)
                    desk->write("joined-" + gameVersion.toLatin1(), QByteArray::number(joinSeconds, 'f', 1));
            }
            if (tried) {
                desk->write("film", (noFilm.isEmpty() ? film.report() : noFilm).toUtf8() + QStringLiteral("; menu drawn at %1 s, seen from %2 s; moving from %6 s; held up for %3 ms at most, by %4, until %5 s")
                    .arg(wholeSeconds, 0, 'f', 2).arg((clock.elapsed() - leaving.elapsed()) / 1000., 0, 'f', 2).arg(qRound(stood)).arg(QLatin1String(stoodIn)).arg(stoodAt, 0, 'f', 2).arg(flyingSince / 1000, 0, 'f', 2).toUtf8());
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

    if (offers()) {
        // Down since before the game had the keyboard, it counted already. Who has it is for the system to say: Qt can take this window for the active one long after.
        const bool held = spaceHeld();
        if (held && !spaceDown && gameInFront(gamePid))
            toggleJoin();
        spaceDown = held;
    }

    const double passed = lastStep.isValid() ? lastStep.elapsed() : 0;
    lastStep.start();
    speak();
    if (above.moves() || below.moves())
        shownProgress = -1;
    if (!leaving.isValid()) {
        // The share of the wait that is over, as far as anybody can know: what is left of the bar goes over what is left of the time. So it never goes back, never stands still
        // at a step that says nothing, and is full when the picture gives way to the game. A little slower first and faster at the end, which feels shorter.
        const bool ends = ready && !flying;
        if (t > kBarStarts)
            progress = std::max(progress, std::min(.995, progress + (1 - progress) * (ends ? 1 - std::exp(-passed / 70.) : std::min(.5, kFaster * passed / 1000 / std::max(.12, toGo(t))))));
        if (ready && squares() > .99 && !awaitsGame() && (!flying || film.arrived() || clock.elapsed() / 1000. - readySeconds > kFilmStuck)) {
            progress = 1;
            desk->write("progress", "1");
            arrived = true;
            if (flies())
                world = art.home;
            update();
            leave();
            return;
        }
        // For the game, should it be seen before the end.
        if (progress - written > .01) {
            written = progress;
            desk->write("progress", QByteArray::number(progress, 'f', 4));
        }
    }
    if (flies()) {
        fly(t);
        note("fly");
    } else {
        if (tried && !landed) {     // today's squares instead, also when it ends in the middle
            landed = true;
            if (flying) {
                squaresSince.start();
                if (const QImage seen = film.seen(); seen.size() == game.size())
                    world = seen;
            }
            flying = false;
            noFilm = film.report();
            desk->write("film", noFilm.toUtf8());
            film.close();
            update();
        }
        sing();
    }
    if (t < 1700 && !flying) {
        update();
        return;
    }
    if (timer->interval() < 16 && t > kLanded)
        timer->start(16);
    if (flying)
        return;
    const double offer = offerSeen();
    const double arriving = squares();
    if (progress - shownProgress < .0005 && !moved && offer == shownOffer && !squaresSince.isValid())
        return;
    QRegion dirty;
    if (offer != shownOffer || below.moves())
        dirty += offerArea().toAlignedRect();
    shownOffer = offer;
    for (const Tile& tile : tiles)
        if (!flies() && !tile.done && arriving > tile.start)
            dirty += tile.rect.translated(game.topLeft());
    const float left = middle() - 292 * s, up = center() + (412 - 405) * s;
    dirty += QRectF(left, up, 584 * s, 96 * s).toAlignedRect();
    shownProgress = progress;
    QRegion logical;
    for (const QRect& r : dirty)
        logical += QRectF(r.x() / dpr, r.y() / dpr, r.width() / dpr, r.height() / dpr).toAlignedRect();
    update(logical);
}

// ---- The flight ----

// How many seconds the game still needs.
double LaunchShow::remaining(double t) const {
    if (ready)
        return 0;
    if (joining)
        return std::max(.4, joinUsual - joinTime.elapsed() / 1000.);
    return guess.left(t / 1000) + (joins ? joinUsual : 0);
}

// And until this window goes.
double LaunchShow::toGo(double t) const {
    if (ready)
        return flying ? film.left() : 0;
    double rest = remaining(t);
    // Being prepared takes as long as it takes: the usual steps say nothing before the game itself counts.
    if (longStart && !taken)
        rest = std::max(rest, kPreparing - t / 1000);
    return rest + (flies() && !joins ? kLands : 0);
}

void LaunchShow::fly(double t) {
    if (!tried && !art.home.isNull()) {
        tried = true;
        film.open(route, quintptr(winId()), game, art.home);
        return;
    }
    // The picture grows with the window, and from the moment it fills it, it moves by itself: it never stands still. The letters are still on their way.
    if (!flying && t > (icon ? 600 : 920) && film.ready() && !leaving.isValid()) {
        flyingSince = t;
        lay(true);
        film.show();
        flying = true;
    }
    if (!flying)
        return;
    if (!lastGuess.isValid() || lastGuess.elapsed() > 100) {
        lastGuess.start();
        film.expect(remaining(t));
    }
    if (!menuFirst)
        film.finale(joins); // at the lobby's spawn, not at the menu's picture
    if (ready)
        film.hurry();
    lay(false);
}

// Title and version do not change, so only the bar and its words are drawn again.
void LaunchShow::lay(bool all) {
    const double now = clock.elapsed();
    const bool landing = now < kLanded;
    if (!landing && !lettersHome)
        all = lettersHome = true;
    const float middle = this->middle(), up = center() - 405 * s;
    const QRectF corner(game.x() + 20 * s, game.y() + game.height() - 70 * s, 360 * s, 44 * s);
    // The version in the corner and the line about Space share a picture.
    const double offer = offerSeen();
    if (!landing && (all || offer != shownOffer || below.moves()))
        layer(2, offered.isValid() || below.since.isValid() ? corner | offerArea() : corner, [&](QPainter& painter) { paintFooter(painter, 1e6); paintOffer(painter); });
    shownOffer = offer;
    if (!all && !landing && (std::abs(progress - shownProgress) < .0004 || (lastLay.isValid() && lastLay.elapsed() < 30)))
        return;
    lastLay.start();
    shownProgress = progress;
    const double t = landing ? now : 1e6;
    if (landing) {
        // Letters and bar between the button or icon and their places, over the moving picture.
        QRectF area(middle - 300 * s, up + 250 * s, 600 * s, 260 * s);
        for (const Block& b : source)
            area |= QRectF(b.x, b.y, b.c, b.c);
        area |= icon ? from : button;
        layer(0, QRectF(middle - 296 * s, up + 412 * s, 592 * s, 92 * s), [&](QPainter& painter) { paintLoading(painter, t); });
        layer(1, area.adjusted(-60 * s, -90 * s, 60 * s, 40 * s), [&](QPainter& painter) { paintBlocks(painter, t); });
        layer(2, corner, [&](QPainter& painter) { paintFooter(painter, t); });
        return;
    }
    layer(0, QRectF(middle - 296 * s, up + 412 * s, 592 * s, 92 * s), [&](QPainter& painter) { paintLoading(painter, t); paintBar(painter, t); });
    if (!all)
        return;
    layer(1, QRectF(middle - 262 * s, up + 270 * s, 524 * s, 160 * s), [&](QPainter& painter) { paintTitle(painter, 1); });
}

void LaunchShow::layer(int layer, const QRectF& where, const std::function<void(QPainter&)>& paint) {
    const QRect area = where.toAlignedRect().intersected(game);
    QImage image(area.size(), QImage::Format_ARGB32_Premultiplied);
    image.fill(Qt::transparent);
    QPainter painter(&image);
    painter.translate(-area.topLeft());
    paint(painter);
    painter.end();
    film.overlay(layer, image, area.topLeft() - game.topLeft());
}

// ---- Straight into Hypixel ----

// Until the game has begun to join or this window goes: the game looks as long as it is covered. The next starts begin with what it is then.
void LaunchShow::toggleJoin() {
    if (!offers())
        return;
    setJoins(!joins);
    pressed = true;
}

void LaunchShow::setJoins(bool on) {
    joins = on;
    desk->write("join", joins ? "1" : "0");
    asked.start();
    lastGuess.invalidate();
}

bool LaunchShow::awaitsGame() const { return joins && !joining && asked.isValid() && asked.elapsed() < kAnswer; }

// The game goes to the server behind this window. Whatever is not on the way into the world uncovers it at once.
void LaunchShow::joinGoesOn(const QByteArray& drawn, bool quit) {
    if (!joining) {
        joining = taken = true;
        joinTime.start();
        if (!menuFirst)
            wholeSeconds = clock.elapsed() / 1000.;
        ready = false;      // now it is the world that has to come
        above.say(QLatin1String(kJoining));
        below.say({});
        desk->write("line", kJoining);
    }
    // A game without the keyboard opens its menu as soon as there is a world.
    giveKeyboard();
    if (drawn == "world") {
        joinSeconds = joinTime.elapsed() / 1000.;
        readySeconds = clock.elapsed() / 1000.;
        ready = true;
        fadeMs = kWorldFade;    // the film has shaders and the game mostly has none
    } else if (!drawn.isEmpty() || quit || joinTime.elapsed() > kJoinLimit || !runs(gamePid)) {
        if (flies())
            world = art.home;
        update();
        leave();
    }
}

// Not before the letters are at their places, and gone with the choice.
double LaunchShow::offerSeen() const {
    if (!offered.isValid())
        return 0;
    const double seen = joining ? 1 - out(joinTime.elapsed(), 0, 180) : out(offered.elapsed(), 0, 240);
    return joins ? -seen : seen;
}

QRectF LaunchShow::offerArea() const {
    const float middle = this->middle(), up = center() - 405 * s;
    const float wide = std::max(290 * s, (wordsWidth(QString::fromLatin1(kWillJoin) + QLatin1String(kCancel), typeSize()) + typeSize()) / 2.f + 8);
    return QRectF(middle - wide, up + 523 * s, 2 * wide, 40 * s);
}

void LaunchShow::paintOffer(QPainter& painter) {
    const double seen = std::abs(offerSeen());
    if (seen <= 0) {
        words(painter, below.text, typeSize(), game.x() + (game.width() - wordsWidth(below.text, typeSize())) / 2.f, float(offerArea().y()) + 10 * s, 2 * s, QColor(0xE8, 0xE9, 0xEE), float(below.seen()));
        return;
    }
    // It may be on from the last start, so it always says both: that it is, and how to change that.
    const QString first = QLatin1String(joins ? kWillJoin : kOffer), second = QLatin1String(joins ? kCancel : "");
    const int size = typeSize(), lead = wordsWidth(first, size) + (joins ? size : 0);
    const float left = game.x() + (game.width() - lead - wordsWidth(second, size)) / 2.f, top = float(offerArea().y()) + 10 * s;
    const QColor plain(0xE8, 0xE9, 0xEE);
    words(painter, first, size, left, top, 2 * s, joins ? AtwTheme::mix(QColor(AtwTheme::accent().top), Qt::white, .4) : plain, float(seen));
    if (joins)
        words(painter, second, size, left + lead, top, 2 * s, plain, float(seen));
}

// Back to this window's own picture, the same one after a flight that arrived.
void LaunchShow::land() {
    landed = true;
    // The picture the film stopped at. Mostly it is the menu's.
    if (const QImage seen = film.seen(); seen.size() == game.size())
        world = seen;
    else if (film.arrived())
        world = art.home;
    note("before landing");
    repaint();
    note("repaint");
    film.hide();
    note("film hide");
}

// How far the squares are: as far as the bar, or after a film that could not go on at their own pace.
double LaunchShow::squares() const { return squaresSince.isValid() ? std::min(progress, squaresSince.elapsed() / kSquaresAlone) : progress; }

// A note for the squares that arrived since the last one, from where they are.
void LaunchShow::sing() {
    if (leaving.isValid() || (lastNote.isValid() && lastNote.elapsed() < 175))
        return;
    float side = 0;
    int count = 0;
    for (Tile& tile : tiles) {
        if (tile.heard || squares() <= tile.start)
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
    if (leaving.isValid()) {
#ifdef Q_OS_MACOS
        keepOrder();        // it still fades
#endif
        return;
    }
    // The newer versions may need minutes when their mods have changed. If they end, someone says so.
    const bool classic = gameVersion == QLatin1String(GameVersions::kClassic);
    const Desk::Signs signs = desk->signs();
    if (signs.stop || clock.elapsed() > (classic ? 150000 : 600000) || (!classic && signs.quit))
        return leave();
    if (!gameWindow)    // read again: a failed start is repeated once
        gamePid = signs.pid;
    // What is on the way, for the guess of when the menu comes.
    const double at = clock.elapsed() / 1000.;
    if (gamePid)
        guess.reached("java", at);
    if (!signs.doing.isEmpty())
        guess.reached("java " + signs.doing.toUtf8(), at);
    if (gameWindow)
        guess.reached("window", at);
#ifdef Q_OS_WIN
    if (gameWindow && !IsWindow(HWND(gameWindow)))
        gameWindow = 0;
    if (gamePid && !gameWindow) {
        Search search{DWORD(gamePid), nullptr};
        EnumWindows(findGame, LPARAM(&search));
        gameWindow = quintptr(search.found);
        if (!gameWindow || taken)
            AllowSetForegroundWindow(DWORD(gamePid));
    }
#else
#ifdef Q_OS_MACOS
    const auto find = [&signs]() { return signs.window; };
#else
    const auto find = [this]() { return GameWindow::find(gamePid); };
#endif
#ifdef Q_OS_MACOS
    if (gameWindow && signs.window)     // another one in full screen
        gameWindow = signs.window;
#endif
    if (gameWindow && !GameWindow::exists(gameWindow))
        gameWindow = 0;
    if (gamePid && !gameWindow) {
        gameWindow = find();
        if (gameWindow) {
#ifdef Q_OS_LINUX
            // The Mac's opens behind this one, which keeps the keyboard until the end.
            const qint64 front = GameWindow::activePid();
            if (front == 0 || front == QCoreApplication::applicationPid())
                GameWindow::activate(gameWindow);
#endif
        }
    }
#endif
    note("find window");
    why = signs.why;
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
#ifdef Q_OS_MACOS
        follow(signs.area);
#else
        follow(GameWindow::area(gameWindow));
#endif
#endif
    note("place");
    keepOrder();
    note("order");
    if (!signs.at.isEmpty()) {
        const QByteArray line = signs.at;
        const double done = line.left(line.indexOf(' ')).toDouble();
        if (done > 0) {
            if (!taken)
                startSeconds = clock.elapsed() / 1000.;
            taken = true;
            const QString words = QString::fromUtf8(line.mid(line.indexOf(' ') + 1)).trimmed();
            guess.reached("game", at);
            if (!words.isEmpty())
                guess.reached("game " + words.toUtf8(), at);
            for (const int part : {25, 50, 75, 90})
                if (done * 100 >= part)
                    guess.reached("game " + QByteArray::number(part), at);
        }
    }
    // The letters land first, however fast the game is.
    const bool atHome = clock.elapsed() > 1700;
    if (classic && atHome && signs.online && !offered.isValid()) {
        offered.start();
        if (joinedLast)
            setJoins(true);
    }
    if (signs.spaces > spaces) {
        const bool changes = (signs.spaces - spaces) % 2;
        spaces = signs.spaces;
        if (changes)
            toggleJoin();
    }
    if (atHome && signs.joining) {
        if (!ready || !joining)
            joinGoesOn(signs.seen, signs.quit);
    } else if (!ready && atHome && signs.drawn) {
        if (!taken)     // a game that drew no loading screen of its own
            startSeconds = clock.elapsed() / 1000.;
        wholeSeconds = readySeconds = clock.elapsed() / 1000.;
        ready = taken = menuFirst = true;
        asked.start();      // a yes may have come at the same moment
#ifdef Q_OS_MACOS
        giveKeyboard();     // while the camera lands: macOS can take half a second for it
#endif
    }
}

// Linux and the Mac: the window manager decides where the game's window is, and in a tiling one how large. This goes where it is; over one of
// another size the game's own loading screen takes over as soon as there is one. A full-screen game starts small and grows later.
void LaunchShow::follow(const QRect& inside) {
    if (inside.isEmpty() || game.size() == (QSizeF(QGuiApplication::primaryScreen()->size()) * dpr).toSize())
        return;
    if (inside.size() != game.size()) {
        // Not while it still changes: a window that opens may grow into its place, or be resized by the window manager.
        if (inside.size() != otherSize || !other.isValid()) {
            otherSize = inside.size();
            other.start();
        }
        if (taken && other.elapsed() > kSettled)
            leave();
        return;
    }
    other.invalidate();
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
#elif defined(Q_OS_MACOS)
    // An ordinary window: whatever the player goes to lies over it, and nothing here brings it back. Only the game's window, when that comes to lie over it, gets it on top again, at
    // the place it has by then.
    if (!gameWindow)
        return;
    if (handing.isValid()) {
        const qint64 front = GameWindow::activePid();
        const bool ours = front == QCoreApplication::applicationPid();
        if (ours && !given) {
            if (handing.elapsed() < kIcon)
                return;
            given = true;
            handing.start();
            GameWindow::activate(gameWindow);
            return;
        }
        if (ours && handing.elapsed() < 600)
            return;
        // Now it goes to full screen, with a new window that comes up over everything ordinary.
        if (front == gamePid && fills() && desk->signs().area.size() != game.size() && handing.elapsed() < kFills)
            return;
        handing.invalidate();
        MacDesktop::hold(this, false);
        MacDesktop::putOver(this, gameWindow);
    } else if (desk->signs().under) {
        MacDesktop::putOver(this, gameWindow);
    }
#else
    if (!gameWindow || layered || leaving.isValid())
        return;
    const qint64 front = GameWindow::activePid();
    if (front == 0 || front == gamePid || front == QCoreApplication::applicationPid()) {
        elsewhere.invalidate();
        if (!isVisible())
            appear();
        raise();
        return;
    }
    // Nothing goes below a window the window manager does not know, so it is gone while the player does something else.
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
    // Never waited for: until they are there, the launcher's own picture or the plain ground stands in.
    if (pending.valid() && pending.wait_for(std::chrono::seconds(0)) == std::future_status::ready) {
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
        if (dirty.translated(game.topLeft()).intersects(offerArea().toAlignedRect()))
            paintOffer(painter);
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
            if (!flies() && !tile.done && squares() >= tile.start + .075f) {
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
        const double a = clamp((squares() - tile.start) / .075);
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
    const float middle = this->middle(), up = center() - 405 * s, left = middle - trackWide() / 2 * s;
    auto fill = [&](float x, float y, float w, float h, const QColor& color) { painter.fillRect(snapped(QRectF(x, y, w, h)), color); };
    const float track = float(out(t, icon ? 1000 : 760, 240));
    if (track > 0) {
        painter.setOpacity(track);
        fill(left, up + (kTrack + 2) * s, trackWide() * s, 28 * s, QColor(255, 255, 255, 0x20));
        fill(left, up + kTrack * s, trackWide() * s, 28 * s, QColor(0x12, 0x12, 0x16));
        painter.setOpacity(1);
        // Behind the words, or they are lost where the flight is bright. It comes with them, ends at the bar, and the game draws the same (Loading.java).
        QLinearGradient shade(0, up + (kTrack - 34) * s, 0, up + kTrack * s);
        shade.setColorAt(0, QColor(0x12, 0x12, 0x16, 0));
        shade.setColorAt(22 / 34., QColor(0x12, 0x12, 0x16, 0xD0));
        shade.setColorAt(1, QColor(0x12, 0x12, 0x16, 0xE5));
        painter.setOpacity(track);
        painter.fillRect(snapped(QRectF(left, up + (kTrack - 34) * s, trackWide() * s, 34 * s)), shade);
        painter.setOpacity(1);
        const int size = typeSize();
        const QString percent = QString::number(qRound(progress * 100)) + QLatin1Char('%');
        const float top = up + kWords * s, end = left + trackWide() * s - std::ceil(wordsWidth(percent, size) / (2 * s) - .01f) * 2 * s;
        words(painter, above.text, size, left, top, 2 * s, Qt::white, track * float(above.seen()));
        if (end >= left + wordsWidth(above.text, size) + size)
            words(painter, percent, size, end, top, 2 * s, Qt::white, track);
    }
    paintFooter(painter, t);
}

void LaunchShow::paintFooter(QPainter& painter, double t) {
    words(painter, QStringLiteral("Minecraft ") + gameVersion, typeSize(), game.x() + 32 * s, game.y() + game.height() - 52 * s, 2 * s, QColor(0xE8, 0xE9, 0xEE), float(out(t, 800, 260)));
}

// One blue object throughout: the button (or icon), then the bar.
void LaunchShow::paintBlocks(QPainter& painter, double t) {
    const float middle = this->middle(), up = center() - 405 * s;
    const QRectF bar(middle - barWide() / 2 * s, up + (kTrack + 6) * s, std::max(16. * s, double(barWide()) * s * progress), kBarHigh * s);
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
        raised(painter, mixed(face, bar, grown), float(mixed(edge, 2 * s, grown)), float(mixed(7 * k, 5 * s, grown)),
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
    const float middle = this->middle(), up = center() - 405 * s;
    painter.setOpacity(opacity);
    painter.drawImage(QPointF(std::round(middle - markWidth(kMark) * s) - art.margin, std::round(up + kName * s) - art.margin), art.title);
    painter.setOpacity(1);
}

// What the button has become once the letters have left it.
void LaunchShow::paintBar(QPainter& painter, double) {
    const float middle = this->middle(), up = center() - 405 * s;
    raised(painter, QRectF(middle - barWide() / 2 * s, up + (kTrack + 6) * s, std::max(16. * s, double(barWide()) * s * progress), kBarHigh * s), 2 * s, 5 * s, 2 * s, .26f, 1);
}

// Every square of the title somewhere between the start artwork (0) and its place (1).
void LaunchShow::paintFlying(QPainter& painter, const QRectF& base, const QRectF& small, double scale, float k, float s,
                             const std::function<double(int)>& along) {
    struct Flying { QRectF square; float depth, line; QColor face, edge, lit; float shine; };
    QVector<Flying> flying;
    flying.reserve(target.size());
    const int cell = int(target.first().c), unit = cell / kMark, depth = markDepth(kMark) * unit, line = markLine(kMark) * unit;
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

// The game's letters (Type.java): a cell of the font is one GUI pixel, and every corner is on a whole pixel.
int LaunchShow::typeSize() const { return qRound(kLetters * s); }

float LaunchShow::trackWide() const { return 4 * std::floor(std::min(kTrackWide, float(game.width()) / s - 40) / 4); }

// In half cells, so that words take the same share of the picture at every size.
static int advance(QChar letter) { return qRound(kLetters * QFontMetricsF(AtwTheme::outlines(1024)).horizontalAdvance(letter) / 1024); }

static QPainterPath lettered(const QString& text, int size) {
    QPainterPath path;
    path.setFillRule(Qt::WindingFill);
    int before = 0;
    for (const QChar letter : text) {
        const int left = qRound(before * size / double(kLetters));
        QPainterPath one;
        one.addText(0, 0, AtwTheme::outlines(1024), letter);
        for (QPolygonF shape : one.toSubpathPolygons()) {
            for (QPointF& at : shape)
                at = {left + std::floor(at.x() * size / 1024 + .501), std::floor(at.y() * size / 1024 + .501)};
            path.addPolygon(shape);
        }
        before += advance(letter);
    }
    return path;
}

int LaunchShow::wordsWidth(const QString& text, int size) const {
    int width = 0;
    for (const QChar letter : text)
        width += advance(letter);
    return int(std::ceil(width * size / double(kLetters)));
}

void LaunchShow::words(QPainter& painter, const QString& text, int size, float x, float y, float drop, const QColor& color, float opacity) const {
    if (opacity <= 0)
        return;
    const QPainterPath path = lettered(text, size);
    painter.save();
    painter.setRenderHint(QPainter::Antialiasing, false);
    painter.setOpacity(opacity);
    painter.translate(std::round(x), std::round(y) + size * 7 / 8);
    painter.fillPath(path.translated(0, std::max(1.f, std::round(drop))), QColor(0x17, 0x17, 0x21, 0xCC));
    painter.fillPath(path, color);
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
