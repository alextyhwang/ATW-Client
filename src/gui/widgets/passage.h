//
// A part of the window that shows something else now. A picture of how it was leaves and one of how it is arrives, over the
// real thing, which is there from the first moment and takes every click. Only pictures move: nothing is laid out and no
// widget is painted meanwhile, and what is empty in both pictures is left alone.
//

#ifndef ATW_GUI_PASSAGE_H
#define ATW_GUI_PASSAGE_H

#include <QImage>
#include <QObject>
#include <QRect>
#include <QVector>

#include "gui/style/motion.h"

class QPaintEvent;
class QPainter;
class QWidget;

class Passage : public QObject {
public:
    enum class Way {
        Forward,    // to the next page
        Back,
        Here,       // the same place with something else in it
        Sink        // the old one goes down and away over the new one
    };
    enum class Ground { Card, Anything };

    // before() takes the picture, then comes the change, then go(). Nothing happens in a window nobody sees, or with less
    // motion. The area lies on the color of the cards; only for Sink it may lie on anything.
    explicit Passage(QWidget* area, Ground ground = Ground::Card);
    // A part of the area only.
    void before(const QRect& part = {});
    void go(Way way);
    // Something arrived where nothing worth a goodbye was.
    void arrive();
    bool moving() const { return change.moving(); }

private:
    class Strip;

    QRect place() const;
    QImage picture();
    void start(int ms);
    void end();
    int shift(qreal part) const;        // in the pictures' pixels
    // The painter is in the pictures' pixels.
    void paint(QPainter& painter, const QRect& exposed, const QRect& dirty);
    QRect changes(int top, int bottom) const;
    bool still();

    QWidget* const area;
    const Ground ground;
    QRect part;
    Motion change, leave;
    Way way = Way::Here;
    qreal dpr = 1;
    QImage old, fresh;
    bool arrived = false;
    // The pictures lie on the area in strips, and each paints only the rectangle in it that changes: Qt paints a region of several
    // half as fast. At the end they go a few at a time, because the widgets under them take longer to paint than a picture.
    QVector<Strip*> strips;
};

#endif // ATW_GUI_PASSAGE_H
