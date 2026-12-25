//
// The empty shape of what is still on its way: in its place and size, with a slow band of light over it. The light is one for the
// whole window and runs only while somebody paints a shape. How to use it: docs/MOTION.md.
//

#ifndef ATW_GUI_SKELETON_H
#define ATW_GUI_SKELETON_H

#include <QColor>
#include <QElapsedTimer>
#include <QRectF>
#include <QTimer>

#include <functional>

class QPainter;
class QString;
class QWidget;

// When the shapes show: not for something that is there in a moment, and never for a flash.
class Skeleton {
public:
    static constexpr int kPatienceMs = 150, kLeastMs = 350;

    // renew: the shapes are due, or have been there long enough. What is on the page is to be shown again.
    explicit Skeleton(std::function<void()> renew);
    Q_DISABLE_COPY(Skeleton)

    // Whether something is still missing. To be told whenever that may have changed.
    void expect(bool more);
    // Where something is missing is its shape now.
    bool shows() const { return shown; }
    // The shapes came a moment ago and stay, also where the real thing has arrived.
    bool holds() const { return shown && timer.isActive(); }

    // A piece of a shape. A widget that paints one is painted again as the light moves on.
    static void paint(QPainter& painter, QWidget* on, const QRectF& piece, const QColor& color);
    // Only the light, over something that is there.
    static void light(QPainter& painter, QWidget* on, const QRectF& piece);
    // Somebody standing, 16 x 32 of the skin's pixels.
    static void figure(QPainter& painter, QWidget* on, const QPointF& topLeft, qreal pixel, const QColor& color);
    // Whether the light moves.
    static bool moving();

    // How many there were the last time, kept in data/cache; otherwise as many as fit.
    static int last(const QString& what, int fits);
    static void remember(const QString& what, int count);

private:
    QTimer timer;               // until the shapes show, then until they may go
    std::function<void()> renew;
    bool shown = false, missing = false;
};

#endif // ATW_GUI_SKELETON_H
