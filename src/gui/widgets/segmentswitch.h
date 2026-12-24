//
// A choice between two or three things side by side: a recessed track with one raised part
// that slides to the chosen side. The game has the same one (Page.segments).
//

#ifndef ATW_SEGMENTSWITCH_H
#define ATW_SEGMENTSWITCH_H

#include <QStringList>
#include <QWidget>

#include "gui/style/motion.h"

class SegmentSwitch : public QWidget {
    Q_OBJECT
public:
    explicit SegmentSwitch(const QStringList& names, QWidget* parent = nullptr);

    // Shows a choice without telling anyone.
    void setCurrent(int index);
    int current() const { return chosen; }
    const QStringList& choices() const { return names; }
    QSize sizeHint() const override;
    QSize minimumSizeHint() const override { return sizeHint(); }

signals:
    void picked(int index);

protected:
    void paintEvent(QPaintEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void mouseMoveEvent(QMouseEvent* event) override;
    void leaveEvent(QEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;
    void focusInEvent(QFocusEvent* event) override;
    void focusOutEvent(QFocusEvent* event) override;
    void changeEvent(QEvent* event) override;

private:
    qreal partWidth() const;
    void pick(int index);

    QStringList names;
    int chosen = 0, hot = -1;
    bool keyboard = false;
    Motion slide;       // where the raised part is, in parts
};

#endif // ATW_SEGMENTSWITCH_H
