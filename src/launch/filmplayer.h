//
// What every player of the film does alike: reading the file, keeping pictures ready where the film goes on, the pace, and changing from one
// scene to another. Decoding and drawing belong to the system: film_win.cpp (Direct3D 11), film_mac.mm (VideoToolbox and Metal).
//

#ifndef ATW_LAUNCH_FILMPLAYER_H
#define ATW_LAUNCH_FILMPLAYER_H

#include <QByteArray>
#include <QImage>
#include <QPoint>
#include <QRect>
#include <QString>

#include <atomic>
#include <condition_variable>
#include <deque>
#include <map>
#include <memory>
#include <mutex>
#include <thread>
#include <utility>
#include <vector>

#include "launch/film.h"

// A file of pack.py, read once and used by every reader. All its pictures say the same about the stream itself.
#pragma pack(push, 1)
// What pack.py wrote down about a picture: DXVA_PicParams_HEVC, bit for bit.
struct HevcPicture {
    quint16 blocksWide, blocksHigh, format;         // in the smallest coding blocks; bits 9 to 12 of format: size of the picture's number less 4
    quint8 place, buffering, minBlock, moreBlock, minTransform, moreTransform, depthInter, depthIntra, sets, longSets, active0, active1;
    qint8 quality;
    quint8 lean;
    quint16 setBits, reserved;
    quint32 tools, more;        // see pack.py, flags()
    qint8 blueQuality, redQuality;
    quint8 columns, rows;
    quint16 wide[19], high[21];
    quint8 qualityDepth;
    qint8 beta, tc;
    quint8 parallelMerge;
    qint32 number;
    quint8 rest[15 + 1 + 15 * 4 + 24 + 4 + 4];
    bool begins() const { return more >> 17 & 1; }   // needs no picture before it
};
struct ReelHead { char name[8]; quint16 width, height, rate, places; quint32 count, check; char print[16]; quint32 table; };
struct ReelEntry { quint32 at, size, number; HevcPicture about; };      // in decoding order; number as shown
#pragma pack(pop)
static_assert(sizeof(HevcPicture) == 232 && sizeof(ReelEntry) == 244 && sizeof(ReelHead) == 44, "as pack.py writes them");

struct Reel {
    QByteArray all, table;
    ReelHead head{};
    const char* data = nullptr;
    // What it shows, in order: number and layer. A film counts in 240ths of a second and need not have all of them: each fourth one is there everywhere, the others only where
    // the camera may fly slowly. No picture leans on one of a higher layer (0: 60 a second, 1: 120, 2: 240), so those are left out where nobody needs them.
    std::vector<std::pair<quint32, quint8>> numbers;
    std::vector<quint8> layers;         // in decoding order, as entry()
    const ReelEntry* entry(quint32 i) const { return reinterpret_cast<const ReelEntry*>(table.constData()) + i; }
    bool load(const QString& path);
    // Where to begin decoding for a place in the film: the last picture before it that needs no other.
    quint32 before(quint32 number) const;
};

class FilmPlayer {
public:
    // Of this system, or none.
    static std::unique_ptr<FilmPlayer> make();
    virtual ~FilmPlayer() = default;

    // ---- From the window's thread ----
    // A hidden view inside parent, at this place in real pixels, that lets clicks through.
    virtual bool attach(quintptr parent, const QRect& place) = 0;
    virtual void appear() = 0;
    virtual void vanish() = 0;
    virtual void detach() = 0;

    void run();     // in a thread of its own, until stop
    QString report();

