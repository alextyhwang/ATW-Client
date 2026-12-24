//
// What a Mac wants to know from a program, or does its own way. In gamewindow_mac.mm.
//

#ifndef ATW_UTIL_MACDESKTOP_H
#define ATW_UTIL_MACDESKTOP_H

#include <QtGlobal>

#ifdef Q_OS_MACOS
class QWidget;

namespace MacDesktop {

// "Reduce motion" in the system's settings.
bool reducedMotion();
// Lays a window over the menu bar, the Dock and a full-screen game, in every Space. Before show(), so that it opens without
// macOS's zoom, and again after it, because Qt sets its own level then.
void coverEverything(QWidget* widget);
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
