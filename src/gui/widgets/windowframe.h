//
// Frameless window surface from the Figma reference: a 10 px rounded frame
// (#252526 header over a #343435 body), a soft drop shadow where the platform
// does not draw one, header dragging and edge resizing. Not in Figma: the picture of the
// chosen Minecraft version fills the frame, and the panels on it are dark frosted glass.
//

#ifndef ATW_GUI_WINDOWFRAME_H
#define ATW_GUI_WINDOWFRAME_H

#include <QPixmap>
#include <QWidget>

class QVariantAnimation;

class WindowFrame : public QWidget {
    Q_OBJECT
public:
    explicit WindowFrame(QWidget* parent = nullptr);

    // Transparent margin around the visible frame that holds the shadow.
    static int shadowMargin();
    QRect frameRect() const;

    // Fades over to another picture (core/look/scenes.h). It is read on another thread.
    void setScene(const QString& file);
    // Paints this panel, which must lie on the frame, as glass from now on.
    void addGlass(QWidget* panel);
    // The panels and all on them without the frame and its picture, clear where nothing is.
    QImage grabPanels();
    // The picture as it lies in the frame now, for the launch animation.
    QImage sceneImage() const { return now.full; }

protected:
    void paintEvent(QPaintEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void mouseMoveEvent(QMouseEvent* event) override;
    void mouseReleaseEvent(QMouseEvent* event) override;
    void leaveEvent(QEvent* event) override;
    bool eventFilter(QObject* watched, QEvent* event) override;

private:
    struct Scene {
        QImage full;                // cut to the launcher's shape
        QPixmap sharp, soft;        // at the frame's size
        QSize size;                 // the frame they were made for, in device pixels
    };
    void fit(Scene& scene);
    void paintScene(QPainter& painter, const QRect& frame, bool soft);

    Scene now, before;
    qreal mixed = 1;                // how far now has come over before
    QVariantAnimation* fade = nullptr;
    QString sceneFile;
    bool bare = false;
    Qt::Edges edgesAt(const QPoint& position) const;
    void updateCursor(const QPoint& position);
    void paintShadow(QPainter& painter, const QRect& frame);
    QPixmap shadowTile(qreal dpr);

    QPixmap tile;
    qreal tileDpr = 0;

    Qt::Edges resizeEdges;
    QRect startGeometry;
    QPoint startGlobal;
    bool manualResize = false;
    bool manualMove = false;
    QPoint moveOffset;
};

#endif // ATW_GUI_WINDOWFRAME_H
