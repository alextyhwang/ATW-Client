//
// What the launcher's own buttons do under the pointer: they brighten and rise smoothly, and a band of light passes over
// them once. With Windows' animations off they only change.
//

#ifndef ATW_GUI_HOVER_H
#define ATW_GUI_HOVER_H

#include <QObject>
#include <QPointF>
#include <QRectF>
#include <QVariantAnimation>

class QPainter;
class QWidget;

class Hover : public QObject {
    Q_OBJECT
public:
    // Watches the widget, which needs Qt::WA_Hover, and repaints it.
    explicit Hover(QWidget* widget);

    // 0 away, 1 under the pointer.
    qreal value() const { return now; }
    // How far the pointer is from the middle, -1 to 1 each way.
    QPointF pointer() const { return at; }
    // Up and down once when the pointer arrives, 0 to 1.
    qreal hop() const;
    // The band of light, inside this area.
    void paintSheen(QPainter& painter, const QRectF& area, int strength = 46) const;

protected:
    bool eventFilter(QObject* watched, QEvent* event) override;

private:
    QWidget* widget;
    QVariantAnimation fade, sweep;
    qreal now = 0, swept = 1;
    QPointF at;
};

#endif // ATW_GUI_HOVER_H
