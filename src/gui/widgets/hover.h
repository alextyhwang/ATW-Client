//
// What the launcher's own buttons do under the pointer: they grow a little. Nothing else moves or changes color.
//

#ifndef ATW_GUI_HOVER_H
#define ATW_GUI_HOVER_H

#include <QObject>
#include <QRectF>
#include <QVariantAnimation>

class QPainter;
class QWidget;

class Hover : public QObject {
    Q_OBJECT
public:
    // Watches the widget, which needs Qt::WA_Hover, and repaints it.
    explicit Hover(QWidget* widget);

    // Everything painted from now on is as much larger as the button is now, around the middle of this rectangle. At most
    // it grows this far to the left and right, for which the widget needs room around what it paints.
    void grow(QPainter& painter, const QRectF& face, qreal room) const;
    // The rectangle as it is then.
    QRectF grown(const QRectF& face, qreal room) const;

protected:
    bool eventFilter(QObject* watched, QEvent* event) override;

private:
    qreal scale(const QRectF& face, qreal room) const;

    QWidget* widget;
    QVariantAnimation change;
    qreal now = 0;      // 0 away, 1 under the pointer
};

#endif // ATW_GUI_HOVER_H
