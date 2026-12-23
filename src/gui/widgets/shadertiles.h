//
// The rows of the Shaders page (core/shaders/shaderdesk.h): Off and the looks as pictures, two side by side, and the
// player's own packs as lines below. The game's Shaders page shows the same.
//

#ifndef ATW_SHADERTILES_H
#define ATW_SHADERTILES_H

#include <QHash>
#include <QPixmap>
#include <QVector>
#include <QWidget>

#include "core/shaders/shaderdesk.h"

class ShaderTiles : public QWidget {
    Q_OBJECT
public:
    explicit ShaderTiles(QWidget* parent = nullptr);

    void setRows(const QVector<ShaderRow>& rows);
    // While the game runs, or a pack is on its way.
    void setLocked(bool locked);

    bool hasHeightForWidth() const override { return true; }
    int heightForWidth(int width) const override;
    QSize sizeHint() const override { return {300, heightForWidth(300)}; }

signals:
    void picked(const QString& key);
    void focused(const QRect& row);

protected:
    bool event(QEvent* event) override;
    void paintEvent(QPaintEvent* event) override;
    void resizeEvent(QResizeEvent* event) override;
    void mousePressEvent(QMouseEvent* event) override;
    void mouseMoveEvent(QMouseEvent* event) override;
    void leaveEvent(QEvent* event) override;
    void keyPressEvent(QKeyEvent* event) override;
    void focusInEvent(QFocusEvent* event) override;
    void focusOutEvent(QFocusEvent* event) override;

private:
    static bool tile(const ShaderRow& row) { return row.kind == ShaderRow::Kind::Off || row.kind == ShaderRow::Kind::Look; }
    static bool pressable(const ShaderRow& row) { return tile(row) || row.kind == ShaderRow::Kind::Pack; }
    QVector<QRect> places(int width) const;
    int at(const QPoint& position) const;
    void setHot(int index);
    void press(int index);
    void drawTile(QPainter& painter, const QRect& r, const ShaderRow& row, bool over);
    void drawLine(QPainter& painter, const QRect& r, const ShaderRow& row, bool over);
    QPixmap picture(const QString& path, const QSize& size);

    QVector<ShaderRow> rows;
    QHash<QString, QPixmap> pictures;
    int hot = -1, current = 0;
    bool locked = false, keyboard = false;
};

#endif // ATW_SHADERTILES_H
