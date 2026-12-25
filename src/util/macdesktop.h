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
// Before the program's first window: Qt takes the front as soon as it runs. From here on it comes there only while one of our programs has it, or
// when the player opens it. atw-launch works beside the launcher and never takes it from there: only comeForward() then.
void waitToBeAsked(bool beside = false);
// One of our programs has the front, or nobody, or it was the game and that just ended.
bool inFront();
// The loading window: an ordinary one, in its Space, in Mission Control and behind whatever the player goes to. Before show(), so that it opens without
// macOS's zoom, and again after it, because Qt sets its own level then. Where it fills the screen, menu bar and Dock are away while it has the keyboard.
void ordinary(QWidget* widget, bool fillsScreen);
quintptr number(QWidget* widget);
// Whether that window lies over this one.
bool above(quintptr window, quintptr that);
// Directly over a window of another program, wherever that is, or directly under it.
void putOver(QWidget* widget, quintptr window);
void putUnder(QWidget* widget, quintptr window);
// Off the screen while Qt still counts it as shown, and there again. An invisible window would take keys and clicks.
void putAway(QWidget* widget, bool away);
// Over the windows of other programs for the moment in which we give one of them the keyboard, or it would show for a few pictures.
void hold(QWidget* widget, bool on);
// macOS slows down a program nobody sees. Not while it loads the game.
void stayAwake(bool on);
// A question of ours while the player is somewhere else: its icon in the Dock says so.
void callForPlayer();
// Its colors mean sRGB. Without this they are the screen's own, which are stronger on every Mac of the last years.
void standardColors(QWidget* widget);
// Without a window a program has no business in the Dock or in Cmd+Tab. Starting it again or clicking it where it was kept there still reaches it.
void showInDock(bool on);
// Somebody clicked it in the Dock or started it again. That a program became the active one does not say so: macOS does that by itself too.
void whenOpenedAgain(const std::function<void()>& opened);
// Our bundle around Java (JavaHost) opens its windows at once at their place. macOS would let them grow for 0.3 s, and the picture over the game
// would have to follow. A preference of that bundle alone, so it needs no code in the games.
void openGamesStill();
// macOS keeps the shadow of the shape a clear window had when it opened. After another shape was painted.
void renewShadow(QWidget* widget);
// To the front, whoever has it: only for what the player just asked for, or after inFront().
void comeForward();

} // namespace MacDesktop
#endif

#endif // ATW_UTIL_MACDESKTOP_H
