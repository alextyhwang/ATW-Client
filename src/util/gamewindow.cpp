#include "gamewindow.h"

#ifdef Q_OS_LINUX
#include <QByteArray>
#include <QLibrary>

#include <vector>

// Only its types and numbers. The functions are looked up by name.
#include <X11/Xatom.h>
#include <X11/Xlib.h>
#include <X11/Xutil.h>

namespace {
struct Library {
    decltype(&::XOpenDisplay) openDisplay = nullptr;
    decltype(&::XInternAtom) internAtom = nullptr;
    decltype(&::XGetWindowProperty) getWindowProperty = nullptr;
    decltype(&::XChangeProperty) changeProperty = nullptr;
    decltype(&::XFree) free = nullptr;
    decltype(&::XQueryTree) queryTree = nullptr;
    decltype(&::XGetWindowAttributes) getWindowAttributes = nullptr;
    decltype(&::XTranslateCoordinates) translateCoordinates = nullptr;
    decltype(&::XSendEvent) sendEvent = nullptr;
    decltype(&::XWithdrawWindow) withdrawWindow = nullptr;
    decltype(&::XGetImage) getImage = nullptr;
    decltype(&::XSetErrorHandler) setErrorHandler = nullptr;
    decltype(&::XSync) sync = nullptr;
    decltype(&::XGetSelectionOwner) getSelectionOwner = nullptr;
    decltype(&::XQueryKeymap) queryKeymap = nullptr;
    decltype(&::XKeysymToKeycode) keysymToKeycode = nullptr;
    Display* display = nullptr;
    Window root = 0;

    Library() {
        QLibrary x11(QStringLiteral("X11"), 6);
        x11.setLoadHints(QLibrary::PreventUnloadHint);
        if (!x11.load())
            return;
        const auto take = [&x11](auto& function, const char* name) {
            function = reinterpret_cast<std::decay_t<decltype(function)>>(x11.resolve(name));
            return function != nullptr;
        };
        if (take(openDisplay, "XOpenDisplay") && take(internAtom, "XInternAtom") && take(getWindowProperty, "XGetWindowProperty") && take(changeProperty, "XChangeProperty")
                && take(free, "XFree") && take(queryTree, "XQueryTree") && take(getWindowAttributes, "XGetWindowAttributes")
                && take(translateCoordinates, "XTranslateCoordinates") && take(sendEvent, "XSendEvent") && take(withdrawWindow, "XWithdrawWindow")
                && take(getImage, "XGetImage") && take(setErrorHandler, "XSetErrorHandler") && take(sync, "XSync") && take(getSelectionOwner, "XGetSelectionOwner")
                && take(queryKeymap, "XQueryKeymap") && take(keysymToKeycode, "XKeysymToKeycode")) {
            // A connection of our own; Qt's may be a Wayland one.
            display = openDisplay(nullptr);
            root = display ? DefaultRootWindow(display) : 0;
        }
    }
};

Library& x() {
    static Library library;
    return library;
}

// The window belongs to a game that can close at any moment, and by default Xlib ends the program over that.
class Careful {
public:
    Careful() : before(x().setErrorHandler([](Display*, XErrorEvent*) { return 0; })) {}
    ~Careful() {
        x().sync(x().display, False);
        x().setErrorHandler(before);
    }

private:
    XErrorHandler before;
};

Atom atom(const char* name) { return x().internAtom(x().display, name, False); }

std::vector<unsigned long> numbers(Window window, const char* name, Atom type) {
    std::vector<unsigned long> found;
    Atom is = 0;
    int format = 0;
    unsigned long count = 0, more = 0;
    unsigned char* data = nullptr;
    if (x().getWindowProperty(x().display, window, atom(name), 0, 4096, False, type, &is, &format, &count, &more, &data) == Success && data && format == 32)
        found.assign(reinterpret_cast<unsigned long*>(data), reinterpret_cast<unsigned long*>(data) + count);
    if (data)
        x().free(data);
    return found;
}

qint64 pidOf(Window window) {
    const auto pid = numbers(window, "_NET_WM_PID", XA_CARDINAL);
    return pid.empty() ? 0 : qint64(pid[0]);
}

// The window of 1.8.9 says no process: LWJGL 2 leaves it out. Its title is ours, and every window of the launcher does say one.
bool nameless(Window window) {
    if (pidOf(window))
        return false;
    Atom is = 0;
    int format = 0;
    unsigned long count = 0, more = 0;
    unsigned char* name = nullptr;
    const bool ours = x().getWindowProperty(x().display, window, XA_WM_NAME, 0, 64, False, AnyPropertyType, &is, &format, &count, &more, &name) == Success && name && format == 8
                      && QByteArray(reinterpret_cast<const char*>(name), int(count)).startsWith("ATW Client");
    if (name)
        x().free(name);
    return ours;
}

bool mapped(Window window, XWindowAttributes* about) {
    return x().getWindowAttributes(x().display, window, about) && about->map_state == IsViewable && about->width > 1 && about->height > 1;
}

void tell(Window window, const char* message, long first) {
    XEvent event{};
    event.xclient.type = ClientMessage;
    event.xclient.window = window;
    event.xclient.message_type = atom(message);
    event.xclient.format = 32;
    event.xclient.data.l[0] = first;
    x().sendEvent(x().display, x().root, False, SubstructureNotifyMask | SubstructureRedirectMask, &event);
}
}

