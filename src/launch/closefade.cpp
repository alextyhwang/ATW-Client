//
// The game leaving. See closefade.h.
//

#include "closefade.h"

#include <QCloseEvent>
#include <QGuiApplication>
#include <QPainter>
#include <QTimer>

#include <algorithm>
#include <cmath>

#include "launch/launchshow.h"
#include "util/gamewindow.h"

#ifdef Q_OS_WIN
#include <windows.h>
#endif

namespace {
constexpr double kLength = 300, kSmaller = .05;
// Pixels of this color are not there: what is behind shows through. No picture contains it.
const QColor kHole(255, 0, 254);

#ifdef Q_OS_WIN
QImage read(HWND window) {
    RECT r{};
    GetClientRect(window, &r);
    const int width = r.right, height = r.bottom;
    if (width <= 0 || height <= 0)
        return {};
    QImage image(width, height, QImage::Format_RGB32);
    image.fill(Qt::black);
    BITMAPINFO info{};
    info.bmiHeader = {sizeof(BITMAPINFOHEADER), width, -height, 1, 32, BI_RGB, 0, 0, 0, 0, 0};
    void* bits = nullptr;
    HDC memory = CreateCompatibleDC(nullptr);
    HBITMAP bitmap = CreateDIBSection(memory, &info, DIB_RGB_COLORS, &bits, nullptr, 0);
    bool good = false;
    if (bitmap) {
        const HGDIOBJ before = SelectObject(memory, bitmap);
        // 2 is PW_RENDERFULLCONTENT: also what the graphics card drew.
        good = PrintWindow(window, memory, PW_CLIENTONLY | 2);
        GdiFlush();
        if (good)
            std::copy_n(static_cast<const uchar*>(bits), size_t(width) * height * 4, image.bits());
        SelectObject(memory, before);
        DeleteObject(bitmap);
    }
    DeleteDC(memory);
    // Some drivers hand out an empty picture instead of failing.
    for (int y = height / 16; good && y < height; y += height / 8 + 1)
        for (int x = width / 32; x < width; x += width / 16 + 1)
            if (image.pixel(x, y) & 0xFFFFFF)
                return image;
    return {};
}
#endif
}

quintptr CloseFade::find(qint64 pid) {
#ifdef Q_OS_WIN
    struct Search { DWORD pid; HWND found; } search{DWORD(pid), nullptr};
    EnumWindows([](HWND window, LPARAM data) -> BOOL {
        auto* s = reinterpret_cast<Search*>(data);
        DWORD owner = 0;
        GetWindowThreadProcessId(window, &owner);
        if (owner != s->pid || !IsWindowVisible(window) || IsIconic(window) || !LaunchShow::isGame(quintptr(window)))
            return TRUE;
        s->found = window;
        return FALSE;
    }, LPARAM(&search));
    return quintptr(search.found);
#elif defined(Q_OS_LINUX)
    return GameWindow::find(pid);
#else
    Q_UNUSED(pid);
    return 0;
#endif
}

CloseFade::CloseFade(quintptr gameWindow, quintptr launcherWindow, QWidget* parent)
    : QWidget(parent), game(gameWindow), launcher(launcherWindow), timer(new QTimer(this)) {
#ifdef Q_OS_LINUX
    setWindowFlags(Qt::Window | Qt::FramelessWindowHint | Qt::BypassWindowManagerHint | Qt::WindowStaysOnTopHint);
    setAttribute(Qt::WA_TranslucentBackground);
#else
    setWindowFlags(Qt::Window | Qt::FramelessWindowHint);
    setAttribute(Qt::WA_OpaquePaintEvent);
#endif
    setAttribute(Qt::WA_NoSystemBackground);
    setAttribute(Qt::WA_QuitOnClose, false);
    setAttribute(Qt::WA_ShowWithoutActivating);
    setWindowTitle(QStringLiteral("ATW Client"));
    timer->setTimerType(Qt::PreciseTimer);
    connect(timer, &QTimer::timeout, this, &CloseFade::step);
}

