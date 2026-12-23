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
// Lays a window over the menu bar, the Dock and a full-screen game, in every Space. After show(): Qt sets its own level then.
void coverEverything(QWidget* widget);
// atw-launch has no icon in the Dock, so nobody but itself brings its windows to the front.
void comeForward();

} // namespace MacDesktop
#endif

#endif // ATW_UTIL_MACDESKTOP_H
