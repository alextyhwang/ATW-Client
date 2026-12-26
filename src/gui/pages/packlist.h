//
// The list in the Packs tab: packs in use on top, then those for this game version, then
// the rest. Rows are painted, so a few hundred packs cost no widgets.
//

#ifndef ATW_PACKLIST_H
#define ATW_PACKLIST_H

#include <QAbstractListModel>
#include <QListView>

#include "core/packs/packbook.h"
#include "gui/style/motion.h"

class PackListModel : public QAbstractListModel {
    Q_OBJECT
public:
    using QAbstractListModel::QAbstractListModel;

    void setRows(QVector<PackRow> rows);
    const PackRow& row(int index) const { return rows[index]; }

    int rowCount(const QModelIndex& parent = {}) const override;
    QVariant data(const QModelIndex& index, int role) const override;
    Qt::ItemFlags flags(const QModelIndex& index) const override;

private:
    QVector<PackRow> rows;
};

class PackList : public QListView {
    Q_OBJECT
public:
    static constexpr int kIcon = 36;

    explicit PackList(PackListModel* model, QWidget* parent = nullptr);

    // Replaces the rows; the scroll position and the current pack stay.
    void setRows(QVector<PackRow> rows);
    // Buttons are gray and do nothing while the game runs or a pack is being added.
    void setLocked(bool locked);
    void setDropTarget(bool target);
    // While packs are looked for: rows in use whose file was not found yet have no picture and no second line. With shapes these get
    // theirs, and below the last row there are up to so many more; at most as many as fit.
    void setLooking(bool looking, bool shapes = false, int more = 0);
    // Shapes of whole rows there are now.
    int waiting() const;

signals:
    void useRequested(const PackRow& row);
    void removeRequested(const PackRow& row);
    void moveRequested(const PackRow& row, int up);   // 1 up, -1 down
    void levelRequested(int level);                   // of the look in use

protected:
    bool viewportEvent(QEvent* event) override;
    void paintEvent(QPaintEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void mouseReleaseEvent(QMouseEvent* event) override;
    void mouseDoubleClickEvent(QMouseEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;

private:
    friend class PackDelegate;
    struct Spot {
        int row = -1;
        PackRow::Button button = PackRow::Button::None;
        bool operator==(const Spot& other) const { return row == other.row && button == other.button; }
    };
    static QRect buttonRect(const QRect& row, PackRow::Button button);
    static bool isLevel(PackRow::Button button) { return button >= PackRow::Button::Low; }
    Spot spotAt(const QPoint& position) const;
    void setHot(const Spot& spot);
    void trigger(int row, PackRow::Button button);
    bool pending(const PackRow& row) const { return looking && row.kind == PackRow::Kind::Pack && row.active && row.version.isEmpty(); }
    void measureShapes();

    PackListModel* packs;
    Spot hot, pressed;
    bool locked = false;
    bool looking = false, shaped = false, dropTarget = false;
    int more = 0;
    // The last ones stay a moment longer and go away over what took their place.
    QVector<QRect> grounds;
    QVector<QPair<QRect, QRgb>> pieces;
    Motion there;
};

#endif // ATW_PACKLIST_H