bool CloseFade::start() {
#ifdef Q_OS_WIN
    const HWND window = HWND(game), self = HWND(winId());
    picture = read(window);
    if (picture.isNull())
        return false;
    place = picture.rect();
    POINT corner{0, 0};
    ClientToScreen(window, &corner);
    setWindowOpacity(254 / 255.);
    SetWindowPos(self, HWND_TOPMOST, corner.x, corner.y, picture.width(), picture.height(), SWP_NOACTIVATE);
    show();
    SetWindowPos(self, HWND_TOPMOST, corner.x, corner.y, picture.width(), picture.height(), SWP_NOACTIVATE);
    setAlpha(1);
    repaint();
    timer->start(4);
    return true;
#elif defined(Q_OS_LINUX)
    // Without somebody to put the layers together it would be black around the picture.
    if (QGuiApplication::platformName() != QLatin1String("xcb") || !GameWindow::composited())
        return false;
    const QRect there = GameWindow::area(game);
    picture = GameWindow::picture(game);
    if (picture.isNull())
        return false;
    place = picture.rect();
    const qreal dpr = devicePixelRatioF();
    setGeometry(QRectF(there.x() / dpr, there.y() / dpr, there.width() / dpr, there.height() / dpr).toAlignedRect());
    show();
    raise();
    repaint();
    timer->start(4);
    return true;
#else
    return false;
#endif
}

// Qt's own setWindowOpacity would forget the see-through color.
void CloseFade::setAlpha(double opacity) {
#ifdef Q_OS_WIN
    const HWND self = HWND(winId());
    SetWindowLongPtrW(self, GWL_EXSTYLE, GetWindowLongPtrW(self, GWL_EXSTYLE) | WS_EX_LAYERED);
    SetLayeredWindowAttributes(self, RGB(kHole.red(), kHole.green(), kHole.blue()), BYTE(qRound(std::clamp(opacity, 0., 1.) * 254)), LWA_ALPHA | LWA_COLORKEY);
#else
    alpha = std::clamp(opacity, 0., 1.);
    update();
#endif
}

void CloseFade::step() {
    // A slow first frame, while the game still draws, must not swallow the start.
    time += std::min<double>(34, last.isValid() ? last.elapsed() : 0);
    last.start();
#ifdef Q_OS_WIN
    if (!hidden) {
        if (time < 30)
            return;
        // The picture is on screen, so the real window can go.
        hidden = true;
        time = 0;
        ShowWindowAsync(HWND(game), SW_HIDE);
        // GLFW shows it once more while the game ends. Out there nobody sees it.
        wchar_t name[16] = L"";
        if (GetClassNameW(HWND(game), name, 16) && wcscmp(name, L"LWJGL"))
            SetWindowPos(HWND(game), nullptr, -32000, -32000, 0, 0, SWP_NOSIZE | SWP_NOZORDER | SWP_NOACTIVATE | SWP_ASYNCWINDOWPOS);
        if (launcher)
            SetForegroundWindow(HWND(launcher));
        return;
    }
#elif defined(Q_OS_LINUX)
    if (!hidden) {
        if (time < 30)
            return;
        hidden = true;
        time = 0;
        GameWindow::hide(game);
        GameWindow::activate(launcher);
        return;
    }
#endif
    const double t = time / kLength;
    if (t >= 1) {
        timer->stop();
        hide();
        emit finished();
        deleteLater();
        return;
    }
    const double moved = LaunchShow::easeOut(t);
    setAlpha(1 - LaunchShow::easeOut(t * .8));
    if (LaunchShow::reducedMotion())
        return;
    const double left = 1 - kSmaller * moved;
    QRect next(0, 0, qRound(picture.width() * left), qRound(picture.height() * left));
    next.moveCenter(picture.rect().center());
    if (next != place) {
        place = next;
        update();
    }
}

void CloseFade::paintEvent(QPaintEvent*) {
    const qreal dpr = devicePixelRatioF();
    QPainter painter(this);
    painter.scale(1 / dpr, 1 / dpr);
    painter.setCompositionMode(QPainter::CompositionMode_Source);
    for (const QRect& edge : QRegion(picture.rect()).subtracted(place))
#ifdef Q_OS_LINUX
        painter.fillRect(edge, Qt::transparent);
    painter.setOpacity(alpha);
    painter.fillRect(place, Qt::transparent);
    painter.setCompositionMode(QPainter::CompositionMode_SourceOver);
#else
        painter.fillRect(edge, kHole);
#endif
    painter.setRenderHint(QPainter::SmoothPixmapTransform, place != picture.rect());
    painter.drawImage(place, picture);
}

void CloseFade::closeEvent(QCloseEvent* event) { event->ignore(); }