quintptr GameWindow::find(qint64 pid) {
    if (!x().display || pid <= 0)
        return 0;
    const Careful careful;
    // What the window manager lists, or all of them where there is none.
    std::vector<unsigned long> all = numbers(x().root, "_NET_CLIENT_LIST", XA_WINDOW);
    if (all.empty()) {
        Window root = 0, parent = 0, *children = nullptr;
        unsigned int count = 0;
        if (x().queryTree(x().display, x().root, &root, &parent, &children, &count) && children) {
            all.assign(children, children + count);
            x().free(children);
        }
    }
    XWindowAttributes about{};
    for (const Window window : all)
        if (pidOf(window) == pid && mapped(window, &about))
            return window;
    for (const Window window : all)
        if (nameless(window) && mapped(window, &about))
            return window;
    return 0;
}

bool GameWindow::exists(quintptr window) {
    if (!x().display || !window)
        return false;
    const Careful careful;
    XWindowAttributes about{};
    return mapped(window, &about);
}

QRect GameWindow::area(quintptr window) {
    if (!x().display || !window)
        return {};
    const Careful careful;
    XWindowAttributes about{};
    int left = 0, top = 0;
    Window child = 0;
    if (!mapped(window, &about) || !x().translateCoordinates(x().display, window, x().root, 0, 0, &left, &top, &child))
        return {};
    return QRect(left, top, about.width, about.height);
}

quintptr GameWindow::active() {
    if (!x().display)
        return 0;
    const Careful careful;
    const auto window = numbers(x().root, "_NET_ACTIVE_WINDOW", XA_WINDOW);
    return window.empty() ? 0 : window[0];
}

qint64 GameWindow::activePid() {
    const quintptr window = active();
    if (!window)
        return 0;
    const Careful careful;
    return pidOf(window);
}

void GameWindow::activate(quintptr window) {
    if (!x().display || !window)
        return;
    const Careful careful;
    tell(window, "_NET_ACTIVE_WINDOW", 2);      // 2: the player asked for it
}

bool GameWindow::spaceDown() {
    if (!x().display)
        return false;
    const Careful careful;
    char keys[32] = {};
    x().queryKeymap(x().display, keys);
    const int code = x().keysymToKeycode(x().display, 0x20);      // XK_space
    return code && keys[code / 8] & 1 << code % 8;
}

void GameWindow::hide(quintptr window) {
    if (!x().display || !window)
        return;
    const Careful careful;
    x().withdrawWindow(x().display, window, DefaultScreen(x().display));
}

void GameWindow::brand(quintptr window, const QString& title, const QVector<QImage>& icons) {
    if (!x().display || !window)
        return;
    const Careful careful;
    const QByteArray name = title.toUtf8();
    const auto* text = reinterpret_cast<const unsigned char*>(name.constData());
    x().changeProperty(x().display, window, atom("_NET_WM_NAME"), atom("UTF8_STRING"), 8, PropModeReplace, text, int(name.size()));
    x().changeProperty(x().display, window, XA_WM_NAME, XA_STRING, 8, PropModeReplace, text, int(name.size()));
    std::vector<unsigned long> data;
    for (const QImage& icon : icons) {
        const QImage image = icon.convertToFormat(QImage::Format_ARGB32);
        data.push_back(ulong(image.width()));
        data.push_back(ulong(image.height()));
        for (int y = 0; y < image.height(); ++y) {
            const auto* line = reinterpret_cast<const QRgb*>(image.constScanLine(y));
            data.insert(data.end(), line, line + image.width());
        }
    }
    if (!data.empty())
        x().changeProperty(x().display, window, atom("_NET_WM_ICON"), XA_CARDINAL, 32, PropModeReplace, reinterpret_cast<const unsigned char*>(data.data()), int(data.size()));
}

QImage GameWindow::picture(quintptr window) {
    const QRect place = area(window);
    if (place.isEmpty())
        return {};
    const Careful careful;
    XImage* seen = x().getImage(x().display, window, 0, 0, unsigned(place.width()), unsigned(place.height()), AllPlanes, ZPixmap);
    if (!seen)
        return {};
    QImage image;
    if (seen->bits_per_pixel == 32)
        image = QImage(reinterpret_cast<const uchar*>(seen->data), seen->width, seen->height, seen->bytes_per_line, QImage::Format_RGB32).copy();
    XDestroyImage(seen);
    // Some drivers hand out an empty picture instead of failing.
    for (int y = image.height() / 16; y < image.height(); y += image.height() / 8 + 1)
        for (int at = image.width() / 32; at < image.width(); at += image.width() / 16 + 1)
            if (image.pixel(at, y) & 0xFFFFFF)
                return image;
    return {};
}

bool GameWindow::composited() {
    if (!x().display)
        return false;
    const Careful careful;
    return x().getSelectionOwner(x().display, atom(("_NET_WM_CM_S" + QByteArray::number(DefaultScreen(x().display))).constData())) != 0;
}
#endif
