//
// Frameless window surface from the Figma reference: a 10 px rounded frame
// (#252526 header over a #343435 body), a soft drop shadow where the platform
// does not draw one, header dragging and edge resizing. Not in Figma: the header shows
// the picture of the chosen Minecraft version.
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
    // What lies on the frame, without the frame and its picture, clear where nothing is.
    QImage grabPanels();
    // The whole picture, for the launch animation.
    QImage sceneImage() const { return now.full; }
    // Fills the area with the picture, without stretching it. A flat area gets a band a little above the middle, where a
    // picture has its horizon. The lower edge fades into the body over this height; shade darkens the top.
    static void paintScene(QPainter& painter, const QImage& picture, const QRectF& area, qreal fade, qreal shade);
    // How far the picture reaches down in the frame, and over which part of that it fades.
    static constexpr int kSceneHeight = 215, kSceneFade = 110;

protected:
    void paintEvent(QPaintEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void mouseMoveEvent(QMouseEvent* event) override;
    void mouseReleaseEvent(QMouseEvent* event) override;
    void leaveEvent(QEvent* event) override;

private:
    struct Scene {
        QImage full;
        QPixmap cut;                // as it lies in the header
        QSize size;                 // of that, in device pixels
    };
    void paintScene(QPainter& painter, Scene& scene, const QRect& area, qreal opacity);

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
