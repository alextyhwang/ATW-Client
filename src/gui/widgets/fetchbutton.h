//
// The part at the right end of a version's tile, of its chip and of the strip in LAUNCH that gets the version: an arrow starts the
// download at once, and while it runs or waits a cross ends it. Whoever it lies on paints it, because it moves with them.
//

#ifndef ATW_GUI_FETCHBUTTON_H
#define ATW_GUI_FETCHBUTTON_H

#include <QAbstractButton>

class VersionStore;

class FetchButton : public QAbstractButton {
Q_OBJECT
public:
    explicit FetchButton(QWidget* parent);

    // The version a click is about. Gone where there is nothing to get.
    void tell(const VersionStore& store, const QString& version);
    // A click: starts the download or ends it.
    void act(VersionStore& store) const;
    // Over the face it lies on, in that one's coordinates. lit is the color of the arrow under the pointer.
    void paint(QPainter& painter, const QRectF& part, const QColor& color, const QColor& lit) const;

protected:
    bool event(QEvent* event) override;
    void paintEvent(QPaintEvent*) override {}
    // Two quick clicks are one, or the second would end what the first began.
    void mouseDoubleClickEvent(QMouseEvent* event) override;

private:
    QString version;
    bool coming = false, keyboardFocus = false;
};

#endif // ATW_GUI_FETCHBUTTON_H
