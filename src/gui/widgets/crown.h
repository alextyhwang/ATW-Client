//
// For whoever picks Technoblade's skin: a gold crown comes down on the player in the preview, with a few gold pixels. The game
// does the same, see Crown.java in weave-mods/atw-rebrand. Lies over the page and lets everything through.
//

#ifndef ATW_GUI_CROWN_H
#define ATW_GUI_CROWN_H

#include <QPointF>
#include <QWidget>

#include "gui/style/motion.h"

class Crown : public QWidget {
    Q_OBJECT
public:
    explicit Crown(QWidget* page);

    // head is the middle of the top of the player's head, from where the pointer is, both on the page.
    void begin(const QPointF& head, const QPointF& from, qreal cell);

protected:
    void paintEvent(QPaintEvent* event) override;

private:
    void sparks(QPainter& painter, const QPointF& from, qreal t, int count, int seed) const;

    Motion time;        // seconds
    QPointF head, from;
    qreal cell = 4;
    bool calm = false;
};

#endif // ATW_GUI_CROWN_H
