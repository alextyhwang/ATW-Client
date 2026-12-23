//
// What a Linux desktop wants to know from a program that nobody installed.
//

#ifndef ATW_UTIL_LINUXDESKTOP_H
#define ATW_UTIL_LINUXDESKTOP_H

#include <QProcessEnvironment>
#include <QtGlobal>

#ifdef Q_OS_LINUX
namespace LinuxDesktop {

// First in main(). X11 comes before Wayland, also on a Wayland desktop: the launch animation has to know where windows are and lie over
// the game, and Wayland tells no program that. Without X11 it is Wayland. QT_QPA_PLATFORM in the environment wins.
void beforeApplication();
// Right after the application was made. What beforeApplication() set must not reach the game, or a browser opened from it.
void afterApplication();
// Tells the desktop's menu about this package, with the icon Wayland takes from there. The entry hides itself
// once the package is gone. ATW_DESKTOP_ENTRY=0 leaves it out.
void addToMenu();
// For what Java starts with: files and names in UTF-8. Without such a setting, as in a bare session, Java finds no file with a letter beyond ASCII.
void useUtf8(QProcessEnvironment& environment);
// The desktop's switch for less animation.
bool reducedMotion();

} // namespace LinuxDesktop
#endif

#endif // ATW_UTIL_LINUXDESKTOP_H
