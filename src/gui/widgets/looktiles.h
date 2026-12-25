//
// A grid of skins or capes to pick from, as in the game's Skin page: a picture with a name.
// The one being worn has an outline in the accent color and a check.
//

#ifndef ATW_LOOKTILES_H
#define ATW_LOOKTILES_H

#include <QImage>
#include <QScrollArea>

#include "gui/style/motion.h"
#include "gui/widgets/smoothscroll.h"
#include <QVector>
#include <QWidget>

#include <memory>
#include <vector>

class QVariantAnimation;

struct LookTile {
    enum class Sign { None, Plus, Cross };
    enum class Soon { Nothing, Picture, All };      // what is still on its way, and has its shape here

    QString name;
    QImage picture;
    bool worn = false;
    bool shown = false;         // being looked at now
    bool enabled = true;
    bool removable = false;     // has a small button to take it out of the list, and answers to Delete
    Sign sign = Sign::None;     // instead of a picture
    Soon soon = Soon::Nothing;

    static LookTile shape() {
        LookTile tile;
        tile.enabled = false;
        tile.soon = Soon::All;
        return tile;
    }
};

class LookTiles : public QWidget {
    Q_OBJECT
public:
    struct Shape {
        int columns, rows, gap;     // rows that fill the list exactly
        QSize picture;              // its own pixels; drawn as many times larger as fits
    };

    explicit LookTiles(const Shape& shape, QWidget* parent = nullptr);
    void setTiles(const QVector<LookTile>& tiles);
    QRect tileRect(int index) const;
    // Gives the tiles the height that makes their rows fill the list.
    void fit(int viewHeight);
    int rowStep() const { return tall + shape.gap; }
    // As many as the list shows at once.
    int fits() const { return shape.columns * shape.rows; }
    int waiting() const;        // tiles with a shape

    QSize sizeHint() const override;

signals:
    void picked(int index);
    void removed(int index);
    void focused(const QRect& tile);

protected:
    bool event(QEvent* event) override;
    void paintEvent(QPaintEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void mouseMoveEvent(QMouseEvent* event) override;
    void leaveEvent(QEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;
    void focusInEvent(QFocusEvent* event) override;

private:
    int tileAt(const QPoint& position) const;
    QRect removeRect(int index) const;
    // The tile under the pointer, or none, and whether the pointer is on its small button.
    void point(const QPoint& position);
    void drop(int index);
    // The size at which a name fits, a little smaller for long ones.
    QString label(int index, int room) const;
    // Where the picture is, and its shape there or that of the whole tile.
    QRectF pictureRect(const QRect& tile) const;
    void paintShape(QPainter& painter, int index, LookTile::Soon what);

    // A shape and what takes its place: the new one comes in over the one before.
    struct Turn {
        std::unique_ptr<Motion> there;
        LookTile::Soon before = LookTile::Soon::Nothing;
    };

    Shape shape;
    QVector<LookTile> tiles;
    std::vector<Turn> turns;    // one for each tile
    int tall = 100;
    int hot = -1, current = 0;
    bool onRemove = false, keyboard = false;
};

// Scrolls the tiles by whole rows with the wheel, so that none is left cut in half.
class TileScroll : public QScrollArea, public SmoothScroll::Rows {
    Q_OBJECT
public:
    // above is an extra line for when there are no tiles, or null.
    explicit TileScroll(LookTiles* tiles, QWidget* above, QWidget* parent = nullptr);
    // Shows a tile that is out of view. at once, or gliding there.
    void reveal(int index, bool glide);
    void notch(double notches) override;

protected:
    void resizeEvent(QResizeEvent* event) override;

private:
    void go(int value, bool glide);

    LookTiles* tiles;
    QVariantAnimation* motion;
    int target = 0;
    bool still;
};

#endif // ATW_LOOKTILES_H