    FilmPlan plan;
    QImage last;
    int width = 0, height = 0;
    std::thread thread;
    std::atomic<bool> stop{false}, isReady{false}, hasFailed{false}, visible{false}, hasArrived{false}, hurried{false}, toSpawn{false};
    std::atomic<double> expected{-1}, lands{2};
    std::mutex lock;        // over, said and kept
    struct Over { QImage image; QPoint at; bool changed = false; } over[Film::kLayers];
    QImage kept;

protected:
    using Image = std::shared_ptr<void>;        // a decoded picture, which stays on the graphics card
    struct Picture { double at = 0; Image image; };
    // One place in the file that is being read, by a thread of its own: reading takes longer now and then, drawing must not.
    struct Tape {
        virtual ~Tape() = default;
        quint32 at = 0, show = 0;               // the next one to decode, and the number of the next one to show
        size_t turn = 0;                        // where that is in Reel::numbers
        std::atomic<int> detail{0};             // the highest layer that is wanted from now on
        std::vector<std::pair<quint32, int>> layers;    // and what was wanted from which number on
        int wanted(quint32 number) const {
            for (auto each = layers.rbegin(); each != layers.rend(); ++each)
                if (each->first <= number)
                    return each->second;
            return 0;
        }
        std::map<quint32, Image> early;         // decoded before their turn
        size_t ahead = 0;
        std::vector<Image> spare, drawn;        // drawn: passed, but maybe still in the last picture on the screen
        std::mutex lock;
        std::condition_variable more, room;
        std::deque<Picture> pictures;
        bool ended = false;
        std::atomic<bool> stop{false};
    };
    using TapeRef = std::shared_ptr<Tape>;
    // The film at a place: the two pictures around it, one over the other by between. solid: how much of it is seen over what is there.
    struct Scene {
        const Tape* tape = nullptr;
        Picture first, second;
        float between = 0, solid = 1;
        std::vector<Picture> passed;    // since the last one, when it goes faster than the film
    };

    // ---- What a system brings, called in the film's thread or a reader's ----
    virtual bool start() = 0;
    virtual TapeRef blank() = 0;
    virtual bool open(Tape& tape) = 0;                          // its decoder; the place is set
    virtual void shut(Tape&) {}
    // Decodes tape.at. The picture goes into tape.early under its number, unless it is only there for others to lean on.
    virtual bool decode(Tape& tape, const ReelEntry& entry) = 0;
    virtual void finish() {}                                    // until the card has done all it was asked for
    virtual QByteArray print(const Picture& picture) = 0;       // MD5 of every eighth row of its brightness
    virtual bool prepare() = 0;                                 // after the size of the film is known
    virtual void meetMonitor() = 0;                             // sets period
    virtual void fill(int layer, const QImage& image, const QPoint& at) = 0;     // kFinal is the menu's picture
    static constexpr int kFinal = Film::kLayers;
    static constexpr int kBlur = 5;                              // so many of the film's pictures in one, where it goes fast
    // scenes: one, or a second one that fades out over it. there: keep() what is seen, without the layers.
    virtual bool draw(const std::vector<Scene>& scenes, float toLast, bool there) = 0;
    virtual void beginThread(bool drawing) = 0;
    virtual void endThread(bool drawing) = 0;

    // Why there is no film. Always false.
    bool say(const char* what, qint64 result = 0);
    void keep(const QImage& image);
#ifdef ATW_TESTING
    // ATW_FILM_OUT names a folder. With ATW_FILM_ALL it gets every so-many-th picture as it was shown, named by the clock in ms and its place in the film.
    const QString out = qEnvironmentVariable("ATW_FILM_OUT");
    const int every_ = qEnvironmentVariableIntValue("ATW_FILM_ALL");
    int filmed = 0;
    bool wantsFilm() { return !out.isEmpty() && every_ > 0 && visible && filmed++ % every_ == 0; }
    void filmIt(const QImage& image, const std::vector<Scene>& scenes) const;
#endif
    static double now();

    std::shared_ptr<const Reel> reel;
    int filmWidth = 0, filmHeight = 0;
    double period = 1 / 60.;                    // seconds between two pictures on the screen

private:
    bool read(Tape& from, Picture& p);
    TapeRef play(double from, int detail);
    void turnTo(Tape& tape, quint32 number) const;
    static void ahead(const TapeRef& which);
    static void end(TapeRef& which);
    static bool waitFor(const TapeRef& which, size_t count);
    bool around(const TapeRef& from, double place, Scene& scene);
    bool quick(const QString& path);
    bool film();

    std::vector<std::thread> readers;
    TapeRef tape, next, old;
    double nextAt = -1;                 // where the second one stands
    double oldPlace = 0, oldLeft = 0;   // the scene before: its place in the film, and how much of it is still seen
    double speed = 0;
    QString said;
    int shown = 0, late = 0;
    int longestAt = 0;                  // after so many pictures
    double longest = 0, reading = 0, showing = 0;      // the longest between two pictures, for one of the film, and until the monitor took one
};

#endif // ATW_LAUNCH_FILMPLAYER_H
