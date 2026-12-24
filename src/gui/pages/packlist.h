//
// The list in the Packs tab: packs in use on top, then those for this game version, then
// the rest. Rows are painted, so a few hundred packs cost no widgets.
//

#ifndef ATW_PACKLIST_H
#define ATW_PACKLIST_H

#include <QAbstractListModel>
#include <QListView>

#include "core/packs/packbook.h"

namespace PackPaint {
// One line, following color codes and bold, cut with dots at the end of the room.
void text(QPainter& painter, const QRectF& rect, const QString& text, const QColor& normal);
}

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
    // The pack a preview beside the list shows: the one clicked last, else the first, which is the top one in use.
    const PackRow* shown() const;
    void setPreviewed(bool previewed);

signals:
    void useRequested(const PackRow& row);
    void removeRequested(const PackRow& row);
    void moveRequested(const PackRow& row, int up);   // 1 up, -1 down
    void shownChanged();

protected:
    bool viewportEvent(QEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void mouseReleaseEvent(QMouseEvent* event) override;
    void mouseDoubleClickEvent(QMouseEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;
    void currentChanged(const QModelIndex& current, const QModelIndex& previous) override;

private:
    friend class PackDelegate;
    struct Spot {
        int row = -1;
        PackRow::Button button = PackRow::Button::None;
        bool operator==(const Spot& other) const { return row == other.row && button == other.button; }
    };
    static QRect buttonRect(const QRect& row, PackRow::Button button);
    Spot spotAt(const QPoint& position) const;
    void setHot(const Spot& spot);
    void trigger(int row, PackRow::Button button);

    PackListModel* packs;
    Spot hot, pressed;
    bool locked = false;
    bool previewed = false;
    bool replacing = false;     // the rows, during which the current one goes and comes back
};

#endif // ATW_PACKLIST_H
