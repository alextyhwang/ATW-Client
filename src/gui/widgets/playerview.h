//
// The player in their skin and cape, turned by dragging. The same boxes, light and slow
// turn as the game's Skin page; the shape comes from there (core/look/lookclient.h).
//

#ifndef ATW_PLAYERVIEW_H
#define ATW_PLAYERVIEW_H

#include <QElapsedTimer>
#include <QImage>
#include <QWidget>

#include "gui/style/motion.h"

struct LookModel;
struct LookSide;
class QTimer;

class PlayerView : public QWidget {
    Q_OBJECT
public:
    static constexpr float kFront = -24, kBack = 152;

    explicit PlayerView(QWidget* parent = nullptr);

    // model must outlive this widget. An empty cape draws none.
    void setLook(const LookModel* model, const QImage& skin, bool slim, const QImage& cape);
    // While there is no skin: the shape of who is going to stand there.
    void setExpected(bool expected);
    // Turns there the short way round.
    void turnTo(float view);

    // Technoblade's crown so many seconds after his skin was picked, see Crown. It is around the hair, a little below the top.
    void crown(qreal seconds);
    QPointF crownAt() const { return {width() / 2.0, height() / 2.0 - 14.5 * unit()}; }
    // The size of one of the skin's pixels.
    qreal unit() const { return qMin(height() / 36.0, width() / 21.0); }

    // Also for tests: the picture alone, on nothing.
    static QImage render(const LookModel& model, const QImage& skin, bool slim, const QImage& cape,
                         QSize size, float scale, float yaw, float pitch);

protected:
    void paintEvent(QPaintEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void mouseMoveEvent(QMouseEvent* event) override;
    void mouseReleaseEvent(QMouseEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;

private:
    void step();
    void turnShape();
    void turned();

    const LookModel* model = nullptr;
    QImage skin, cape, drawn;
    qreal crowned = 1000;           // seconds; long over
    bool slim = false, still = false, expected = false, shaped = false;
    Motion there;                   // how far the shape has come, or what stands in its place
    float yaw = kFront, target = kFront;
    qreal grabbed = 0;
    QTimer* timer;
    QElapsedTimer last;
};

#endif // ATW_PLAYERVIEW_H
