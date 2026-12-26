//
// The flight behind the loading bar: a film of rooms that lead into each other, and an ending that comes to rest on the
// main menu's picture. Between two rooms the camera sees only a gap that looks the same every time, so from
// any gap the film can go on to the next room or to the ending. It never repeats before all rooms were
// seen. It flies between .6 and 1.5 times the film's own speed, by a guess of when the menu will be there (startguess.h).
//
// The graphics card decodes and draws it (Windows: Direct3D 11; Mac: VideoToolbox and Metal); the pictures never pass through the
// processor. Where that is not possible open() or failed() says so, and the launcher shows its picture in squares as before.
// Files: branding/film/VERSION.json (where the rooms are) with VERSION.jpg and VERSION-SECOND.jpg (the starts) and VERSION-1440.film: H.265 with what a graphics card has
// to know about each picture, written by pack.py. Half the size of H.264 at the same quality; cards from before about 2015 show the squares.
// Made by research/cinematic-launch.
//

#ifndef ATW_LAUNCH_FILM_H
#define ATW_LAUNCH_FILM_H

#include <QImage>
#include <QPoint>
#include <QSize>
#include <QStringList>
#include <QVector>

#include <memory>

#include "launch/startguess.h"

// Where the rooms of a film begin, in seconds of the film.
struct FilmPlan {
    double start = 0;           // the picture the launcher shows before; the one of starts that leaves as much film as the game will need
    QVector<double> starts;     // the first one in the first room, the others further on, for a game that is there sooner
    QVector<double> rooms;      // each starts in a gap
    double ending = 0, end = 0;
    double spawn = 0, spawnEnd = 0;     // a second ending, where the player appears on a server; 0 without one
    QString folder, name;

    bool valid() const { return !rooms.isEmpty() && ending > rooms.last() && end > ending; }
    // Of this version of the game, or an empty one. It begins where the last start of the version says.
    static FilmPlan of(const QString& gameVersion);
    // What the last starts of this version say.
    static StartGuess guess(const QString& gameVersion);
    // As if the game needed so many seconds. joins: to the second ending, which only follows a room.
    void begin(double seconds, bool joins);
    // The files there are, the best for a window of this height first: the smallest size that fills it, then lower ones.
    QStringList files(int height) const;
    // The picture the film starts from, for the launcher.
    QString cover() const;
    // Of one of starts.
    QString picture(double at) const;
};

// How fast to fly and where to go at the next gap. Knows nothing of files or cards.
class FilmPace {
public:
    explicit FilmPace(const FilmPlan& plan);

    // The game needs about this many seconds more.
    void expect(double seconds) { left = seconds; }
    // The game is ready: fly the rest.
    void hurry() { hurried = true; }
    // Which ending to fly to, if the film has two. In an ending it is too late to change.
    void finale(bool spawn);
    bool atSpawn() const { return goal > plan.ending; }
    // Moves on by dt seconds of real time.
    void step(double dt);

    double at() const { return place; }             // seconds in the film
    double speed() const { return rate; }
    // How many of the film's pictures it needs for 60 new ones a second: 0 for 60 a second of film, 1 for 120, 2 for all 240.
    int detail() const;
    // Where it would go on if it does not simply go on at the next gap: the ending, or after the last room the first one.
    double other() const { return room + 1 < plan.rooms.size() || (atSpawn() && !more) ? goal : plan.rooms.first(); }
    bool inEnding() const { return room < 0; }
    // Seconds until its last picture at the speed it has now, by the shortest way.
    double lands() const { return rest(0) / std::max(.3, rate); }
    // On the last picture. At the spawn its last moments (kStill) already look like it.
    bool arrived() const { return inEnding() && place >= goalEnd - (hurried && atSpawn() ? kStill : 0) - 1e-6; }
    // How much of the menu's own picture lies over the film's: from nothing to all in the last moments, where the two show the same.
    double settled() const;
    // This card cannot fly the rest in the time a player waits. At the spawn half a second is too long already: the game shows itself there.
    bool tooFar() const;
    // Counts the jumps, so that a player knows when to change over; from is where the film was left.
    int jumps() const { return jumped; }

private:
    static constexpr double kStill = .35;
    double roomEnd() const;
    double rest(int more) const;    // seconds of film to the end with so many rooms after this one
    double goal, goalEnd;           // the ending it flies to
    int more = 0;                   // rooms after this one, as far as is known now

    FilmPlan plan;
    double place, rate = 1, left = 20;      // it is seen moving, so it does not begin at a standstill
    int room = 0;                   // -1 in the ending
    int jumped = 0;
    bool hurried = false;
    double glided = 0;              // seconds
    double wanted = 1;              // the speed it is changing to
};

class FilmPlayer;

class Film {
public:
    Film();
    ~Film();
    // A window inside parent (a native handle) at this place in real pixels, hidden until show(). Decoding starts at once in another
    // thread. last is the main menu's picture. False when this system cannot do it.
    bool open(const FilmPlan& plan, quintptr parent, const QRect& place, const QImage& last);
    // The first pictures are there and came fast enough.
    bool ready() const;
    // No decoder on the graphics card, or it is too slow. Then close it.
    bool failed() const;
    // From now on it is seen and moves, gently at first.
    void show();
    // What lies on it, such as the title or the bar: up to kLayers premultiplied pictures at these places in the window.
    static constexpr int kLayers = 3;
    void overlay(int layer, const QImage& image, const QPoint& at);
    void expect(double seconds);
    void hurry();
    // The ending at the server's spawn instead of the menu's picture.
    void finale(bool atSpawn);
    // Once the game is ready: seconds until it is at rest.
    double left() const;
    // At rest on the last picture. At the spawn also when the way there would take too long: the game shows itself then.
    bool arrived() const;
    // What it showed when it arrived, without what lies on it.
    QImage seen() const;
    // Out of sight at once. close() then waits for the decoder to end, which takes a moment.
    void hide();
    void close();
    // For the log: size, decoder and how many pictures came late.
    QString report() const;

private:
    std::unique_ptr<FilmPlayer> player;
};

#endif // ATW_LAUNCH_FILM_H
