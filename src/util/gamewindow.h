//
// The game's window on Linux and the Mac, seen from the launcher. The Mac's half is gamewindow_mac.mm. On Linux: The game is another program, so this goes through X11, which
// also shows its window on a Wayland desktop as long as the game itself uses X11 (Xwayland). Java, GLFW and LWJGL 2 need
// libX11 anyway; it is loaded when it is first asked for, so the launcher starts without it.
// A game that draws straight to Wayland has no window here: every function then says so.
//

#ifndef ATW_UTIL_GAMEWINDOW_H
#define ATW_UTIL_GAMEWINDOW_H

#include <QImage>
#include <QRect>
#include <QString>
#include <QVector>

#ifndef Q_OS_WIN
namespace GameWindow {

// The visible window of this process, or 0.
quintptr find(qint64 pid);
bool exists(quintptr window);
// On the Mac: and it is on the screen. The window from before full screen exists on, unseen.
bool shown(quintptr window);
// Its inside on the screen, in real pixels.
QRect area(quintptr window);
// The process whose window has the keyboard, or 0 when nobody says.
qint64 activePid();
quintptr active();
void activate(quintptr window);
#ifdef Q_OS_LINUX
// Whether Space is held down now, whoever has the keyboard. The Mac does not say so; there the game does (Show.listen).
bool spaceDown();
#endif
void hide(quintptr window);
// Its name and pictures in the task bar.
void brand(quintptr window, const QString& title, const QVector<QImage>& icons);
// What it shows now. Empty when that cannot be read.
QImage picture(quintptr window);
// Whether something puts half-transparent windows together.
bool composited();

} // namespace GameWindow
#endif

#endif // ATW_UTIL_GAMEWINDOW_H
