//
// For whoever picks Technoblade's skin: the crown on its head, which is the skin's own second layer, lights up piece by piece,
// flashes and glows for a moment, and potatoes and gold fly off. The game does the same with the same numbers, see Crown.java
// in weave-mods/atw-rebrand. Lies over the page and lets everything through; PlayerView draws the crown itself and the light
// behind it.
//

#ifndef ATW_GUI_CROWN_H
#define ATW_GUI_CROWN_H

#include <QImage>
#include <QWidget>

#include "gui/style/motion.h"

class PlayerView;

class Crown : public QWidget {
    Q_OBJECT
public:
    Crown(PlayerView* player, QWidget* page);

    void begin();

    // The skin as it is after so many seconds, and how much light is around the crown then.
    static QImage lit(const QImage& skin, qreal t);
    static qreal light(qreal t);
    // One soft patch of that light.
    static void glow(QPainter& painter, const QPointF& middle, qreal wide, qreal tall, qreal share);
    // Over after this many seconds.
    static constexpr qreal kEnds = 2.7;

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    void fly(QPainter& painter, const QPointF& from, qreal t, int i, bool potato, qreal unit) const;

    PlayerView* const player;
    Motion time;        // seconds
    bool calm = false;
};

#endif // ATW_GUI_CROWN_H
