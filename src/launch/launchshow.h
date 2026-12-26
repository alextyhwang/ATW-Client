//
// The launcher turning into the game. An opaque window over the screen plays the
// opening from the LAUNCH button (or an app icon), shows progress while Java
// and the game start, and fades out once the game has drawn the same picture
// underneath. Minecraft loads in a small window and only then fills the screen, so
// this stays up until the main menu.
// The game's half is weave-mods/atw-rebrand (Loading, Reveal, Show); both sides
// place the lettering, bar and background squares with the same formulas.
//

#ifndef ATW_LAUNCH_LAUNCHSHOW_H
#define ATW_LAUNCH_LAUNCHSHOW_H

#include <QColor>
#include <QElapsedTimer>
#include <QImage>
#include <QRegion>
#include <QVector>
#include <QWidget>

#include <algorithm>
#include <functional>
#include <future>
#include <memory>

#include "launch/film.h"
#include "launch/startlines.h"
#include "launch/startguess.h"

class Config;

class LaunchShow : public QWidget {
    Q_OBJECT
public:
    // Where the picture grows out of, in Qt's screen coordinates.
    struct Origin {
        QRect frame;    // the launcher's visible frame, or the icon
        QRect button;   // LAUNCH, or empty for an icon
        QImage panel;   // what lies on the frame now, clear where nothing does
        QImage strip = {};      // the part of the button that names the version
        QImage scene = {};      // the picture in its header
    };

    // Off with ATW_LAUNCH_SHOW=0.
    static bool supported();
    // The system's switch for less animation.
    static bool reducedMotion();
    // The curve for things arriving or leaving, from docs/MOTION.md.
    static double easeOut(double x);
    // Files the launcher, this window and the game leave for each other:
    //   pid       the game's process            progress  how full our bar is
    //   stop      a question needs the screen   go        the question was answered
    //   at        how far the game is, and its step  drawn     its menu is on screen
    //   gone      this window is out of the way quit      the player chose Quit
    //   over      its last picture is kept (closefade.h), so it may end
    //   doing     the step the starting program is at before the game, for the guess of when the menu comes
    //   why       why it takes longer than usual, for the player; empty when it does not
    //   line      the words above our bar, which the game's own loading screen has too
    //   lines     stays: which lines about ATW the last starts had (startlines.h)
    //   film      how the flight went, or why there was none
    // Space on the loading screen of 1.8.9 (Join.java):
    //   front     on the Mac: the game gets the keyboard next, so it needs its icon in the Dock
    //   space     how often it was pressed in the game's window, on the Mac
    //   online    somebody is signed in, so it is offered      join      1 or 0: what the player wants, until this window is gone
    //   joining   the game goes to the server instead of its menu; drawn then says "world" once the player stands there, or
    //             "other" when they have to see whatever came instead
    static QString folder();
    static QString file(const char* name);
    static bool has(const char* name);
    static void put(const char* name, const QByteArray& text = {});
    static void clear();
    // The squares of the mark's letters, and of numbers in the same hand, for whoever draws with them (updatescene.cpp).
    struct Block {
        int row, letter, cell;
        bool top;
        char ink;
        float x, y, c;
    };
    struct Inks { QColor face, edge, lit; };
    static constexpr int kRows = 10;
    static QVector<Block> lay(const char* text, float x, float y, float cell, float gap, float word);
    // How wide that is.
    static float across(const char* text, float cell, float gap, float word);
    // The color of a square; down runs from 0 at the top of a letter to 1.
    static Inks ink(bool accented, double down);
    // ATW CLIENT with its soft shadow, which takes this margin around it. s is the shadow's scale.
    // square is how many GUI pixels a square of its letters has, unit how many real pixels one of those.
    static QImage wordmark(int square, int unit, float s, int& margin);
    // The largest square with which it is not wider than this, when a GUI pixel is a real one.
    static int markFor(float width);
    // Real pixels for one GUI pixel in a picture of this many, on a screen with that many for a point.
    static int cell(int wide, int tall, float scale);

    // No start of this version has reached its menu yet.
    static bool neverStarted(const QString& gameVersion);
    // Where the game's picture will be on the primary screen.
    static QRect gameArea(const Config& config);
    // A small square at the pointer, for a start from the desktop or taskbar.
    static Origin iconAtPointer();

    // Windows: the game's window, by its class: LWJGL 2 of 1.8.9, GLFW since 1.13, SDL since 26.3.
    static bool isGame(quintptr window);

    LaunchShow(const QRect& game, const Origin& origin, const QString& gameVersion, QWidget* parent = nullptr);
    ~LaunchShow() override;

