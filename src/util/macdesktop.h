//
// What a Mac wants to know from a program, or does its own way. In gamewindow_mac.mm.
//

#ifndef ATW_UTIL_MACDESKTOP_H
#define ATW_UTIL_MACDESKTOP_H

#include <QtGlobal>

#include <functional>

#ifdef Q_OS_MACOS
class QWidget;

namespace MacDesktop {

// "Reduce motion" in the system's settings.
bool reducedMotion();
// Lays a window over the menu bar, the Dock and a full-screen game, in every Space. Before show(), so that it opens without
// macOS's zoom, and again after it, because Qt sets its own level then.
void coverEverything(QWidget* widget);
// Its colors mean sRGB. Without this they are the screen's own, which are stronger on every Mac of the last years.
void standardColors(QWidget* widget);
// Above our other windows, and the program in front stays in front. QWidget::raise() takes the keyboard from it.
void lift(QWidget* widget);
// Without a window a program has no business in the Dock or in Cmd+Tab. Starting it again or clicking it where it was kept there still reaches it.
void showInDock(bool on);
// Somebody clicked it in the Dock or started it again. That a program became the active one does not say so: macOS does that by itself too.
void whenOpenedAgain(const std::function<void()>& opened);
// Our bundle around Java (JavaHost) opens its windows at once at their place. macOS would let them grow for 0.3 s, and the picture over the game
// would have to follow. A preference of that bundle alone, so it needs no code in the games.
void openGamesStill();
// macOS keeps the shadow of the shape a clear window had when it opened. After another shape was painted.
void renewShadow(QWidget* widget);
// atw-launch has no icon in the Dock, so nobody but itself brings its windows to the front.
void comeForward();

} // namespace MacDesktop
#endif

#endif // ATW_UTIL_MACDESKTOP_H
