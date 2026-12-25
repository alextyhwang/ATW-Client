//
// The launcher becoming a newer one, over its whole window. Squares spread from the button and leave the picture of the version; the old number shrinks to its
// place in the line below while its squares burst into a ring, which turns faster the further the work is, and the new one is built from them, each for a piece
// that is really done. Then the ring falls into the number and a wave of light runs through the window. It folds into the logo, and the new launcher, which
// draws the same picture from its first moment, unfolds from there with what is new. Our own copies show "v9" and "v10"; players would see 1.0.0 twice, so there the
// squares build "ATW".
// Every picture is worked out from the time and the numbers alone. All of it moves with one Motion, and stands still with less motion.
//

#ifndef ATW_GUI_UPDATESCENE_H
#define ATW_GUI_UPDATESCENE_H

#include <QImage>
#include <QPixmap>
#include <QVector>
#include <QWidget>

#include <algorithm>

#include "gui/style/motion.h"
#include "launch/launchshow.h"
#include "updater/updater.h"

class QAbstractButton;
class QPushButton;

class UpdateScene : public QWidget {
    Q_OBJECT
public:
    // picture: of the chosen Minecraft version.
    UpdateScene(const UpdateNews& news, const QImage& picture, QWidget* window);

    // From the launcher as it looks now, out of this button. before has the window with its shadow.
    void open(const QPixmap& before, const QRect& from);
    // In the new launcher, out of the logo, with what is new.
    void arrive(const QPixmap& behind);
    // How far it is. playing: the game is what it waits for.
    void tell(const UpdateNews& news, bool playing);
    // The new launcher did not come: unfolds again and says so by tell().
    void unfold();
    // Gives way to the launcher, whose picture is there already.
    void leave(const QPixmap& behind);
    // The place of the logo when the window is folded, for tests.
    QRectF card() const;
    // For pictures in tests: so many seconds further, whatever the time is.
    void advance(double seconds);

signals:
    void folded();      // only the logo is left: the new launcher can come
    void unfolded();    // it covers the window, so nothing under it is needed now
    void again();
    void notNow();
    void play();
    void left();        // nothing of it is on the screen any more

protected:
    void paintEvent(QPaintEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void mouseMoveEvent(QMouseEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;
    void resizeEvent(QResizeEvent* event) override;

private:
    enum class Mood { Opening, Building, Whole, Folding, Folded, Unfolding, News, Back, Leaving };
    // A square of the number. One of them can have been in the old one, or only be in the new one, and the other way around.
    struct Bit {
        QPointF from, to;
        bool had = false, has = false, topFrom = false, topTo = false;
        double order = 0;           // of its arrival, from 0 to 1
        double a = 0, b = 0, c = 0; // its own small differences
        int row = 0, rowFrom = 0;
        double flies = -1;          // since when it is on its way to its place
        bool heard = false;
    };
    struct Placed { QPointF at; double size, solid, tint, lit, set, depth; int row; bool top; };

    void begin(Mood mood);
    void tick();
    void lay();                     // places for this size of the window
    void paintBackdrop();
    QRectF area() const;            // the visible window
    double now() const { return calm ? 1000 : clock.now(); }
    double since() const { return now() - started; }
    double k() const;               // real size of a design pixel
    QPointF heart() const;          // middle of the number
    Placed place(const Bit& bit) const;
    QPointF around(const Bit& bit, double* depth) const;
    void paintContents(QPainter& painter);
    void paintNumber(QPainter& painter);
    void paintSteps(QPainter& painter);             // "v9 >>> v10" below the number
    void paintSparks(QPainter& painter, bool front);
    void paintFloor(QPainter& painter);             // the wave in the squares of the ground
    bool plain() const { return arrives && !news.retells; }     // the number is there already
    double done() const { return plain() ? 1 : std::min(1., std::max(0., released / std::max(1, count))); }
    double shock() const { return waveAt < 0 || calm ? -1 : now() - waveAt; }     // seconds since the ring fell into the number
    void paintDust(QPainter& painter);
    void paintBurst(QPainter& painter);
    void paintMark(QPainter& painter);
    void paintWords(QPainter& painter);
    void paintNews(QPainter& painter);
    void paintCard(QPainter& painter, double folded);
    void paintTiles(QPainter& painter, double part, bool comes);
    void text(QPainter& painter, const QString& words, double size, QPointF at, double opacity) const;
    double wordSize() const;
    double across(const QString& words, double size) const;
    void showButtons();
    void placeButtons();
    double wave(double x) const;    // how much of the light is at this part of the window's width

    UpdateNews news;
    const QImage picture;
    QPixmap under, rim, flat, backdrop, light, logo, halo, rays[2];
    QImage mark, shine;
    int markMargin = 0;
    QPointF source;                 // where the squares spread from
    QVector<Bit> bits;
    struct Small { QPointF from, to; int row; bool top; };
    QVector<Small> smallOld, smallNew;      // of the line below; the old one comes out of the large number
    QVector<QPointF> arrow;
    double tiny = 3;                // the size of its squares
    double turn = 0, falls = -1;    // how far the ring has turned, and since when it falls
    int count = 0, landed = 0;      // squares of the new number, and how many of them are there
    double cell = 12;
    double released = 0, wanted = 0, last = 0;
    double broke = -1, waveAt = -1, failedAt = -1, noted = -1;
    double veil = 1;                // how much of the contents is seen
    double had = 0;                 // of the work, when a download was part of it
    Motion clock;                   // seconds
    double started = 0;
    Mood mood = Mood::Opening;
    bool calm = false, playing = false, arrives = false, chimed = false;
    QPushButton* tryAgain;
    QPushButton* later;
    QAbstractButton* start;
    QPoint grabbed;
    bool dragging = false;
};

#endif // ATW_GUI_UPDATESCENE_H