    void open();
    // The starting program ended or needs the screen: get out of the way.
    void leave();

signals:
    void covered();     // the launcher's frame is fully hidden
    void finished();

protected:
    void paintEvent(QPaintEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;
    void closeEvent(QCloseEvent* event) override;

private:
    struct Move { int from; float delay, height; };
    struct Tile { QRect rect; float start; bool done; bool heard = false; };
    struct Art { QImage loading, home, title; int margin = 0; };    // loading: the start of the flight where there is one

    static QVector<Block> title(float centerX, float top, int square, int unit);
    static Art paintArt(const QString& gameVersion, const QString& cover, QSize size, int unit);
    void plan();
    void step();
    void watch();
    void appear();
    // Words that fade out and in when they change.
    struct Words {
        QString text, next;
        QElapsedTimer since;
        bool goes = false;
        double seen() const;
        bool moves() const;
        void say(const QString& words, bool atOnce = false);
        void step();
    };
    QString nextLine();
    void speak();
    void sing();
    double squares() const;
    // Straight into Hypixel: the line that offers it, and the way there behind this window.
    bool offers() const { return offered.isValid() && !joining && !leaving.isValid(); }
    // A yes is on its way to a game whose menu is there already.
    bool awaitsGame() const;
    void toggleJoin();
    void setJoins(bool on);
    void joinGoesOn(const QByteArray& drawn, bool quit);
    void giveKeyboard();
    double offerSeen() const;
    QRectF offerArea() const;
    void paintOffer(QPainter& painter);
    // The flight behind it all (film.h), and what lies on it.
    bool flies() const { return route.valid() && !(tried && film.failed()); }
    void fly(double t);
    void lay(bool all);
    void layer(int layer, const QRectF& where, const std::function<void(QPainter&)>& paint);
    double remaining(double t) const;
    double toGo(double t) const;
    void land();
    void follow(const QRect& inside);
    void keepOrder();
    void cut();
    QRectF opening(double t) const;
    void paintLauncher(QPainter& painter, double t);
    void paintWorld(QPainter& painter, double t, const QRegion& dirty);
    void paintLoading(QPainter& painter, double t);
    void paintFooter(QPainter& painter, double t);
    void paintTitle(QPainter& painter, double opacity);
    void paintBar(QPainter& painter, double t);
    void paintBlocks(QPainter& painter, double t);
    void paintFlying(QPainter& painter, const QRectF& base, const QRectF& small, double scale, float k, float s, const std::function<double(int)>& gone);
    int typeSize() const;
    // The track and the bar in it, in design pixels: a tiny window has less room.
    float trackWide() const;
    float barWide() const { return trackWide() - 12; }
    // The middle of the picture as the game counts it, on a whole pixel.
    float middle() const { return float(game.x() + int(game.width()) / 2); }
    float center() const { return float(game.y() + int(game.height()) / 2); }
    void words(QPainter& painter, const QString& text, int size, float x, float y, float drop, const QColor& color, float opacity) const;
    int wordsWidth(const QString& text, int size) const;
    void raised(QPainter& painter, QRectF face, float edge, float blur, float spread, float glow, float opacity) const;

    QRect game;             // in this window, real pixels
    QRectF from, button;    // likewise
    Origin origin;
    qreal dpr = 1;
    float s = 1;            // real pixels per design pixel (1440 x 810)
    bool icon = false, calm = false, announced = false, taken = false, ready = false;
    // Wayland neither places nor cuts a window, so there it fills the screen and is clear around the picture.
    bool layered = false;
    double solid = 1;       // of a layered window, while it fades

    QVector<Block> source, target;
    QVector<Move> moves;
    QVector<Tile> tiles;
    std::future<Art> pending;
    Art art;
    QImage world;           // the background so far
    double progress = 0, shownProgress = 0, written = 0;
    Words above, below;         // the bar
    QString why, explained;     // what atw-launch says now, and what stands there of it
    QElapsedTimer reasoned;     // since then
    std::future<StartLines::Turn> coming;
    StartLines::Turn turn;
    StartLines::Line line;      // the one about ATW
    const QString gameVersion;
    QByteArray seconds;     // the file that says how long this version took last time
    bool longStart = false; // the first of a newer version: Lunar prepares it and every mod for minutes
    QRect shape;

    QElapsedTimer clock, leaving, lastWatch, lastStep, lastNote, elsewhere, brought, other;
    QSize otherSize;        // of the game's window, while it is not ours
    class Desk;
    std::unique_ptr<Desk> desk;
    QTimer* timer = nullptr;
    int fadeMs = 140;
    double startSeconds = 20, wholeSeconds = 27;
    // The longest this window was held up: by what, for how many ms, and when.
    void note(const char* what);
    QElapsedTimer sinceNote;
    const char* stoodIn = "";
    double stood = 0, stoodAt = 0;
    StartGuess guess;                   // when the menu will be there
    // The player's wish, whether it can still be changed, and how long the way from the menu into the world takes: last time, and now.
    bool joins = false, joining = false, joinedLast = false, pressed = false, spaceDown = true;
    double joinUsual = 2.5, joinSeconds = 0, readySeconds = 0;
    // On the Mac: the game was told that it gets the keyboard, and has been given it.
    QElapsedTimer handing;
    bool given = false;
    // This window fills the screen, because the game's will.
    bool fills() const;
    int spaces = 0;                     // of the file
    QElapsedTimer offered, joinTime, asked;     // asked: since the game could last read a new answer
    bool menuFirst = false;             // its menu was there before a yes, so the camera lands there
    double shownOffer = 0;
    FilmPlan route;
    Film film;
    QString noFilm;         // why it did not play, or stopped
    bool tried = false, flying = false, landed = false, arrived = false, lettersHome = false;
    double flyingSince = 0;
    QElapsedTimer lastLay, lastGuess, squaresSince;     // the last: since a film stopped on the way
    qint64 gamePid = 0;
    quintptr gameWindow = 0;
};

#endif // ATW_LAUNCH_LAUNCHSHOW_H
