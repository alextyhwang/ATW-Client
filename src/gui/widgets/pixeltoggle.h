//
// Figma toggle (51 x 21): pixel thumb on a recessed track, sliding between
// off (left, gray) and on (right, in the accent). Keeps the QCheckBox API and accessibility role.
//

#ifndef ATW_GUI_PIXELTOGGLE_H
#define ATW_GUI_PIXELTOGGLE_H

#include <QCheckBox>

#include "gui/style/motion.h"

class PixelToggle : public QCheckBox {
    Q_OBJECT
public:
    explicit PixelToggle(QWidget* parent = nullptr);

    QSize sizeHint() const override;
    QSize minimumSizeHint() const override;

    // The same picture for a list, which has no widget in its rows. position: 0 = off, 1 = on.
    static void draw(QPainter& painter, const QPointF& at, qreal position, bool hovered, bool down, bool enabled);

protected:
    void paintEvent(QPaintEvent* event) override;
    bool hitButton(const QPoint& position) const override;
    bool event(QEvent* event) override;
    void checkStateSet() override;
    void nextCheckState() override;
    void focusInEvent(QFocusEvent* event) override;
    void focusOutEvent(QFocusEvent* event) override;

private:
    Motion slide;                  // 0 = off (thumb left), 1 = on (thumb right)
    bool hovered = false;
    bool keyboardFocus = false;
};

#endif // ATW_GUI_PIXELTOGGLE_H
